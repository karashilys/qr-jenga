package io.github.karashilys.qrjenga;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemAdventurePredicate;
import io.papermc.paper.block.BlockPredicate;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.keys.BlockTypeKeys;
import io.papermc.paper.registry.set.RegistrySet;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** {@link GameSession} の操作を、Paper APIで実装する。 */
public final class BukkitGameHost implements GameSession.Host {

    private final JavaPlugin plugin;
    private final StageService stage;
    private final Messages messages;
    /** アウトで死亡させている最中の人。それ以外は null。 */
    private UUID dyingByOut;
    private final NamespacedKey pickaxeKey;
    /** ツルハシに持たせる、預かったアイテム。 */
    private final NamespacedKey stashKey;
    /** 死亡によってスペクテイターにした人の印。 */
    private final NamespacedKey fallenKey;

    /**
     * @param plugin プラグイン
     * @param stage ステージ
     * @param messages 文面
     */
    public BukkitGameHost(JavaPlugin plugin, StageService stage, Messages messages) {
        this.plugin = plugin;
        this.stage = stage;
        this.messages = messages;
        this.pickaxeKey = new NamespacedKey(plugin, "pickaxe");
        this.stashKey = new NamespacedKey(plugin, "stash");
        this.fallenKey = new NamespacedKey(plugin, "fallen");
    }

    @Override
    public Collection<UUID> participants() {
        World world = stage.world();
        if (world == null) {
            return List.of();
        }
        return world.getPlayers().stream()
                .filter(BukkitGameHost::isParticipant)
                .map(Player::getUniqueId)
                .toList();
    }

    @Override
    public Collection<UUID> startCandidates() {
        World world = stage.world();
        if (world == null) {
            return List.of();
        }
        return world.getPlayers().stream()
                .filter(p -> isParticipant(p) || (!p.isDead() && isFallen(p)))
                .map(Player::getUniqueId)
                .toList();
    }

    /**
     * 死亡した人をスペクテイターにして、次の start で復帰させる印を付ける。
     *
     * @param player 対象
     */
    public void spectateFallen(Player player) {
        player.setGameMode(GameMode.SPECTATOR);
        // ゲームモードの変更で印が消えるので、変更の後に付ける
        player.getPersistentDataContainer().set(fallenKey, PersistentDataType.BYTE, (byte) 1);
    }

    /**
     * 次の start で復帰させる印を消す。
     *
     * @param player 対象
     */
    public void clearFallen(Player player) {
        player.getPersistentDataContainer().remove(fallenKey);
    }

    private boolean isFallen(Player player) {
        return player.getPersistentDataContainer().has(fallenKey, PersistentDataType.BYTE);
    }

    /**
     * @param player プレイヤー
     * @return スペクテイターでなく、死亡していなければ true
     */
    public static boolean isParticipant(Player player) {
        return player.getGameMode() != GameMode.SPECTATOR && !player.isDead();
    }

    /**
     * ゲーム中にワールドへ入った人、またはスペクテイターから復帰した人を、参加者として待機所に出す。
     *
     * @param player 対象
     */
    public void admit(Player player) {
        show(player);
        if (player.getGameMode() != GameMode.ADVENTURE) {
            player.setGameMode(GameMode.ADVENTURE);
        }
        player.teleport(stage.deckSpot());
    }

