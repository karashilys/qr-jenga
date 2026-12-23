const { test } = require('node:test')
const assert = require('node:assert')
const { joinAll, waitFor } = require('../helpers/bots')
const { command } = require('../helpers/server')

const NAMES = ['Alice', 'Bob', 'Carol']

/** 全員のログから、手番の人の名前を読む(手番の人本人に届く通知を使う) */
async function turnPlayer (bots, fromIndex) {
  const re = /^\[QRジェンガ\] (\w+) の番です。黒いブロック/
  return waitFor(() => {
    for (const b of bots) {
      for (const line of b.log.slice(fromIndex[b.username] ?? 0)) {
        const m = re.exec(line)
        if (m) return m[1]
      }
    }
  }, '手番の通知')
}

function marks (bots) {
  return Object.fromEntries(bots.map((b) => [b.username, b.log.length]))
}

function hasPickaxe (bot) {
  return bot.inventory.items().some((i) => i.name === 'iron_pickaxe')
}

/** 手番の人を黒ブロックの隣に移動させて、1個壊す */
async function digBlack (bot) {
  const id = bot.registry.blocksByName.black_concrete.id
  const target = await waitFor(
    () => bot.findBlock({ matching: id, maxDistance: 64 }), '黒コンクリートが見える')
  const p = target.position
  command(`tp ${bot.username} ${p.x + 0.5} ${p.y + 1} ${p.z + 0.5}`)
  await waitFor(() => bot.entity.position.distanceTo(p) < 3, 'TPの反映')
  const block = bot.blockAt(p)
  assert.equal(block.name, 'black_concrete')
  await bot.dig(block, true)
  return p
}

