const { test } = require('node:test')
const assert = require('node:assert')
const { join, waitFor } = require('../helpers/bots')
const { command } = require('../helpers/server')

/** 開始前の状態をそろえて、ステージを作ってゲームを始める */
async function setup (t, names, options = {}, beforeStart = () => {}) {
  command('whitelist off')
  try { command('qj stop') } catch {}
  const bots = await Promise.all(names.map((n) => join(t, n, options)))
  t.after(() => { try { command('qj stop') } catch {} })
  for (const n of names) command(`gamemode survival ${n}`)
  await waitFor(() => bots.every((b) => b.game.gameMode === 'survival'), '開始前のサバイバル化')
  command('execute in minecraft:overworld positioned 0 100 0 run qj create')
  beforeStart()
  command('qj start')
  await waitFor(() => bots.every((b) => b.game.gameMode === 'adventure'), 'アドベンチャーモード')
  const re = /^\[QRジェンガ\] (\w+) の番です。黒いブロック/
  const turn = await waitFor(() => {
    for (const b of bots) {
      for (const line of b.log) {
        const m = re.exec(line)
        if (m) return m[1]
      }
    }
  }, '手番の通知')
  return { bots, turn: bots.find((b) => b.username === turn) }
}

async function nearBlack (bot) {
  const id = bot.registry.blocksByName.black_concrete.id
  const target = await waitFor(() => bot.findBlock({ matching: id, maxDistance: 64 }), '黒コンクリートが見える')
  const p = target.position
  command(`tp ${bot.username} ${p.x + 0.5} ${p.y + 1} ${p.z + 0.5}`)
  await waitFor(() => bot.entity.position.distanceTo(p) < 3, 'TPの反映')
  return p
}

test('手番でない人は黒を壊せない', { timeout: 60000 }, async (t) => {
  const { bots, turn } = await setup(t, ['Dave', 'Erin'])
  const other = bots.find((b) => b !== turn)
  const p = await nearBlack(other)
  // ツルハシがないので、壊そうとしても黒のまま
  await Promise.race([
    other.dig(other.blockAt(p), true).catch(() => {}),
    new Promise((resolve) => setTimeout(resolve, 3000))
  ])
  assert.equal(other.blockAt(p).name, 'black_concrete')
  assert.ok(!bots.some((b) => b.log.some((l) => l.includes('がブロックを壊しました'))))
})

test('2人でngが出ると破壊者がアウトになり、残った人の勝ちになる', { timeout: 60000 }, async (t) => {
  const { bots, turn } = await setup(t, ['Frank', 'Grace'])
  const other = bots.find((b) => b !== turn)
  const p = await nearBlack(turn)
  await turn.dig(turn.blockAt(p), true)
  await waitFor(() => other.log.some((l) => l.includes('がブロックを壊しました')), '破壊の通知')
  other.chat('/qj ng')
  await waitFor(() => bots.every((b) => b.log.some((l) => l.includes(`${turn.username} アウト`))), 'アウトの通知')
  await waitFor(() => bots.every((b) => b.log.some((l) => l.includes(`${other.username} の勝ち`))), '勝者の通知')
  await waitFor(() => turn.game.gameMode === 'spectator', '死亡した人のスペクテイター化')
  // 死亡した人も復帰するので、2人でも続けて次の試合を始められる
  command('qj start')
  await waitFor(() => turn.game.gameMode === 'adventure', '死亡した人の復帰')
})

test('opがスペクテイターにした人は、start しても復帰しない', { timeout: 60000 }, async (t) => {
  const { bots } = await setup(t, ['Uma', 'Vera', 'Walt'])
  const [out, ...rest] = bots
  command('qj stop')
  command(`gamemode spectator ${out.username}`)
  await waitFor(() => out.game.gameMode === 'spectator', 'スペクテイター化')
  const from = rest[0].log.length
  command('qj start')
  await waitFor(() => rest[0].log.slice(from).some((l) => l.includes('の番です')), '次の試合の開始')
  await new Promise((resolve) => setTimeout(resolve, 1000))
  assert.equal(out.game.gameMode, 'spectator')
})