    @Override
    public void gameStarted(List<UUID> players) {
        try {
            stage.redraw();
        } catch (GameException e) {
            plugin.getLogger().warning(messages.plain(e));
        }
        stage.refillFoodChest();
        for (UUID id : players) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                admit(p);
            }
        }
    }

    @Override
    public void turnStarted(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p == null) {
            return;
        }
        p.teleport(stage.turnSpot());
        givePickaxe(p);
        TagResolver player = Messages.value("player", p.getName());
        p.sendMessage(messages.get(MessageKey.TURN_SELF, player));
        p.sendActionBar(messages.get(MessageKey.TURN_ACTIONBAR, player));
        Component others = messages.get(MessageKey.TURN_OTHERS, player);
        for (Player other : stage.world().getPlayers()) {
            if (other != p) {
                other.sendMessage(others);
            }
        }
    }

    @Override
    public void turnEnded(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            removePickaxe(p);
        }
    }

    @Override
    public void judgingStarted(UUID breakerId) {
        Component broken = messages.get(MessageKey.JUDGING_BROKEN, Messages.value("player", nameOf(breakerId)));
        Component waiting = messages.get(MessageKey.JUDGING_WAITING);
        Component prompt = messages.get(MessageKey.JUDGING_PROMPT,
                Messages.component("ok", messages.get(MessageKey.JUDGING_OK_BUTTON)),
                Messages.component("ng", messages.get(MessageKey.JUDGING_NG_BUTTON)));
        for (Player p : stage.world().getPlayers()) {
            if (!isParticipant(p)) {
                continue;
            }
            // 待機所にいた人は動かさない。足場にいる破壊者だけを戻す
            if (p.getUniqueId().equals(breakerId)) {
                p.teleport(stage.deckSpot());
            }
            hide(p);
            p.sendMessage(broken);
            p.sendMessage(p.getUniqueId().equals(breakerId) ? waiting : prompt);
        }
    }

    @Override
    public void voteAccepted(UUID id, boolean ok, boolean changed) {
        Player p = Bukkit.getPlayer(id);
        if (p == null) {
            return;
        }
        MessageKey key = changed
                ? (ok ? MessageKey.VOTE_CHANGED_OK : MessageKey.VOTE_CHANGED_NG)
                : (ok ? MessageKey.VOTE_REPORTED_OK : MessageKey.VOTE_REPORTED_NG);
        p.sendMessage(messages.get(key));
    }

    @Override
    public void voteProgress(int voted, int judges) {
        Component bar = messages.get(MessageKey.VOTE_PROGRESS,
                Messages.value("voted", voted), Messages.value("judges", judges));
        for (Player p : stage.world().getPlayers()) {
            if (isParticipant(p)) {
                p.sendActionBar(bar);
            }
        }
    }

    @Override
    public void safe(UUID next) {
        showAll();
        stage.world().sendMessage(next == null
                ? messages.get(MessageKey.RESULT_SAFE_NO_NEXT)
                : messages.get(MessageKey.RESULT_SAFE, Messages.value("next", nameOf(next))));
    }

    @Override
    public void out(UUID victim) {
        showAll();
        TagResolver player = Messages.value("player", nameOf(victim));
        World world = stage.world();
        world.sendMessage(messages.get(MessageKey.RESULT_OUT, player));
        world.showTitle(Title.title(messages.get(MessageKey.RESULT_OUT_TITLE, player),
                messages.get(MessageKey.RESULT_OUT_SUBTITLE, player)));
        Player p = Bukkit.getPlayer(victim);
        if (p != null) {
            removePickaxe(p);
            dyingByOut = victim;
            try {
                // 死亡イベントは setHealth の中で発生する
                p.setHealth(0);
            } finally {
                dyingByOut = null;
            }
        }
    }

    /**
     * @param player 死亡した人
     * @return アウトによる死亡なら差し替える死亡メッセージ。それ以外の死亡なら null
     */
    Component outDeathMessage(Player player) {
        if (!player.getUniqueId().equals(dyingByOut)) {
            return null;
        }
        return messages.get(MessageKey.RESULT_DEATH_MESSAGE, Messages.value("player", player.getName()));
    }

    @Override
    public void matchEnded() {
        stage.world().sendMessage(messages.get(MessageKey.RESULT_MATCH_ENDED));
    }

    @Override
    public void won(UUID winner) {
        showAll();
        World world = stage.world();
        if (winner == null) {
            world.sendMessage(messages.get(MessageKey.RESULT_NO_WINNER));
            return;
        }
        TagResolver player = Messages.value("player", nameOf(winner));
        world.showTitle(Title.title(messages.get(MessageKey.RESULT_WON_TITLE, player),
                messages.get(MessageKey.RESULT_WON_SUBTITLE, player)));
        world.sendMessage(messages.get(MessageKey.RESULT_WON, player));
    }

    @Override
    public void stopped() {
        showAll();
        if (stage.world() != null) {
            stage.world().sendMessage(messages.get(MessageKey.GAME_STOPPED));
        }
    }

    /**
     * @param player 対象
     * @return ツルハシを持っていれば true
     */
    public boolean hasPickaxe(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isPickaxe(item)) {
                return true;
            }
        }
        return isPickaxe(player.getItemOnCursor());
    }

    /**
     * @param item アイテム
     * @return このプラグインが配ったツルハシなら true
     */
    public boolean isPickaxe(ItemStack item) {
        return item != null && item.getType() == Material.IRON_PICKAXE
                && item.getItemMeta().getPersistentDataContainer().has(pickaxeKey, PersistentDataType.BYTE);
    }

    /**
     * 配ったツルハシを回収し、預かったアイテムがあれば、その枠に戻す。
     *
     * @param player 対象
     */
    public void removePickaxe(Player player) {
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.getSize(); i++) {
            ItemStack item = inv.getItem(i);
            if (isPickaxe(item)) {
                inv.setItem(i, stashedIn(item));
            }
        }
        ItemStack cursor = player.getItemOnCursor();
        if (isPickaxe(cursor)) {
            player.setItemOnCursor(stashedIn(cursor));
        }
    }

    /**
     * @param pickaxe 配ったツルハシ
     * @return ツルハシを渡すときに預かったアイテム。なければ null
     */
    public ItemStack stashedIn(ItemStack pickaxe) {
        byte[] bytes = pickaxe.getItemMeta().getPersistentDataContainer().get(stashKey, PersistentDataType.BYTE_ARRAY);
        return bytes == null ? null : ItemStack.deserializeBytes(bytes);
    }

    /**
     * 捨てようとしたツルハシが、持ち物の空きがなくて戻らなかったときに、持たせ直す。
     *
     * @param player 手番の人
     * @param pickaxe 捨てようとしたツルハシ
     */
    public void restorePickaxe(Player player, ItemStack pickaxe) {
        if (!hasPickaxe(player)) {
            holdPickaxe(player, pickaxe);
        }
    }

    private void givePickaxe(Player p) {
        removePickaxe(p);
        ItemStack pick = new ItemStack(Material.IRON_PICKAXE);
        pick.editMeta(meta -> {
            meta.displayName(messages.get(MessageKey.ITEM_PICKAXE));
            meta.setUnbreakable(true);
            meta.getPersistentDataContainer().set(pickaxeKey, PersistentDataType.BYTE, (byte) 1);
        });
        pick.setData(DataComponentTypes.CAN_BREAK, ItemAdventurePredicate.itemAdventurePredicate()
                .addPredicate(BlockPredicate.predicate()
                        .blocks(RegistrySet.keySet(RegistryKey.BLOCK, BlockTypeKeys.BLACK_CONCRETE))
                        .build())
                .build());
        holdPickaxe(p, pick);
    }

    /** ツルハシをホットバーに入れて、手に持たせる。空きがなければ、1番のアイテムを預かる。 */
    private void holdPickaxe(Player p, ItemStack pick) {
        PlayerInventory inv = p.getInventory();
        int slot = -1;
        for (int i = 0; i < 9; i++) {
            if (inv.getItem(i) == null) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            ItemStack first = inv.getItem(0);
            if (stashedIn(pick) == null) {
                byte[] bytes = first.serializeAsBytes();
                pick.editMeta(meta -> meta.getPersistentDataContainer()
                        .set(stashKey, PersistentDataType.BYTE_ARRAY, bytes));
            } else {
                // すでに別のアイテムを預かっている(持たせ直しのときだけ)
                p.getWorld().dropItem(p.getLocation(), first);
            }
            slot = 0;
        }
        inv.setItem(slot, pick);
        inv.setHeldItemSlot(slot);
    }

    /**
     * 投票中に、他の人が重なって読みづらくならないよう、透明にする(頭上の名前も見えなくなる)。
     *
     * @param player 対象
     */
    public void hide(Player player) {
        player.addPotionEffect(new PotionEffect(
                PotionEffectType.INVISIBILITY, PotionEffect.INFINITE_DURATION, 0, false, false, false));
    }

    /**
     * 透明化を解除する。
     *
     * @param player 対象
     */
    public void show(Player player) {
        player.removePotionEffect(PotionEffectType.INVISIBILITY);
    }

    /** ステージのワールドにいる全員の透明化を解除する。 */
    private void showAll() {
        if (stage.world() != null) {
            stage.world().getPlayers().forEach(this::show);
        }
    }

    private static String nameOf(UUID id) {
        Player p = Bukkit.getPlayer(id);
        if (p != null) {
            return p.getName();
        }
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name != null ? name : id.toString();
    }
}
