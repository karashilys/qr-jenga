// 試合の途中や、試合の終了後に人が増えるケース。
const { test } = require('node:test')
const assert = require('node:assert')
const { once } = require('node:events')
const { join, joinAll, waitFor } = require('../helpers/bots')
const { command } = require('../helpers/server')

const TURN_RE = /^\[QRジェンガ\] (\w+) の番です。黒いブロック/

/**
 * 後から入る人を、サバイバルの状態で保存させて退出させる(前回の実行でスペクテイターのまま保存されていても、そろえる)。
 *
 * @param {string} name プレイヤー名
 */
async function prepareLatecomer (name) {
  const bot = await join(null, name)
  command(`gamemode survival ${name}`)
  await waitFor(() => bot.game.gameMode === 'survival', `${name} のサバイバル化`)
  // 前回の実行で待機所にいたまま保存されていても、待機所の外(ステージの端の床)で入るようにする
  command(`tp ${name} 2.5 102 2.5`)
  await waitFor(() => bot.entity.position.y < 110, `${name} の待機所の外への移動`)
  bot.quit()
  await once(bot, 'end')
}

/**
 * 開始前の状態をそろえて、ステージを作ってゲームを始める。
 *
 * @param {import('node:test').TestContext} t テストコンテキスト
 * @param {string[]} names 最初から参加する人
 * @returns {Promise<import('mineflayer').Bot[]>} 参加済みのボット
 */
async function setup (t, names) {
  command('whitelist off')
  try { command('qj stop') } catch {}
  const bots = await joinAll(t, names)
  t.after(() => { try { command('qj stop') } catch {} })
  for (const n of names) command(`gamemode survival ${n}`)
  await waitFor(() => bots.every((b) => b.game.gameMode === 'survival'), '開始前のサバイバル化')
  command('execute in minecraft:overworld positioned 0 100 0 run qj create')
  command('qj start')
  await waitFor(() => bots.every((b) => b.game.gameMode === 'adventure'), 'アドベンチャーモード')
  return bots
}

function marks (bots) {
  return Object.fromEntries(bots.map((b) => [b.username, b.log.length]))
}

/**
 * 印より後のログから、手番の人を読む。
 *
 * @param {import('mineflayer').Bot[]} bots ボット
 * @param {Record<string, number>} from 読み始める位置
 * @returns {Promise<import('mineflayer').Bot>} 手番の人
 */
async function turnOf (bots, from) {
  const name = await waitFor(() => {
    for (const b of bots) {
      for (const line of b.log.slice(from[b.username] ?? 0)) {
        const m = TURN_RE.exec(line)
        if (m) return m[1]
      }
    }
  }, '手番の通知')
  return bots.find((b) => b.username === name)
}

/** 黒ブロックの隣へ移動して、1個壊す */
async function digBlack (bot) {
  const id = bot.registry.blocksByName.black_concrete.id
  const target = await waitFor(() => bot.findBlock({ matching: id, maxDistance: 64 }), '黒コンクリートが見える')
  const p = target.position
  command(`tp ${bot.username} ${p.x + 0.5} ${p.y + 1} ${p.z + 0.5}`)
  await waitFor(() => bot.entity.position.distanceTo(p) < 3, 'TPの反映')
  await bot.dig(bot.blockAt(p), true)
}

/** 待機所(高さ126)にいれば true */
const onDeck = (bot) => bot.entity.position.y > 125