test('死亡画面のまま次の試合が始まった人は、リスポーンすると参加者に加わる', { timeout: 60000 }, async (t) => {
  const { bots, turn } = await setup(t, ['Xena', 'Yuri', 'Zack'], { respawn: false })
  const p = await nearBlack(turn)
  await turn.dig(turn.blockAt(p), true)
  await waitFor(() => bots.every((b) => b.log.some((l) => l.includes('がブロックを壊しました'))), '破壊の通知')
  command('qj out')
  await waitFor(() => turn.health === 0, '死亡')
  command('qj start')
  await waitFor(() => bots.filter((b) => b !== turn).some((b) => b.log.filter((l) => l.includes('の番です')).length > 1), '次の試合の開始')
  turn.respawn()
  await waitFor(() => turn.health > 0, 'リスポーン')
  await waitFor(() => turn.entity.position.y > 125, '待機所に出る')
  await new Promise((resolve) => setTimeout(resolve, 1000))
  assert.equal(turn.game.gameMode, 'adventure')
})

test('持ち物が満杯でもツルハシを持て、捨てられず、壊した後に元のアイテムが戻る', { timeout: 90000 }, async (t) => {
  const names = ['Dave', 'Erin']
  const fill = () => {
    for (const n of names) {
      command(`clear ${n}`)
      command(`item replace entity ${n} hotbar.0 with diamond 5`)
      command(`give ${n} stone ${64 * 35}`)
    }
  }
  t.after(() => { for (const n of names) { try { command(`clear ${n}`) } catch {} } })
  const { turn } = await setup(t, names, {}, fill)
  const has = (slot, item) => /passed|成功/.test(command(`execute if items entity ${turn.username} ${slot} minecraft:${item}`))
  const slot = () => turn.inventory.slots[36]?.name
  await waitFor(() => slot() === 'iron_pickaxe', 'ツルハシの付与')
  assert.ok(!has('container.*', 'diamond'), '1番のアイテムは預かっている')

  // Qキー(1個捨てる)
  turn.setQuickBarSlot(0)
  turn._client.write('block_dig', { status: 4, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
  await new Promise((resolve) => setTimeout(resolve, 1000))
  assert.ok(has('container.*', 'iron_pickaxe'), 'Qキーでは捨てられない')
  // インベントリの外へ捨てる
  await waitFor(() => slot() === 'iron_pickaxe', 'ツルハシが手元に戻る')
  await turn.tossStack(turn.inventory.slots[36]).catch(() => {})
  await new Promise((resolve) => setTimeout(resolve, 1000))
  assert.ok(has('container.*', 'iron_pickaxe'), 'インベントリの外へも捨てられない')

  const p = await nearBlack(turn)
  turn.setQuickBarSlot(0)
  await turn.dig(turn.blockAt(p), true)
  await waitFor(() => turn.log.some((l) => l.includes('がブロックを壊しました')), '破壊の通知')
  assert.ok(!has('container.*', 'iron_pickaxe'), 'ツルハシを回収する')
  assert.ok(has('container.*', 'diamond[count=5]'), '預かったアイテムが戻る')
})

test('投票中に判定者が退出しても進行する', { timeout: 60000 }, async (t) => {
  const { bots, turn } = await setup(t, ['Heidi', 'Ivan', 'Judy'])
  const judges = bots.filter((b) => b !== turn)
  const p = await nearBlack(turn)
  await turn.dig(turn.blockAt(p), true)
  await waitFor(() => judges.every((b) => b.log.some((l) => l.includes('がブロックを壊しました'))), '破壊の通知')
  judges[0].chat('/qj ng')
  await waitFor(() => judges[0].log.some((l) => l.includes('『読めない』を報告しました')), '投票の受付')
  // もう1人の判定者が退出すると、投票済みの ng だけが残り、全員投票済みとしてアウトになる
  judges[1].quit()
  await waitFor(() => turn.log.some((l) => l.includes(`${turn.username} アウト`)), '退出後の確定(全員ng)')
})
