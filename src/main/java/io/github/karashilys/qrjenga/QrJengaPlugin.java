package io.github.karashilys.qrjenga;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.List;

/** QRコードジェンガのエントリポイント。初期化とコマンド登録を行う。 */
public final class QrJengaPlugin extends JavaPlugin {

    /** 投票の時間切れを確認する間隔(tick)。 */
    private static final long TICK_INTERVAL = 10L;

    private GameSession session;

    /** 設定を読み、各部品を組み立てて、コマンドとイベントを登録する。 */
    @Override
    public void onEnable() {
        saveDefaultConfig();
        Settings settings = new Settings(getConfig());
        if (settings.configuredMinPlayers() < Settings.MIN_PLAYERS_FLOOR) {
            getLogger().warning("game.min-players は " + Settings.MIN_PLAYERS_FLOOR + " 以上にしてください。"
                    + settings.minPlayers() + " として扱います");
        }
        Messages messages = Messages.load(this);
        StageService stage = new StageService(this, settings);
        BukkitGameHost host = new BukkitGameHost(this, stage, messages);
        session = new GameSession(host, settings.minPlayers(), settings.voteSeconds(), System::currentTimeMillis);
        GameListener listener = new GameListener(this, session, host, stage);
        getServer().getPluginManager().registerEvents(listener, this);

        // ワールドの読み込み後に、保存してあるステージを復元する
        getServer().getScheduler().runTask(this, () -> {
            if (stage.load()) {
                try {
                    session.stageCreated();
                } catch (GameException e) {
                    getLogger().warning(messages.plain(e));
                }
            }
        });
        getServer().getScheduler().runTaskTimer(this, session::tick, TICK_INTERVAL, TICK_INTERVAL);

        QrJengaCommand command = new QrJengaCommand(stage, session, listener, messages);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(command.build().build(), "QRコードジェンガの操作", List.of("qj")));
    }

    /** 進行中のゲームを終了する(手番の人のツルハシを回収する)。 */
    @Override
    public void onDisable() {
        if (session != null) {
            try {
                session.stop();
            } catch (GameException ignored) {
                // ゲーム中でなければ何もしない
            }
        }
    }
}
