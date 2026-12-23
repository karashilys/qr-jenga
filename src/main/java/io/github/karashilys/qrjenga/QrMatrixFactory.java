package io.github.karashilys.qrjenga;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/** テキストをQRコードの行列(true が黒)に変換する。Bukkit APIには依存しない。 */
public final class QrMatrixFactory {

    private QrMatrixFactory() {
    }

    /**
     * テキストをエンコードして、余白なしの正方行列にする。
     *
     * @param text エンコードするテキスト
     * @param ecc 誤り訂正レベル
     * @return {@code [行][列]} の行列。行0が北、列0が西。黒なら true
     * @throws WriterException エンコードできないとき
     */
    public static boolean[][] encode(String text, ErrorCorrectionLevel ecc) throws WriterException {
        Map<EncodeHintType, Object> hints = Map.of(
                EncodeHintType.ERROR_CORRECTION, ecc,
                EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name(),
                EncodeHintType.MARGIN, 0);
        BitMatrix bits = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints);
        int n = bits.getWidth();
        boolean[][] matrix = new boolean[n][n];
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                matrix[r][c] = bits.get(c, r);
            }
        }
        return matrix;
    }
}
