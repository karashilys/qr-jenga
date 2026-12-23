// 開発用サーバーへ、RCONでコンソールコマンドを送る(tools/rcon.py を使う)。
const { execFileSync } = require('node:child_process')
const path = require('node:path')

const ROOT = path.join(__dirname, '..', '..')

/**
 * コンソールコマンドを実行する。
 *
 * @param {string} cmd 先頭の / を除いたコマンド
 * @returns {string} サーバーの応答
 */
function command (cmd) {
  return execFileSync('uv', ['run', 'tools/rcon.py', cmd], { cwd: ROOT, encoding: 'utf8' })
}

module.exports = { command }
