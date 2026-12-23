package io.github.karashilys.qrjenga;

import com.google.zxing.WriterException;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.Chest;
import org.bukkit.block.data.type.Chest.Type;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.block.structure.Mirror;
import org.bukkit.block.structure.StructureRotation;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.structure.Structure;
import org.bukkit.util.BlockVector;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/** ストラクチャーの配置、座標の保存、QRの描画、食料チェスト。 */
public final class StageService {

    private static final String DATA_FILE = "stage-data.yml";

    /** 食料チェストの中身。宗教・信条で食べられないものがないよう、植物性のものにする。 */
    private static final List<Material> FOODS =
            List.of(Material.BREAD, Material.APPLE, Material.DRIED_KELP, Material.BAKED_POTATO);

    /** 食料1種類あたりのスタック数(4種類で小チェストの24マス)。 */
    private static final int STACKS_PER_FOOD = 6;

    private final JavaPlugin plugin;
    private final Settings settings;

    private World world;
    private int cornerX;
    private int cornerY;
    private int cornerZ;
    private TextBag bag;

    /**
     * @param plugin プラグイン
     * @param settings 設定
     */
    public StageService(JavaPlugin plugin, Settings settings) {
        this.plugin = plugin;
        this.settings = settings;
    }

    /** 保存してある、最後に生成したステージの座標を読み込む。 @return ステージがあれば true */
    public boolean load() {
        File file = new File(plugin.getDataFolder(), DATA_FILE);
        if (!file.exists()) {
            return false;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String worldId = yaml.getString("world");
        if (worldId == null) {
            return false;
        }
        World loaded = Bukkit.getWorld(UUID.fromString(worldId));
        if (loaded == null) {
            return false;
        }
        world = loaded;
        cornerX = yaml.getInt("x");
        cornerY = yaml.getInt("y");
        cornerZ = yaml.getInt("z");
        bag = newBag(settings.texts());
        return true;
    }

    /** @return ステージがあれば true */
    public boolean exists() {
        return world != null;
    }

    /** @return ステージのあるワールド。なければ null */
    public World world() {
        return world;
    }

    /**
     * 実行者の位置を角にして、ステージを配置し、QRを描く。
     *
     * @param at 角(最小座標)にする位置
     * @param textOrNull 指定したテキスト。null なら config の候補を使う
     * @throws GameException 配置できないとき
     */
    public void create(Location at, String textOrNull) throws GameException {
        List<String> texts = textOrNull != null ? List.of(textOrNull) : settings.texts();
        if (texts.isEmpty()) {
            throw new GameException(MessageKey.ERROR_TEXTS_EMPTY);
        }
        for (String text : texts) {
            int n = matrixSize(text);
            if (n > settings.maxModules()) {
                throw new GameException(MessageKey.ERROR_TEXT_TOO_LARGE,
                        "text", text, "size", String.valueOf(n), "max", String.valueOf(settings.maxModules()));
            }
        }
        File file = new File(plugin.getDataFolder(), settings.stageFile());
        if (!file.exists()) {
            plugin.saveResource("stage.nbt", false);
        }
        if (!file.exists()) {
            throw new GameException(MessageKey.ERROR_NO_STRUCTURE, "file", file.getName());
        }
        Structure structure;
        try {
            structure = Bukkit.getStructureManager().loadStructure(file);
        } catch (IOException | RuntimeException e) {
            throw new GameException(MessageKey.ERROR_STRUCTURE_UNREADABLE, "reason", String.valueOf(e.getMessage()));
        }
        World target = at.getWorld();
        BlockVector size = structure.getSize();
        int x = at.getBlockX();
        int y = at.getBlockY();
        int z = at.getBlockZ();
        if (y < target.getMinHeight() || y + size.getBlockY() > target.getMaxHeight()) {
            throw new GameException(MessageKey.ERROR_OUT_OF_HEIGHT);
        }
        // 配置先のチャンクを先に読み込む
        for (int cx = x >> 4; cx <= (x + size.getBlockX()) >> 4; cx++) {
            for (int cz = z >> 4; cz <= (z + size.getBlockZ()) >> 4; cz++) {
                target.getChunkAt(cx, cz);
            }
        }
        structure.place(new Location(target, x, y, z), false, StructureRotation.NONE, Mirror.NONE,
                0, 1.0f, new Random());

        world = target;
        cornerX = x;
        cornerY = y;
        cornerZ = z;
        bag = newBag(texts);
        save();
        redraw();
        refillFoodChest();
    }

    /** 待機所に食料チェストを置き(なければ)、中身を入れ直す。 */
    public void refillFoodChest() {
        if (world == null) {
            return;
        }
        int[] o = settings.foodChest();
        QrLayout l = layout();
        Block block = world.getBlockAt(l.cx() + o[0], l.cy() + o[1], l.cz() + o[2]);
        if (block.getType() != Material.CHEST) {
            block.setType(Material.CHEST, false);
            if (block.getBlockData() instanceof org.bukkit.block.data.type.Chest data) {
                data.setFacing(BlockFace.SOUTH);
                data.setType(Type.SINGLE);
                block.setBlockData(data, false);
            }
        }
        if (!(block.getState(false) instanceof Chest chest)) {
            return;
        }
        Inventory inv = chest.getBlockInventory();
        inv.clear();
        int slot = 0;
        for (Material food : FOODS) {
            for (int i = 0; i < STACKS_PER_FOOD && slot < inv.getSize(); i++) {
                inv.setItem(slot++, new ItemStack(food, food.getMaxStackSize()));
            }
        }
    }

    /** 次のテキストで、QRを描き直す。 @throws GameException 描けないとき */
    public void redraw() throws GameException {
        String text = bag.next();
        boolean[][] matrix;
        try {
            matrix = QrMatrixFactory.encode(text, settings.ecc());
        } catch (WriterException e) {
            throw new GameException(MessageKey.ERROR_QR_FAILED, "reason", String.valueOf(e.getMessage()));
        }
        QrLayout layout = layout();
        int area = settings.areaSize();
        int half = QrLayout.halfOf(area);
        for (int dx = 0; dx < area; dx++) {
            for (int dz = 0; dz < area; dz++) {
                world.getBlockAt(layout.cx() - half + dx, layout.cy(), layout.cz() - half + dz)
                        .setType(Material.WHITE_CONCRETE, false);
            }
        }
        int n = matrix.length;
        for (int r = 0; r < n; r++) {
            for (int c = 0; c < n; c++) {
                if (matrix[r][c]) {
                    QrLayout.Pos p = layout.cell(n, r, c);
                    world.getBlockAt(p.x(), p.y(), p.z()).setType(Material.BLACK_CONCRETE, false);
                }
            }
        }
    }

    /** @return 待機所のTP先 */
    public Location deckSpot() {
        Location l = spot(settings.deckSpot());
        // 北が画面の上になる向きで、真下を見る(QRが正しい向きで読める)
        l.setYaw(180f);
        l.setPitch(90f);
        return l;
    }

    /** @return 手番の足場のTP先 */
    public Location turnSpot() {
        return spot(settings.turnSpot());
    }

    /**
     * ブロックがQRの床の領域(余白込み)にあるかを返す。
     *
     * @param block 調べるブロック
     * @return 領域内なら true
     */
    public boolean isInQrArea(Block block) {
        return world != null && block.getWorld().equals(world)
                && layout().contains(settings.areaSize(), block.getX(), block.getY(), block.getZ());
    }

    private QrLayout layout() {
        int[] o = settings.qrOrigin();
        return new QrLayout(cornerX + o[0], cornerY + o[1], cornerZ + o[2]);
    }

    private Location spot(int[] offset) {
        QrLayout l = layout();
        return new Location(world, l.cx() + offset[0] + 0.5, l.cy() + offset[1], l.cz() + offset[2] + 0.5);
    }

    private TextBag newBag(List<String> texts) {
        return new TextBag(texts.isEmpty() ? List.of("QR Jenga") : texts, new Random());
    }

    private int matrixSize(String text) throws GameException {
        try {
            return QrMatrixFactory.encode(text, settings.ecc()).length;
        } catch (WriterException e) {
            throw new GameException(MessageKey.ERROR_TEXT_UNENCODABLE, "text", text, "reason", String.valueOf(e.getMessage()));
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("world", world.getUID().toString());
        yaml.set("x", cornerX);
        yaml.set("y", cornerY);
        yaml.set("z", cornerZ);
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(new File(plugin.getDataFolder(), DATA_FILE));
        } catch (IOException e) {
            plugin.getLogger().warning("ステージの座標を保存できません: " + e.getMessage());
        }
    }
}