test('手番の途中で入った人は、待機所に出て、後で手番が回ってくる', { timeout: 120000 }, async (t) => {
  await prepareLatecomer('Kate')
  const bots = await setup(t, ['Liam', 'Mia'])
  const first = await turnOf(bots, {})

  // 手番の途中に参加: アドベンチャーモードで待機所に出る
  const kate = await join(t, 'Kate')
  bots.push(kate)
  await waitFor(() => kate.game.gameMode === 'adventure', '途中参加者のアドベンチャー化')
  await waitFor(() => onDeck(kate), '途中参加者の待機所へのTP')
  assert.ok(!kate.log.some((l) => TURN_RE.test(l) && l.includes('Kate の番')), '今の手番は変わらない')

  // 全員 ok で手番を進める。最初の2人の後に、末尾に加わった Kate の手番が来る
  let turn = first
  const seen = []
  for (let i = 0; i < 3; i++) {
    seen.push(turn.username)
    const m = marks(bots)
    await digBlack(turn)
    await waitFor(() => bots.every((b) => b.log.slice(m[b.username]).some((l) => l.includes('がブロックを壊しました'))),
      '破壊の通知')
    for (const b of bots) {
      if (b !== turn) b.chat('/qj ok')
    }
    await waitFor(() => bots.every((b) => b.log.slice(m[b.username]).some((l) => l.includes('] セーフ'))), 'セーフ')
    turn = await turnOf(bots, m)
  }
  assert.deepEqual(seen.slice(2), ['Kate'], `3番目の手番が Kate(順番: ${seen.join(', ')})`)
})

test('投票中に入った人は判定者に加わり、その人が投票するまで確定しない', { timeout: 60000 }, async (t) => {
  await prepareLatecomer('Noah')
  const bots = await setup(t, ['Olga', 'Paul'])
  const breaker = await turnOf(bots, {})
  const judge = bots.find((b) => b !== breaker)
  await digBlack(breaker)
  await waitFor(() => judge.log.some((l) => l.includes('がブロックを壊しました')), '破壊の通知')

  // 投票中に参加
  const noah = await join(t, 'Noah')
  await waitFor(() => noah.game.gameMode === 'adventure', '途中参加者のアドベンチャー化')
  await waitFor(() => onDeck(noah), '途中参加者の待機所へのTP')

  // 元からの判定者が ng。Noah が残っているので確定しない
  judge.chat('/qj ng')
  await waitFor(() => judge.log.some((l) => l.includes('『読めない』を報告しました')), '投票の受付')
  await new Promise((resolve) => setTimeout(resolve, 2000))
  assert.ok(!judge.log.some((l) => l.includes(' アウト')), 'Noah の投票前には確定しない')

  // Noah も ng を押すと、全員 ng でアウト
  noah.chat('/qj ng')
  await waitFor(() => noah.log.some((l) => l.includes('『読めない』を報告しました')), '途中参加者の投票の受付')
  await waitFor(() => judge.log.some((l) => l.includes(`${breaker.username} アウト`)), 'アウトの確定')
})

test('試合の終了後に入った人は、次の start で参加者になる', { timeout: 60000 }, async (t) => {
  await prepareLatecomer('Ruth')
  const bots = await setup(t, ['Quin', 'Sara', 'Tom'])
  const breaker = await turnOf(bots, {})
  await digBlack(breaker)
  await waitFor(() => bots.every((b) => b.log.some((l) => l.includes('がブロックを壊しました'))), '破壊の通知')
  for (const b of bots) {
    if (b !== breaker) b.chat('/qj ng')
  }
  await waitFor(() => bots.every((b) => b.log.some((l) => l.includes('] 終了。'))), '試合終了の通知')
  await waitFor(() => breaker.game.gameMode === 'spectator', '死亡した人のスペクテイター化')

  // 試合の終了後に参加: ゲーム中ではないので、待機所へは出ない
  const ruth = await join(t, 'Ruth')
  await new Promise((resolve) => setTimeout(resolve, 1000))
  assert.equal(ruth.game.gameMode, 'survival')
  assert.ok(!onDeck(ruth), '試合の終了後は待機所へTPしない')

  // 次の start で、復帰した人を含む元の3人と Ruth の4人が参加者になる
  const all = [...bots, ruth]
  const m = marks(all)
  command('qj start')
  await waitFor(() => ruth.game.gameMode === 'adventure', '次の試合でのアドベンチャー化')
  await waitFor(() => onDeck(ruth) || ruth.log.slice(m.Ruth).some((l) => l.includes('Ruth の番です。')), '次の試合での待機所へのTP')
  await waitFor(() => breaker.game.gameMode === 'adventure', '死亡した人の復帰')
})
