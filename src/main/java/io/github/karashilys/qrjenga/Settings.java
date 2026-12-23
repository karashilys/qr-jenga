package io.github.karashilys.qrjenga;

import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;

/** config.yml のラッパー。 */
public final class Settings {

    /** 床に塗る領域の、QRの外側の余白の合計(両側で4モジュールずつ)。 */
    public static final int AREA_MARGIN = 8;

    /** 開始に必要な人数の下限。1人では判定者がいないため、2人とする。 */
    public static final int MIN_PLAYERS_FLOOR = 2;

    private final FileConfiguration config;

    /** @param config 読み込み済みの config.yml */
    public Settings(FileConfiguration config) {
        this.config = config;
    }

    /** @return ストラクチャーのファイル名(データフォルダ内) */
    public String stageFile() {
        return config.getString("stage.file", "stage.nbt");
    }

    /** @return 床に収まるQRの最大モジュール数 */
    public int maxModules() {
        return config.getInt("stage.max-modules", 25);
    }

    /** @return QRを塗る領域の一辺(余白込み) */
    public int areaSize() {
        return maxModules() + AREA_MARGIN;
    }

    /** @return 配置の角からQR中心(床の高さ)への相対座標 */
    public int[] qrOrigin() {
        return vector("stage.qr-origin", new int[] {24, 1, 24});
    }

    /** @return QR中心から待機所のTP先への相対座標 */
    public int[] deckSpot() {
        return vector("stage.deck-spot", new int[] {0, 25, 0});
    }

    /** @return QR中心から手番の足場への相対座標 */
    public int[] turnSpot() {
        return vector("stage.turn-spot", new int[] {0, 1, 20});
    }

    /** @return QR中心から食料チェストへの相対座標 */
    public int[] foodChest() {
        return vector("stage.food-chest", new int[] {0, 25, -4});
    }

    /** @return QRにするテキストの候補 */
    public List<String> texts() {
        return config.getStringList("qr.texts");
    }

    /** @return 誤り訂正レベル。不正な値ならM */
    public ErrorCorrectionLevel ecc() {
        String value = config.getString("qr.ecc", "M").trim().toUpperCase();
        try {
            return ErrorCorrectionLevel.valueOf(value);
        } catch (IllegalArgumentException e) {
            return ErrorCorrectionLevel.M;
        }
    }

    /** @return ゲーム開始に必要な人数。下限より小さい設定なら下限の値 */
    public int minPlayers() {
        return Math.max(MIN_PLAYERS_FLOOR, configuredMinPlayers());
    }

    /** @return config.yml に書かれたままの、開始に必要な人数 */
    public int configuredMinPlayers() {
        return config.getInt("game.min-players", MIN_PLAYERS_FLOOR);
    }

    /** @return 最初の ok からセーフで確定するまでの秒数 */
    public int voteSeconds() {
        return config.getInt("game.vote-seconds", 30);
    }

    private int[] vector(String path, int[] fallback) {
        List<Integer> list = config.getIntegerList(path);
        if (list.size() != 3) {
            return fallback;
        }
        return new int[] {list.get(0), list.get(1), list.get(2)};
    }
}
