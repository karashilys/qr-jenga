package io.github.karashilys.qrjenga;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * ゲームの状態、手番、投票、試合の終了。試合は1人のアウトで終わり、もう一度 start すると次の試合になる。Bukkit APIには依存せず、実際の操作は {@link Host} に任せる。
 * 参加者は {@link Host#participants()} が返す人で表し、参加の記録は持たない(手番の順番だけを持つ)。
 */
public final class GameSession {

    /** ゲームの状態。 */
    public enum State { IDLE, READY, PLAYING, JUDGING, ENDED }

    /** 投票の結果。 */
    public enum VoteResult { ACCEPTED, NOT_JUDGING, NOT_PARTICIPANT, IS_BREAKER }

    /** ゲームの外側(Minecraft)への操作。 */
    public interface Host {
        /** @return いまの参加者(ワールドにいて、スペクテイターでなく、死亡していない人) */
        Collection<UUID> participants();

        /** @return start したら参加者になる人(いまの参加者と、死亡によってスペクテイターになった人) */
        Collection<UUID> startCandidates();

        /** 開始時: QRを描き直し、食料を補充して、全員をアドベンチャーモードにして待機所へTPする。@param players 参加者 */
        void gameStarted(List<UUID> players);

        /** 手番の開始: 足場へTPし、ツルハシを渡して、通知する。@param player 手番の人 */
        void turnStarted(UUID player);

        /** 手番の終了: ツルハシを回収する。@param player 手番だった人 */
        void turnEnded(UUID player);

        /** 破壊の直後: 破壊者を待機所へ戻し、全員を透明にして、判定者に投票ボタンを表示する。@param breaker 破壊者 */
        void judgingStarted(UUID breaker);

        /** 投票を受け付けた。@param player 投票者 @param ok ok なら true @param changed 押し直しなら true */
        void voteAccepted(UUID player, boolean ok, boolean changed);

        /** 投票の途中経過。@param voted 投票済みの人数 @param judges 判定者の人数 */
        void voteProgress(int voted, int judges);

        /** セーフの確定。@param next 次の手番の人(いなければ null) */
        void safe(UUID next);

        /** アウトの確定: 死亡させる。@param victim 死亡する人 */
        void out(UUID victim);

        /** アウトによる試合の終了(参加者が2人以上残っているとき)。 */
        void matchEnded();

        /** 勝者の確定。@param winner 勝者(いなければ null) */
        void won(UUID winner);

        /** ゲームの終了(stop)。 */
        void stopped();
    }

    private final Host host;
    private final long voteMillis;
    private final int minPlayers;
    private final LongSupplier clock;

    private State state = State.IDLE;
    /** 手番の順番。 */
    private final List<UUID> order = new ArrayList<>();
    /** 手番の位置({@link #order} の添字)。 */
    private int cursor;
    /** 手番の人が順番から外れ、cursor がすでに次の人を指しているとき true。 */
    private boolean cursorShifted;
    private UUID turnPlayer;
    private UUID lastBreaker;
    /** アウトにした人。リスポーンしてスペクテイターになるまでの間、参加者から除く。 */
    private final Set<UUID> eliminated = new HashSet<>();
    private final Map<UUID, Boolean> votes = new LinkedHashMap<>();
    /** 最初の ok の時刻。ok がなければ -1。 */
    private long firstOkAt = -1;

    /**
     * @param host 外側への操作
     * @param minPlayers 開始に必要な人数
     * @param voteSeconds 最初の ok からセーフで確定するまでの秒数
     * @param clock 現在時刻(ミリ秒)
     */
    public GameSession(Host host, int minPlayers, int voteSeconds, LongSupplier clock) {
        this.host = host;
        this.minPlayers = minPlayers;
        this.voteMillis = voteSeconds * 1000L;
        this.clock = clock;
    }

    /** @return 現在の状態 */
    public State state() {
        return state;
    }

    /** @return 手番の人。手番中でなければ null */
    public UUID turnPlayer() {
        return turnPlayer;
    }

    /** @return 直前の破壊者。なければ null */
    public UUID lastBreaker() {
        return lastBreaker;
    }

    /** @return ゲーム中(手番または投票中)なら true */
    public boolean isRunning() {
        return state == State.PLAYING || state == State.JUDGING;
    }

    /** ステージが配置された。READYにする。 @throws GameException ゲーム中のとき */
    public void stageCreated() throws GameException {
        if (isRunning()) {
            throw new GameException(MessageKey.ERROR_CREATE_IN_GAME);
        }
        clear();
        state = State.READY;
    }

    /** ゲームを開始する。 @throws GameException 開始できないとき */
    public void start() throws GameException {
        switch (state) {
            case IDLE -> throw new GameException(MessageKey.ERROR_NO_STAGE);
            case PLAYING, JUDGING -> throw new GameException(MessageKey.ERROR_ALREADY_RUNNING);
            default -> { }
        }
        List<UUID> players = new ArrayList<>(host.startCandidates());
        if (players.size() < minPlayers) {
            throw new GameException(MessageKey.ERROR_NOT_ENOUGH_PLAYERS,
                    "count", String.valueOf(players.size()), "min", String.valueOf(minPlayers));
        }
        clear();
        Collections.shuffle(players);
        order.addAll(players);
        host.gameStarted(List.copyOf(order));
        startTurn();
    }

    /** ゲームを終了する。 @throws GameException ゲームが始まっていないとき */
    public void stop() throws GameException {
        if (state != State.PLAYING && state != State.JUDGING && state != State.ENDED) {
            throw new GameException(MessageKey.ERROR_NOT_STARTED);
        }
        endTurnIfAny();
        clear();
        state = State.READY;
        host.stopped();
    }

    /**
     * 手番の人がブロックを壊した。
     *
     * @param player 壊した人
     * @return 手番の人が壊したものとして受け付けたら true
     */
    public boolean blockBroken(UUID player) {
        if (state != State.PLAYING || !player.equals(turnPlayer)) {
            return false;
        }
        endTurnIfAny();
        lastBreaker = player;
        votes.clear();
        firstOkAt = -1;
        state = State.JUDGING;
        host.judgingStarted(player);
        checkJudging();
        return true;
    }

    /**
     * 投票する。確定するまでは何度でも変更できる。
     *
     * @param player 投票者
     * @param ok 読めたなら true
     * @return 結果
     */
    public VoteResult vote(UUID player, boolean ok) {
        if (state != State.JUDGING) {
            return VoteResult.NOT_JUDGING;
        }
        if (!participants().contains(player)) {
            return VoteResult.NOT_PARTICIPANT;
        }
        if (player.equals(lastBreaker)) {
            return VoteResult.IS_BREAKER;
        }
        boolean changed = votes.put(player, ok) != null;
        host.voteAccepted(player, ok, changed);
        checkJudging();
        return VoteResult.ACCEPTED;
    }

    /** 一定間隔で呼ぶ。最初の ok から指定時間が経っていたら、セーフで確定する。 */
    public void tick() {
        if (state == State.JUDGING && firstOkAt >= 0 && clock.getAsLong() - firstOkAt >= voteMillis) {
            resolveSafe();
        }
    }

    /** 手動でセーフにする。 @throws GameException 投票中でないとき */
    public void forceSafe() throws GameException {
        requireJudging();
        resolveSafe();
    }

    /** 手動で直前の破壊者をアウトにする。 @throws GameException 投票中でないとき */
    public void forceOut() throws GameException {
        requireJudging();
        eliminate(lastBreaker);
    }

    /**
     * 参加者が増減した(退出、死亡、ゲームモードの変更など)。順番と、手番・投票を更新する。
     */
    public void participantsChanged() {
        if (!isRunning()) {
            return;
        }
        sync();
        if (declareWinnerIfAlone()) {
            return;
        }
        if (state == State.PLAYING) {
            if (turnPlayer != null && !order.contains(turnPlayer)) {
                host.turnEnded(turnPlayer);
                turnPlayer = null;
                moveToNextTurn();
            }
        } else {
            checkJudging();
        }
    }

    private void requireJudging() throws GameException {
        if (state != State.JUDGING) {
            throw new GameException(MessageKey.ERROR_NOT_JUDGING);
        }
    }

    private void clear() {
        order.clear();
        eliminated.clear();
        votes.clear();
        cursor = 0;
        cursorShifted = false;
        turnPlayer = null;
        lastBreaker = null;
        firstOkAt = -1;
    }

    private void endTurnIfAny() {
        if (turnPlayer != null) {
            host.turnEnded(turnPlayer);
            turnPlayer = null;
        }
    }

    /** @return アウトにした人を除く、いまの参加者 */
    private List<UUID> participants() {
        List<UUID> list = new ArrayList<>(host.participants());
        list.removeAll(eliminated);
        return list;
    }

    /** 順番を、いまの参加者に合わせる。外れた人を除き、新しい人を末尾に加える。 */
    private void sync() {
        Collection<UUID> raw = host.participants();
        eliminated.removeIf(id -> !raw.contains(id));
        List<UUID> live = participants();
        for (int i = 0; i < order.size(); ) {
            if (live.contains(order.get(i))) {
                i++;
                continue;
            }
            order.remove(i);
            if (i < cursor) {
                cursor--;
            } else if (i == cursor) {
                cursorShifted = true;
            }
        }
        for (UUID id : live) {
            if (!order.contains(id)) {
                order.add(id);
            }
        }
    }

    /** 参加者が1人以下なら、勝者を確定する。 @return 確定したら true */
    private boolean declareWinnerIfAlone() {
        List<UUID> live = participants();
        if (live.size() > 1) {
            return false;
        }
        endTurnIfAny();
        votes.clear();
        firstOkAt = -1;
        state = State.ENDED;
        host.won(live.isEmpty() ? null : live.getFirst());
        return true;
    }

    /** 手番を始める(cursor の人から)。順番が空ならゲームを終える。 */
    private void startTurn() {
        sync();
        if (order.isEmpty()) {
            clear();
            state = State.READY;
            host.stopped();
            return;
        }
        cursorShifted = false;
        cursor %= order.size();
        turnPlayer = order.get(cursor);
        state = State.PLAYING;
        host.turnStarted(turnPlayer);
    }

    /** 次の人へ進めて、手番を始める。 */
    private void moveToNextTurn() {
        sync();
        if (cursorShifted) {
            cursorShifted = false;
        } else {
            cursor++;
        }
        startTurn();
    }

    private void resolveSafe() {
        votes.clear();
        firstOkAt = -1;
        state = State.PLAYING;
        sync();
        if (cursorShifted) {
            cursorShifted = false;
        } else {
            cursor++;
        }
        UUID next = order.isEmpty() ? null : order.get(cursor % order.size());
        host.safe(next);
        startTurn();
    }

    /** 破壊者をアウトにして、試合を終える。 */
    private void eliminate(UUID victim) {
        eliminated.add(victim);
        sync();
        host.out(victim);
        if (declareWinnerIfAlone()) {
            return;
        }
        endTurnIfAny();
        votes.clear();
        firstOkAt = -1;
        state = State.ENDED;
        host.matchEnded();
    }

    /** 投票中の状態を見直し、確定できれば確定する。 */
    private void checkJudging() {
        if (state != State.JUDGING) {
            return;
        }
        sync();
        // 判定者がいなくなったとき(残りが1人以下)は、セーフより勝者の確定を優先する
        if (declareWinnerIfAlone()) {
            return;
        }
        List<UUID> live = participants();
        if (lastBreaker == null || !live.contains(lastBreaker)) {
            // 破壊者がいなくなったときは、判定せずセーフにする
            resolveSafe();
            return;
        }
        List<UUID> judges = new ArrayList<>(live);
        judges.remove(lastBreaker);
        votes.keySet().retainAll(judges);
        boolean anyOk = votes.containsValue(true);
        if (!anyOk) {
            firstOkAt = -1;
        } else if (firstOkAt < 0) {
            firstOkAt = clock.getAsLong();
        }
        if (votes.size() == judges.size()) {
            if (anyOk) {
                resolveSafe();
            } else {
                eliminate(lastBreaker);
            }
            return;
        }
        host.voteProgress(votes.size(), judges.size());
    }
}
