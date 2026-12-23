const { test } = require('node:test')
const assert = require('node:assert')
const { join } = require('../helpers/bots')

test('ボットが26.1で接続できる', { timeout: 60000 }, async (t) => {
  const bot = await join(t, 'Smoke')
  assert.ok(bot.entity, 'エンティティがある')
  console.log('version', bot.version, 'gameMode', bot.game.gameMode)
})