test('試合を1回して次の試合を始める(開始、手番、破壊、セーフ、アウト、再開始)', { timeout: 120000 }, async (t) => {
  command('whitelist off')
  try { command('qj stop') } catch {}
  const bots = await joinAll(t, NAMES)
  const byName = Object.fromEntries(bots.map((b) => [b.username, b]))
  t.after(() => { try { command('qj stop') } catch {} })
  // 前回の実行でスペクテイターのまま保存された人がいても、同じ状態から始める
  for (const n of NAMES) command(`gamemode survival ${n}`)
  await waitFor(() => bots.every((b) => b.game.gameMode === 'survival'), '開始前のサバイバル化')

  command('execute in minecraft:overworld positioned 0 100 0 run qj create')
  command('qj start')

  // 開始: 全員がアドベンチャーモードで待機所(高さ126)にいる
  const m0 = marks(bots)
  await waitFor(() => bots.every((b) => b.game.gameMode === 'adventure'), 'アドベンチャーモード')
  const first = await turnPlayer(bots, {})
  const turnBot = byName[first]
  await waitFor(() => hasPickaxe(turnBot), 'ツルハシの付与')
  for (const b of bots) {
    if (b !== turnBot) assert.ok(!hasPickaxe(b), `${b.username} はツルハシを持たない`)
  }

  // 待機中の人が中央から動いておく(破壊の後も、その位置のまま)
  const waiter = bots.find((b) => b !== turnBot)
  command(`tp ${waiter.username} 21.5 126 27.5`)
  await waitFor(() => Math.abs(waiter.entity.position.x - 21.5) < 0.1, '待機所内の移動')

  // 手番の人が黒を壊す: 白に置き換わり、ツルハシを回収し、全員が投票へ
  const m1 = marks(bots)
  const pos = await digBlack(turnBot)
  await waitFor(() => bots.every((b) => b.log.slice(m1[b.username]).some((l) => l.includes('がブロックを壊しました'))),
    '全員に破壊の通知')
  await waitFor(() => turnBot.blockAt(pos)?.name === 'white_concrete', '白コンクリートへの置換')
  await waitFor(() => !hasPickaxe(turnBot), 'ツルハシの回収')
  await waitFor(() => bots.every((b) => b.entity.position.y > 120), '全員が待機所へ戻る')
  assert.ok(Math.abs(waiter.entity.position.x - 21.5) < 0.1 && Math.abs(waiter.entity.position.z - 27.5) < 0.1,
    '待機中の人は中央へ戻されない')

  // 待機所では真下を向き、投票中は全員が透明になる
  await waitFor(() => bots.every((b) => Math.abs(b.entity.pitch) > 1.4), '真下を向く')
  await waitFor(() => bots.every((b) => Object.keys(b.entity.effects).length > 0), '投票中の透明化')

  // 判定者のチャットにボタン、破壊者には「みんなが読んでいます…」
  assert.ok(turnBot.log.slice(m1[turnBot.username]).some((l) => l.includes('みんなが読んでいます')))
  const judges = bots.filter((b) => b !== turnBot)
  for (const j of judges) {
    assert.ok(j.log.slice(m1[j.username]).some((l) => l.includes('[読めた]') && l.includes('[読めない]')))
  }

  // 破壊者は投票できない。1人 ng、もう1人 ok でセーフ
  const m2 = marks(bots)
  turnBot.chat('/qj ok')
  await waitFor(() => turnBot.log.slice(m2[turnBot.username]).some((l) => l.includes('直前に壊した人は投票できません')),
    '破壊者の投票拒否')
  judges[0].chat('/qj ng')
  await waitFor(() => judges[0].log.slice(m2[judges[0].username]).some((l) => l.includes('『読めない』を報告しました')),
    '投票の受付')
  judges[1].chat('/qj ok')
  await waitFor(() => bots.every((b) => b.log.slice(m2[b.username]).some((l) => l.includes('] セーフ'))),
    'セーフの通知')

  // 次の手番は別の人。透明化は解除される
  await waitFor(() => bots.every((b) => Object.keys(b.entity.effects).length === 0), '透明化の解除')
  const second = await turnPlayer(bots, m2)
  assert.notEqual(second, first)
  const turnBot2 = byName[second]
  await waitFor(() => hasPickaxe(turnBot2), '2人目へのツルハシの付与')

  // 2人目が壊し、全員 ng でアウト: 死亡してスペクテイターになり、試合が終わる
  const m3 = marks(bots)
  await digBlack(turnBot2)
  await waitFor(() => bots.every((b) => b.log.slice(m3[b.username]).some((l) => l.includes('がブロックを壊しました'))),
    '2回目の破壊の通知')
  for (const b of bots) {
    if (b !== turnBot2) b.chat('/qj ng')
  }
  await waitFor(() => bots.every((b) => b.log.slice(m3[b.username]).some((l) => l.includes(`${second} アウト`))),
    'アウトの通知')
  await waitFor(() => bots.every((b) => b.log.slice(m3[b.username]).some((l) => l.includes(`${second} は誤り訂正の限界を体験した`))),
    '差し替えた死亡メッセージ')
  await waitFor(() => turnBot2.game.gameMode === 'spectator', 'スペクテイター化')
  await waitFor(() => bots.every((b) => b.log.slice(m3[b.username]).some((l) => l.includes('] 終了。'))),
    '試合終了の通知')
  assert.ok(!bots.some((b) => b.log.slice(m3[b.username]).some((l) => l.includes('の番です'))), '終了後は手番が来ない')

  // もう一度 start すると、死亡した人も復帰して次の試合が始まる
  const m4 = marks(bots)
  command('qj start')
  await turnPlayer(bots, m4)
  await waitFor(() => bots.every((b) => b.game.gameMode === 'adventure'), '死亡した人の復帰')
})

test('待機所の食料チェストに4種類の食料が入っている', { timeout: 60000 }, async (t) => {
  command('whitelist off')
  try { command('qj stop') } catch {}
  const [bot] = await joinAll(t, ['Ivan'])
  t.after(() => { try { command('qj stop') } catch {} })
  command('gamemode adventure Ivan')
  command('execute in minecraft:overworld positioned 0 100 0 run qj create')
  // 待機所の中心(QR中心の25上)へ
  command('tp Ivan 24.5 126 24.5')
  await waitFor(() => bot.entity.position.y > 125, '待機所へのTP')
  const id = bot.registry.blocksByName.chest.id
  const chest = await waitFor(() => bot.findBlock({ matching: id, maxDistance: 6 }), '食料チェスト')
  assert.deepEqual([chest.position.x, chest.position.y, chest.position.z], [24, 126, 20])
  const container = await bot.openContainer(chest)
  const counts = {}
  for (const item of container.containerItems()) counts[item.name] = (counts[item.name] ?? 0) + item.count
  container.close()
  assert.deepEqual(counts, { bread: 384, apple: 384, dried_kelp: 384, baked_potato: 384 })
})
