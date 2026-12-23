// 人間のプレイヤーと一緒に遊ぶためのボット。開発用サーバー(127.0.0.1)に接続する。
//
// 使い方: node e2e/play.js [--bots 2] [--vote ok|ng|random(既定)]
//   1. ボットが参加し、ステージを作る
//   2. 人間が入ってきたら、opにして、5秒後にゲームを始める
//   3. ボットは、手番なら黒を1個壊し、判定者なら少し待って投票する
//   4. 試合が終わったら、10秒後に次の試合を始める。勝者が決まったら、10秒後に最初から始め直す
// 遊んでいる途中は、チャットで「bots ok」「bots ng」「bots random」と送ると、ボットの投票を切り替えられる。
const { join, waitFor } = require('./helpers/bots')
const { command } = require('./helpers/server')

const args = process.argv.slice(2)
const opt = (name, fallback) => {
  const i = args.indexOf(`--${name}`)
  return i >= 0 ? args[i + 1] : fallback
}
const BOT_COUNT = Number(opt('bots', '2'))
let voteMode = opt('vote', 'random')
const NAMES = ['BotA', 'BotB', 'BotC', 'BotD'].slice(0, BOT_COUNT)

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const log = (...a) => console.log(new Date().toLocaleTimeString(), ...a)

/** 黒ブロックの隣へ移動して、1個壊す */
async function digBlack (bot) {
  const id = bot.registry.blocksByName.black_concrete.id
  const target = await waitFor(() => bot.findBlock({ matching: id, maxDistance: 64 }), '黒コンクリート')
  const p = target.position
  command(`tp ${bot.username} ${p.x + 0.5} ${p.y + 1} ${p.z + 0.5}`)
  await waitFor(() => bot.entity.position.distanceTo(p) < 3, 'TPの反映')
  await bot.dig(bot.blockAt(p), true)
}

/** 投票する */
function vote (bot) {
  const mode = voteMode === 'random' ? (Math.random() < 0.5 ? 'ok' : 'ng') : voteMode
  log(`${bot.username}: ${mode}`)
  bot.chat(`/qj ${mode}`)
}

/** 新しいゲームの準備: 全員をサバイバルに戻して、ステージを作り、始める */
function newGame () {
  try { command('qj stop') } catch {}
  command('gamemode survival @a')
  command('execute in minecraft:overworld positioned 0 100 0 run qj create')
  return command('qj start')
}

async function main () {
  command('whitelist off')
  try { command('qj stop') } catch {}
  const bots = []
  for (const name of NAMES) bots.push(await join(null, name))
  const botNames = new Set(NAMES)
  process.on('SIGINT', () => { bots.forEach((b) => b.quit()); process.exit(0) })

  for (const bot of bots) {
    bot.on('messagestr', async (msg) => {
      try {
        const chat = /^<\w+> bots (ok|ng|random)$/.exec(msg)
        if (chat && bot === bots[0]) {
          voteMode = chat[1]
          log(`ボットの投票: ${voteMode}`)
        }
        if (msg.startsWith(`[QRジェンガ] ${bot.username} の番です。黒いブロック`)) {
          await sleep(2000)
          log(`${bot.username}: 壊す`)
          await digBlack(bot)
        } else if (msg.includes('[読めた]') && msg.includes('[読めない]')) {
          await sleep(2000 + Math.random() * 4000)
          vote(bot)
        } else if (bot === bots[0] && msg.includes('] 終了。')) {
          log(msg)
          await sleep(10000)
          log('次の試合を始める')
          log(command('qj start').trim() || '次の試合を開始')
        } else if (bot === bots[0] && msg.includes('の勝ち')) {
          log(msg)
          await sleep(10000)
          log('最初から始め直す')
          newGame()
        } else if (bot === bots[0] && msg.startsWith('[QRジェンガ]')) {
          log(msg)
        }
      } catch (e) {
        log(`${bot.username}: エラー ${e.message}`)
      }
    })
  }

  command('execute in minecraft:overworld positioned 0 100 0 run qj create')
  log(`ボット ${NAMES.join(', ')} が参加しました。ステージを作りました。人間のプレイヤーを待っています…`)
  const human = await waitFor(
    () => Object.keys(bots[0].players).find((n) => !botNames.has(n)), '人間のプレイヤー', 24 * 3600 * 1000)
  log(`${human} が参加しました。opにして、5秒後に始めます`)
  command(`op ${human}`)
  await sleep(5000)
  command('gamemode survival @a')
  log(command('qj start').trim() || 'ゲーム開始')
}

main().catch((e) => { console.error(e); process.exit(1) })
