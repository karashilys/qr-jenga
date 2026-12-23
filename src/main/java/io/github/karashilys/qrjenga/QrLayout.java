package io.github.karashilys.qrjenga;

/**
 * QRの中心を基準にした、行列とブロック座標の対応。Bukkit APIには依存しない。
 * QRは北向き固定で、行0が北(z が小さい側)、列0が西(x が小さい側)になる。
 *
 * @param cx QR中心のx
 * @param cy 床の高さ(y)
 * @param cz QR中心のz
 */
public record QrLayout(int cx, int cy, int cz) {

    /** ブロック座標。 */
    public record Pos(int x, int y, int z) {
    }

    /**
     * QRの行・列に対応するブロック位置を返す。
     *
     * @param n QRの一辺のモジュール数
     * @param row 行(0が北)
     * @param col 列(0が西)
     * @return ブロック位置
     */
    public Pos cell(int n, int row, int col) {
        int half = Math.floorDiv(n - 1, 2);
        return new Pos(cx + (col - half), cy, cz + (row - half));
    }

    /**
     * 塗りつぶし領域の最小座標側の距離を返す。
     *
     * @param size 領域の一辺
     * @return 中心から最小座標側への距離
     */
    public static int halfOf(int size) {
        return size / 2;
    }

    /**
     * ブロックが、中心から一辺 {@code size} の領域の床に含まれるかを返す。
     *
     * @param size 領域の一辺
     * @param x ブロックのx
     * @param y ブロックのy
     * @param z ブロックのz
     * @return 含まれれば true
     */
    public boolean contains(int size, int x, int y, int z) {
        int half = halfOf(size);
        return y == cy
                && x >= cx - half && x < cx - half + size
                && z >= cz - half && z < cz - half + size;
    }
}
