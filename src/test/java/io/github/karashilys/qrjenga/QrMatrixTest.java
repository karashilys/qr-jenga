package io.github.karashilys.qrjenga;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QrMatrixTest {

    private static final List<String> DEFAULT_TEXTS = List.of(
            "Pillager Outpost", "Wither Skeleton", "Netherite Pickaxe", "Enchanted Golden Apple",
            "Totem of Undying", "Zombified Piglin", "Heart of the Sea", "Armadillo Scute",
            "Ominous Trial Key", "Suspicious Stew");

    /** 行列を余白込みで画像化し、ZXingで読む。 */
    private static String decode(boolean[][] matrix, int margin) throws Exception {
        int n = matrix.length;
        int size = n + margin * 2;
        int scale = 4;
        int px = size * scale;
        int[] pixels = new int[px * px];
        Arrays.fill(pixels, 0xFFFFFFFF);
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                if (!matrix[r][c]) {
                    continue;
                }
                for (int dy = 0; dy < scale; dy++) {
                    for (int dx = 0; dx < scale; dx++) {
                        pixels[((r + margin) * scale + dy) * px + (c + margin) * scale + dx] = 0xFF000000;
                    }
                }
            }
        }
        var source = new RGBLuminanceSource(px, px, pixels);
        return new MultiFormatReader().decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
    }

    @Test
    void 既定のテキストはすべて25以内に収まり元のテキストに戻る() throws Exception {
        for (String text : DEFAULT_TEXTS) {
            boolean[][] m = QrMatrixFactory.encode(text, ErrorCorrectionLevel.M);
            assertEquals(25, m.length, text);
            assertEquals(text, decode(m, 4));
        }
    }

    @Test
    void 全ての誤り訂正レベルで読める() throws Exception {
        for (ErrorCorrectionLevel ecc : ErrorCorrectionLevel.values()) {
            assertEquals("Wither Skeleton", decode(QrMatrixFactory.encode("Wither Skeleton", ecc), 4));
        }
    }

    @Test
    void 行0は北で列0は西になる() {
        QrLayout layout = new QrLayout(100, 64, 200);
        int n = 25;
        assertEquals(new QrLayout.Pos(88, 64, 188), layout.cell(n, 0, 0));
        assertEquals(new QrLayout.Pos(112, 64, 188), layout.cell(n, 0, 24));
        assertEquals(new QrLayout.Pos(88, 64, 212), layout.cell(n, 24, 0));
        assertEquals(new QrLayout.Pos(100, 64, 200), layout.cell(n, 12, 12));
    }

    @Test
    void 塗りつぶし領域の範囲を判定できる() {
        QrLayout layout = new QrLayout(100, 64, 200);
        assertTrue(layout.contains(33, 84, 64, 184));
        assertTrue(layout.contains(33, 116, 64, 216));
        assertEquals(false, layout.contains(33, 117, 64, 200));
        assertEquals(false, layout.contains(33, 100, 65, 200));
    }

    @Test
    void テキストは全件を使い切るまで重複せず前回と同じものが続かない() {
        TextBag bag = new TextBag(DEFAULT_TEXTS, new Random(1));
        String prev = null;
        for (int round = 0; round < 50; round++) {
            List<String> lap = Stream.generate(bag::next).limit(DEFAULT_TEXTS.size()).toList();
            assertEquals(DEFAULT_TEXTS.size(), lap.stream().distinct().count());
            if (prev != null) {
                assertNotEquals(prev, lap.getFirst());
            }
            prev = lap.getLast();
        }
    }

    @Test
    void テキストが1件ならそれを返し続ける() {
        TextBag bag = new TextBag(List.of("only"), new Random());
        assertEquals("only", bag.next());
        assertEquals("only", bag.next());
    }
}
