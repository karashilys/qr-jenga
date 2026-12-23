package io.github.karashilys.qrjenga;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;

/**
 * 全件を使い切るまで重複させずに、シャッフル順でテキストを返す。
 * 1周が終わって次の周に入るとき、前回と同じテキストが続かないようにする。
 */
public final class TextBag {

    private final List<String> texts;
    private final Random random;
    private final Deque<String> queue = new ArrayDeque<>();
    private String last;

    /**
     * @param texts 選ぶ対象(空にはできない)
     * @param random 乱数
     */
    public TextBag(List<String> texts, Random random) {
        if (texts.isEmpty()) {
            throw new IllegalArgumentException("texts is empty");
        }
        this.texts = List.copyOf(texts.stream().distinct().toList());
        this.random = random;
    }

    /** @return 次のテキスト */
    public String next() {
        if (queue.isEmpty()) {
            refill();
        }
        last = queue.poll();
        return last;
    }

    private void refill() {
        List<String> shuffled = new ArrayList<>(texts);
        Collections.shuffle(shuffled, random);
        if (shuffled.size() > 1 && shuffled.getFirst().equals(last)) {
            Collections.swap(shuffled, 0, shuffled.size() - 1);
        }
        queue.addAll(shuffled);
    }
}
