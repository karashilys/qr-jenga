# QRコードジェンガ デスゲーム

友達と雑に遊ぶ、一発ネタのデスゲーム用ハーネスプラグイン。

## 技術スタック

- 技術: Paper API 26.1.2系、Java 25、Gradle(Kotlin DSL)、`compileOnly("io.papermc.paper:paper-api:26.1.2.build.+")`、`src/main/resources/plugin.yml`
- メインクラスは `Main` ではなく用途が分かる名前にする
- テストは JUnit、実サーバー検証は `run-paper` を使う想定

## 開発用サーバーの操作

Claudeはサーバーの標準入力に触れないため、RCONでコマンドを送る。

- 起動: `./gradlew runServer` を `run_in_background` で実行する。起動完了はログの `RCON running on` / `Done (` で判断する。
- コマンド送信: `uv run tools/rcon.py "<command>"`(先頭の `/` は不要)。接続先とパスワードは `run/server.properties` から読む。
- 停止: `uv run tools/rcon.py "stop"`。プロセスの強制終了はしない。
- ログ: `run/logs/latest.log`
- 再起動運用: コードを変えたら `stop` で止め、`./gradlew runServer` で起動し直す(`runServer` が再ビルドする)。


## 規約

- リリースjarにデバッグ/隠しコマンドや権限による特別動作を含めない。動作確認はバニラのコマンドを使い、検証補助機能はテスト専用ビルドにのみ含める。
- 仕様書・ドキュメントは日本語
- 仕様変更時は先にドキュメントを修正し、次にコードを書き換える

## E2Eテスト(Mineflayer)

プレイヤーが必要な動作は、`e2e/` のMineflayerのボットで確認する。Mineflayerが対応する最新は26.1のため、Paperは26.1.2を使う。

- 前提: `./gradlew runServer` で開発用サーバーを起動しておく。接続先は `127.0.0.1:25565`(`run/server.properties` で `online-mode=false`、`server-ip=127.0.0.1`)。ローカルのみで、外部には公開しない。
- 実行: `npm test --prefix e2e`(初回は `npm install --prefix e2e`)。サーバーへのコマンドはRCON(`tools/rcon.py`)で送る。
- ホワイトリストが有効だとボットが弾かれるため、テストが `whitelist off` を実行する。
- `.github/workflows/e2e.yml` は作らない。
