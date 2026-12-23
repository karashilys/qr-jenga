package io.github.karashilys.qrjenga;

import java.util.LinkedHashMap;
import java.util.Map;

/** コマンドの実行者に見せるエラー。文面ではなく、messages.yml のキーと、差し込む値を持つ。 */
public final class GameException extends Exception {

    private final MessageKey key;
    private final Map<String, String> args;

    /**
     * @param key 文面のキー
     * @param args 差し込む値。タグ名と値を交互に並べる(例: "count", "1", "min", "2")
     */
    public GameException(MessageKey key, String... args) {
        super(key.path());
        if (args.length % 2 != 0) {
            throw new IllegalArgumentException("args must be name/value pairs");
        }
        this.key = key;
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) {
            map.put(args[i], args[i + 1]);
        }
        this.args = Map.copyOf(map);
    }

    /** @return 文面のキー */
    public MessageKey key() {
        return key;
    }

    /** @return 差し込む値(タグ名 → 値) */
    public Map<String, String> args() {
        return args;
    }
}
