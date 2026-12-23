package io.github.karashilys.qrjenga;

import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** ブロック破壊、死亡とリスポーン、退出、参加の出入りを、ゲームに反映する。 */
public final class GameListener implements Listener {

    private final JavaPlugin plugin;
    private final GameSession session;
    private final BukkitGameHost host;
    private final StageService stage;
    /** 死亡して、リスポーン後にスペクテイターにする人。 */
    private final Set<UUID> toSpectate = new HashSet<>();

    /**
     * @param plugin プラグイン
     * @param session ゲーム進行
     * @param host Paper側の操作
     * @param stage ステージ
     */
    public GameListener(JavaPlugin plugin, GameSession session, BukkitGameHost host, StageService stage) {
        this.plugin = plugin;
        this.session = session;
        this.host = host;
        this.stage = stage;
    }

    /**
     * start か stop をしたら、リスポーン待ちの記録を捨てる。前の試合の死亡者が、次の試合の開始後にリスポーンしたときは、途中から入った人として扱う。
     */
    public void reset() {
        toSpectate.clear();
    }

    /** @param event 破壊イベント */
    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        GameSession.State state = session.state();
        if (state == GameSession.State.IDLE || state == GameSession.State.READY) {
            return;
        }
        Block block = event.getBlock();
        if (block.getType() != Material.BLACK_CONCRETE || !stage.isInQrArea(block)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        if (state == GameSession.State.PLAYING && player.getUniqueId().equals(session.turnPlayer())) {
            block.setType(Material.WHITE_CONCRETE, false);
            session.blockBroken(player.getUniqueId());
        }
    }

    /** @param event アイテムを捨てるイベント。配ったツルハシは捨てさせない */
    @EventHandler(ignoreCancelled = true)
    public void onDrop(PlayerDropItemEvent event) {
        ItemStack item = event.getItemDrop().getItemStack();
        if (!host.isPickaxe(item)) {
            return;
        }
        event.setCancelled(true);
        Player player = event.getPlayer();
        ItemStack pickaxe = item.clone();
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && !player.isDead() && player.getUniqueId().equals(session.turnPlayer())) {
                host.restorePickaxe(player, pickaxe);
            }
        });
    }

    /** @param event 死亡イベント */
    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player player = event.getPlayer();
        if (!inGame(player)) {
            return;
        }
        List<ItemStack> pickaxes = event.getDrops().stream().filter(host::isPickaxe).toList();
        event.getDrops().removeAll(pickaxes);
        for (ItemStack pickaxe : pickaxes) {
            ItemStack stashed = host.stashedIn(pickaxe);
            if (stashed != null) {
                event.getDrops().add(stashed);
            }
        }
        Component outMessage = host.outDeathMessage(player);
        if (outMessage != null) {
            event.deathMessage(outMessage);
            event.deathScreenMessageOverride(outMessage);
        }
        host.show(player);
        toSpectate.add(player.getUniqueId());
        changedSoon();
    }

    /** @param event リスポーンイベント */
    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        boolean spectate = toSpectate.remove(player.getUniqueId());
        if (stage.world() == null || (!spectate && !inGame(player))) {
            return;
        }
        event.setRespawnLocation(stage.deckSpot());
        if (!spectate) {
            // 試合が始まる前に死亡していた人は、途中から入った人として加える
            admitLater(player);
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                host.spectateFallen(player);
            }
            session.participantsChanged();
        });
    }

    /** @param event 退出イベント */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        host.removePickaxe(player);
        host.show(player);
        toSpectate.remove(player.getUniqueId());
        changedSoon();
    }

    /** @param event 参加イベント */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        admitLater(event.getPlayer());
    }

    /** @param event ワールド移動イベント */
    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        if (event.getFrom().equals(stage.world())) {
            host.removePickaxe(event.getPlayer());
            host.show(event.getPlayer());
            changedSoon();
        }
        admitLater(event.getPlayer());
    }

    /** @param event ゲームモード変更イベント */
    @EventHandler
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        host.clearFallen(player);
        if (!inGame(player)) {
            return;
        }
        boolean returning = player.getGameMode() == GameMode.SPECTATOR
                && event.getNewGameMode() != GameMode.SPECTATOR
                && !toSpectate.contains(player.getUniqueId());
        if (returning) {
            admitLater(player);
        } else {
            changedSoon();
        }
    }

    private boolean inGame(Player player) {
        return session.isRunning() && stage.world() != null && player.getWorld().equals(stage.world());
    }

    /** ゲーム中にワールドに入ったスペクテイター以外の人を、参加者にして待機所へ出す。 */
    private void admitLater(Player player) {
        if (!session.isRunning()) {
            return;
        }
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            // 死亡画面の人は、リスポーンしたときに加える
            if (!player.isOnline() || player.isDead() || stage.world() == null || !player.getWorld().equals(stage.world())) {
                return;
            }
            // 再接続したスペクテイターは参加者に戻らない(別モードに切り替えられた後なら戻る)
            if (player.getGameMode() == GameMode.SPECTATOR) {
                return;
            }
            host.admit(player);
            session.participantsChanged();
        });
    }

    private void changedSoon() {
        plugin.getServer().getScheduler().runTask(plugin, session::participantsChanged);
    }
}
