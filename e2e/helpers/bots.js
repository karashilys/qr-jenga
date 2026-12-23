// ボットの参加・退出。接続先は、runServer で起動した開発用サーバー(127.0.0.1:25565、オフラインモード)。
const { once } = require('node:events')
const mineflayer = require('mineflayer')

/** Mineflayerが対応している最新のバージョン */
const VERSION = '26.1'

/**
 * ボットを1人参加させる。テスト終了時に自動で退出する。
 *
 * @param {import('node:test').TestContext} t テストコンテキスト
 * @param {string} username プレイヤー名
 * @param {object} options createBot に追加で渡す設定(例: 自動でリスポーンさせない { respawn: false })
 * @returns {Promise<import('mineflayer').Bot>} 参加済みのボット(受信したチャットは bot.log に溜める)
 */
async function join (t, username, options = {}) {
  const bot = mineflayer.createBot({
    host: '127.0.0.1',
    port: 25565,
    username,
    auth: 'offline',
    version: VERSION,
    ...options
  })
  bot.log = []
  bot.on('messagestr', (msg) => bot.log.push(msg))
  bot.on('error', (e) => console.error(`[${username}]`, e.message))
  if (t) t.after(() => bot.quit())
  await once(bot, 'spawn')
  return bot
}

/**
 * ボットを複数参加させる。
 *
 * @param {import('node:test').TestContext} t テストコンテキスト
 * @param {string[]} names プレイヤー名
 * @returns {Promise<import('mineflayer').Bot[]>} 参加済みのボット
 */
async function joinAll (t, names) {
  const bots = []
  for (const name of names) bots.push(await join(t, name))
  return bots
}

/**
 * 条件を満たすまで待つ。固定時間の待機は使わず、条件を繰り返し確認する。
 *
 * @param {() => any} fn 真値を返したら完了する関数
 * @param {string} what 待っている内容(タイムアウト時のメッセージ)
 * @param {number} timeoutMs 待つ最大時間(ミリ秒)
 * @returns {Promise<any>} fn が最後に返した値
 */
async function waitFor (fn, what, timeoutMs = 15000) {
  const end = Date.now() + timeoutMs
  for (;;) {
    const v = fn()
    if (v) return v
    if (Date.now() > end) throw new Error(`タイムアウト: ${what}`)
    await new Promise((resolve) => setTimeout(resolve, 100))
  }
}

module.exports = { join, joinAll, waitFor }
