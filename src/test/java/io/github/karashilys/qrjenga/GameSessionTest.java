package io.github.karashilys.qrjenga;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameSessionTest {

    /** 操作を記録するだけの外側。 */
    static final class FakeHost implements GameSession.Host {
        final Set<UUID> online = new LinkedHashSet<>();
        final List<String> log = new ArrayList<>();
        /** 死亡してスペクテイターになった人。次の開始で復帰する。 */
        final Set<UUID> fallen = new LinkedHashSet<>();
        UUID winner;
        boolean won;

        @Override public Collection<UUID> participants() { return new ArrayList<>(online); }
        @Override public Collection<UUID> startCandidates() {
            List<UUID> list = new ArrayList<>(online);
            list.addAll(fallen);
            return list;
        }
        @Override public void gameStarted(List<UUID> players) {
            log.add("started");
            online.addAll(fallen);
            fallen.clear();
        }
        @Override public void turnStarted(UUID player) { log.add("turn"); }
        @Override public void turnEnded(UUID player) { log.add("turnEnded"); }
        @Override public void judgingStarted(UUID breaker) { log.add("judging"); }
        @Override public void voteAccepted(UUID player, boolean ok, boolean changed) { log.add("voted"); }
        @Override public void voteProgress(int voted, int judges) { log.add("progress " + voted + "/" + judges); }
        @Override public void safe(UUID next) { log.add("safe"); }
        @Override public void out(UUID victim) { log.add("out"); online.remove(victim); fallen.add(victim); }
        @Override public void matchEnded() { log.add("matchEnded"); }
        @Override public void won(UUID w) { won = true; winner = w; log.add("won"); }
        @Override public void stopped() { log.add("stopped"); }
    }

    FakeHost host;
    long now;
    GameSession session;
    UUID a = UUID.randomUUID();
    UUID b = UUID.randomUUID();
    UUID c = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        host = new FakeHost();
        now = 0;
        session = new GameSession(host, 2, 30, () -> now);
        host.online.addAll(List.of(a, b, c));
    }

    private void startGame() throws Exception {
        session.stageCreated();
        session.start();
    }

    /** 手番の人に壊させて、その人を返す。 */
    private UUID breakBlock() {
        UUID p = session.turnPlayer();
        assertTrue(session.blockBroken(p));
        return p;
    }

    @Test
    void 参加者が足りなければ開始できない() throws Exception {
        host.online.clear();
        host.online.add(a);
        session.stageCreated();
        assertThrows(GameException.class, session::start);
    }

    @Test
    void ステージ未作成では開始できない() {
        assertThrows(GameException.class, session::start);
    }

    @Test
    void 手番の人だけが壊せる() throws Exception {
        startGame();
        UUID turn = session.turnPlayer();
        UUID other = turn.equals(a) ? b : a;
        assertFalse(session.blockBroken(other));
        assertTrue(session.blockBroken(turn));
        assertEquals(GameSession.State.JUDGING, session.state());
        assertFalse(session.blockBroken(turn));
    }

    @Test
    void 一人でもokならセーフで次の手番へ進む() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        List<UUID> judges = new ArrayList<>(List.of(a, b, c));
        judges.remove(breaker);
        session.vote(judges.get(0), false);
        assertEquals(GameSession.State.JUDGING, session.state());
        session.vote(judges.get(1), true);
        assertEquals(GameSession.State.PLAYING, session.state());
        assertTrue(host.log.contains("safe"));
        assertTrue(!session.turnPlayer().equals(breaker));
    }

    @Test
    void 全員ngなら破壊者がアウトになり試合が終わる() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        for (UUID p : List.of(a, b, c)) {
            if (!p.equals(breaker)) {
                session.vote(p, false);
            }
        }
        assertTrue(host.log.contains("out"));
        assertTrue(host.log.contains("matchEnded"));
        assertFalse(host.won);
        assertEquals(GameSession.State.ENDED, session.state());
        assertEquals(null, session.turnPlayer());
    }

    @Test
    void 試合の終了後にstartすると死亡した人も復帰して次の試合が始まる() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        session.forceOut();
        assertEquals(GameSession.State.ENDED, session.state());
        session.start();
        assertEquals(GameSession.State.PLAYING, session.state());
        assertEquals(2, host.log.stream().filter("started"::equals).count());
        Set<UUID> seen = new LinkedHashSet<>();
        for (int i = 0; i < 3; i++) {
            seen.add(breakBlock());
            session.forceSafe();
        }
        assertEquals(Set.of(a, b, c), seen);
        assertTrue(seen.contains(breaker));
    }

    @Test
    void 二人の試合で勝者が決まっても次の試合を始められる() throws Exception {
        host.online.remove(c);
        startGame();
        breakBlock();
        session.forceOut();
        assertTrue(host.won);
        session.start();
        assertEquals(GameSession.State.PLAYING, session.state());
    }

    @Test
    void 破壊と同時に判定者がいなくなったらセーフにせず勝者を確定する() throws Exception {
        startGame();
        UUID turn = session.turnPlayer();
        // 退出の通知(participantsChanged)より先に、破壊が届く
        host.online.clear();
        host.online.add(turn);
        breakBlock();
        assertEquals(GameSession.State.ENDED, session.state());
        assertEquals(turn, host.winner);
        assertFalse(host.log.contains("safe"));
    }

    @Test
    void 最後の一人になったら勝者が確定する() throws Exception {
        host.online.remove(c);
        startGame();
        UUID breaker = breakBlock();
        UUID other = breaker.equals(a) ? b : a;
        session.vote(other, false);
        assertEquals(GameSession.State.ENDED, session.state());
        assertTrue(host.won);
        assertEquals(other, host.winner);
    }

    @Test
    void 押し直しで上書きでき確定まで変更できる() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        List<UUID> judges = new ArrayList<>(List.of(a, b, c));
        judges.remove(breaker);
        session.vote(judges.get(0), false);
        session.vote(judges.get(0), true);
        session.vote(judges.get(1), false);
        assertEquals(GameSession.State.PLAYING, session.state(), "okが1人いるのでセーフ");
    }

    @Test
    void 破壊者と参加者以外は投票できない() throws Exception {
        assertEquals(GameSession.VoteResult.NOT_JUDGING, session.vote(a, true));
        startGame();
        UUID breaker = breakBlock();
        assertEquals(GameSession.VoteResult.IS_BREAKER, session.vote(breaker, true));
        assertEquals(GameSession.VoteResult.NOT_PARTICIPANT, session.vote(UUID.randomUUID(), true));
    }

    @Test
    void 最初のokから指定時間でセーフになる() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        List<UUID> judges = new ArrayList<>(List.of(a, b, c));
        judges.remove(breaker);
        session.vote(judges.get(0), true);
        now = 29_000;
        session.tick();
        assertEquals(GameSession.State.JUDGING, session.state());
        now = 30_000;
        session.tick();
        assertEquals(GameSession.State.PLAYING, session.state());
    }

    @Test
    void okがなくなったら時間の計測をやめる() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        List<UUID> judges = new ArrayList<>(List.of(a, b, c));
        judges.remove(breaker);
        session.vote(judges.get(0), true);
        now = 20_000;
        session.vote(judges.get(0), false);
        now = 100_000;
        session.tick();
        assertEquals(GameSession.State.JUDGING, session.state());
        session.vote(judges.get(0), true);
        now = 129_000;
        session.tick();
        assertEquals(GameSession.State.JUDGING, session.state());
        now = 130_000;
        session.tick();
        assertEquals(GameSession.State.PLAYING, session.state());
    }

    @Test
    void 投票中に破壊者が抜けたらセーフで次の手番へ進む() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        host.online.remove(breaker);
        session.participantsChanged();
        assertEquals(GameSession.State.PLAYING, session.state());
        assertTrue(host.log.contains("safe"));
    }

    @Test
    void 判定者が全員抜けて破壊者だけが残ったら勝者が確定する() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        host.online.clear();
        host.online.add(breaker);
        host.online.add(UUID.randomUUID());
        host.online.remove(host.online.stream().filter(p -> !p.equals(breaker)).findFirst().orElseThrow());
        session.participantsChanged();
        // 参加者が破壊者1人になったので勝者が確定する
        assertEquals(GameSession.State.ENDED, session.state());
        assertEquals(breaker, host.winner);
    }

    @Test
    void 手番の人が抜けたら次の手番へ進む() throws Exception {
        startGame();
        UUID turn = session.turnPlayer();
        host.online.remove(turn);
        session.participantsChanged();
        assertEquals(GameSession.State.PLAYING, session.state());
        assertFalse(session.turnPlayer().equals(turn));
    }

    @Test
    void アウト以外で参加者が減っても試合は続く() throws Exception {
        startGame();
        UUID breaker = breakBlock();
        UUID other = List.of(a, b, c).stream().filter(p -> !p.equals(breaker)).findFirst().orElseThrow();
        host.online.remove(other);
        session.participantsChanged();
        assertEquals(GameSession.State.JUDGING, session.state());
        assertFalse(host.log.contains("matchEnded"));
    }

    @Test
    void 投票中以外のoutとsafeはエラー() throws Exception {
        startGame();
        assertThrows(GameException.class, session::forceOut);
        assertThrows(GameException.class, session::forceSafe);
    }

    @Test
    void 途中参加者は順番の末尾に加わる() throws Exception {
        host.online.remove(c);
        startGame();
        host.online.add(c);
        UUID first = session.turnPlayer();
        session.participantsChanged();
        // 3人目が加わっても現在の手番は変わらず、2周目で順番が回ってくる
        assertEquals(first, session.turnPlayer());
        Set<UUID> seen = new LinkedHashSet<>();
        for (int i = 0; i < 3; i++) {
            seen.add(session.turnPlayer());
            UUID breaker = breakBlock();
            for (UUID p : List.of(a, b, c)) {
                if (!p.equals(breaker)) {
                    session.vote(p, true);
                }
            }
        }
        assertEquals(3, seen.size());
    }

    @Test
    void stopでツルハシを回収して準備状態に戻る() throws Exception {
        startGame();
        session.stop();
        assertEquals(GameSession.State.READY, session.state());
        assertTrue(host.log.contains("turnEnded"));
        assertThrows(GameException.class, session::stop);
    }
}
