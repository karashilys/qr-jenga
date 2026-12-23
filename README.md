# qr-jenga

[![CI](https://github.com/karashilys/qr-jenga/actions/workflows/ci.yml/badge.svg)](https://github.com/karashilys/qr-jenga/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/karashilys/qr-jenga)](https://github.com/karashilys/qr-jenga/releases/latest)
![Paper](https://img.shields.io/badge/Paper-26.1.2-blue)
![Java](https://img.shields.io/badge/Java-25-orange)
[![License](https://img.shields.io/github/license/karashilys/qr-jenga)](LICENSE)

QRコードを1ブロックずつ壊していくデスゲームプラグイン  
読めなくしたやつが死ぬ

![QRコードの上で死亡したプレイヤー](docs/image.png)

床に黒/白コンクリートで描いたQRコードから、順番に黒を1個ずつ壊します。壊すたびに全員がスマホで読み、誰も読めなければ、直前に壊した人が死亡して試合終了です。

先行事例: [QRコードジェンガ](https://makir0n.github.io/QRCodeJenga/)

## 導入

1. [Paper 26.1.2 のダウンロードページ](https://fill-ui.papermc.io/projects/paper/version/26.1.2) から、一番新しいビルドのサーバー(`paper-26.1.2-<ビルド番号>.jar`)をダウンロード(Folia は非対応)
   - 26.1.2 は最新版ではありません。[papermc.io](https://papermc.io/downloads/paper) のトップに出る版ではなく、上のページを使ってください
2. [Releases](https://github.com/karashilys/qr-jenga/releases) から最新の `qr-jenga-<版>.jar` をダウンロード
3. サーバーの `plugins/` フォルダに置き、サーバーを起動

設定ファイルを用意しなくても、jarだけで既定の設定とステージで動きます。QR生成に使う [ZXing](https://github.com/zxing/zxing) はjarに含まず、初回の起動時にサーバーがMaven Centralのミラーからダウンロードします(インターネット接続が必要です)。

## 遊び方

QRコードを読めるスマホを、各自で用意してください。

1. op権限の人が `/qj create` でステージを配置します。立っている位置を角にして建つので、**周りの地形は上書きされ、元に戻りません**
2. `/qj start` で参加者が上空の待機所に集まります(2人以上)
3. 手番の人はツルハシを受け取って床に降り、QRの黒を1個壊します。壊した場所は白になります
4. ほかの全員が待機所からQRを見下ろしてスマホで読み、チャットの「読めた」か「読めない」を押します
5. 1人でも読めたらセーフで、次の手番へ。全員が読めなければ、壊した人はアウトです
6. もう一度 `/qj start` すると、アウトになった人も復帰して、新しいQRで次の試合が始まります

アウトや退出で参加者が1人になったら、その人の勝ちです。

### 始める前に

- 全員がQRを読めることを確かめてください。読めないと、最初に壊した人が何もしていないのに死にます
- `/time set day` と `/weather clear` を実行しておきます
- モブが湧かないように、難易度をピースフルにするのがおすすめです
- スマホで読むときは、画面の輝度を上げ、F1でGUIを消すと読みやすくなります

## コマンド

`/qj` は `/qrjenga` のエイリアスです。

| コマンド | 権限 | 内容 |
|---|---|---|
| `/qj create [text]` | op | 実行者の位置にステージを配置してQRを描く。`text` を指定すると、そのテキストだけをQRにする |
| `/qj start` | op | QRを描き直し、参加者を待機所に集めて試合を始める |
| `/qj ok` / `/qj ng` | 全員 | 読めた / 読めない を投票する |
| `/qj out` | op | 手動で直前の破壊者をアウトにする |
| `/qj safe` | op | 手動でセーフにする |
| `/qj stop` | op | ゲームを終了する |

### 細かい決まり

- 最初の「読めた」から30秒経つと、全員の投票を待たずにセーフになります
- 待機所には食料チェストがあり、`/qj start` のたびに補充されます
- 放置している人や荒らしは、`/gamemode spectator` で参加者から外せます

## 設定

`plugins/QrJenga/` に書き出されるファイルを、変えたいときだけ編集します。

| ファイル | 内容 |
|---|---|
| `config.yml` | QRにするテキスト、誤り訂正レベル、最少人数、投票時間など |
| `messages.yml` | ゲーム中の文面(MiniMessage形式) |
| `stage.nbt` | ステージの建物。ストラクチャーブロックで作ったものに差し替えられる |

詳しい仕様は [docs/qr-jenga-design.md](docs/qr-jenga-design.md) を参照してください。

## 開発

次のツールが必要です。

| ツール | 使う場面 |
|---|---|
| JDK 25 | ビルド、単体テスト、開発用サーバー |
| [Node.js](https://nodejs.org/) 22以上 | E2Eテスト |
| [uv](https://docs.astral.sh/uv/) | E2Eテスト(RCONでのコマンド送信)、ステージの生成 |

ビルドするだけなら、JDKだけで足ります。

`runServer` は `run/` でPaperを起動します。初回はMinecraftのEULA([https://aka.ms/MinecraftEULA](https://aka.ms/MinecraftEULA))への同意が必要です。`run/eula.txt` の `eula=false` を `eula=true` に書き換えてください。

### ビルド

```
./gradlew build
```

`build/libs/qr-jenga-<版>.jar` ができます。

### テスト

| コマンド | 内容 |
|---|---|
| `./gradlew test` | 単体テスト(JUnit)。QRの生成と読み取り、座標の変換、投票と状態遷移、文面の定義 |
| `npm test --prefix e2e` | E2Eテスト([Mineflayer](https://github.com/PrismarineJS/mineflayer))。ボットを参加させて、起動中の開発用サーバーで動作を確かめる |

E2Eテストは、初回に `npm install --prefix e2e` が必要です。サーバーへのコマンドはRCONで送るため、`run/server.properties` で次を設定しておきます。テストはホワイトリストを無効にするので、ローカル専用のサーバーで実行してください。

```
online-mode=false
server-ip=127.0.0.1
enable-rcon=true
rcon.password=<任意のパスワード>
```

### 開発用サーバー

```
./gradlew runServer
```

`run/` でプラグイン入りのPaperサーバーが起動します。

### ステージの生成

```
uv run tools/make_stage_nbt.py
```

jarに同梱するステージ(`src/main/resources/stage.nbt`)を生成し、上書きします。

## ライセンス

[MIT License](LICENSE)

QRコードは株式会社デンソーウェーブの登録商標です。
