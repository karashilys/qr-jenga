package io.github.karashilys.qrjenga;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** messages.yml の文面を読み込み、MiniMessage で Component にする。 */
public final class Messages {

    /** ファイル名(データフォルダ内とjar内で共通)。 */
    public static final String FILE = "messages.yml";

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final YamlConfiguration yaml;

    /**
     * @param yaml 文面。jarの既定の文面を defaults に設定しておく
     */
    public Messages(YamlConfiguration yaml) {
        this.yaml = yaml;
    }

    /**
     * データフォルダの messages.yml を読み込む。なければjarから書き出す。足りないキーはjarの既定の文面で補う。
     *
     * @param plugin プラグイン
     * @return 読み込んだ文面
     */
    public static Messages load(JavaPlugin plugin) {
        File file = new File(plugin.getDataFolder(), FILE);
        if (!file.exists()) {
            plugin.saveResource(FILE, false);
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        InputStream bundled = plugin.getResource(FILE);
        if (bundled != null) {
            yaml.setDefaults(YamlConfiguration.loadConfiguration(
                    new InputStreamReader(bundled, StandardCharsets.UTF_8)));
        }
        return new Messages(yaml);
    }

    /**
     * 文面を組み立てる。
     *
     * @param key 文面のキー
     * @param resolvers 差し込むタグ({@link #value} や {@link #component} で作る)
     * @return 組み立てた Component。キーがなければキー名をそのまま表示する
     */
    public Component get(MessageKey key, TagResolver... resolvers) {
        String raw = yaml.getString(key.path());
        if (raw == null) {
            return Component.text(key.path());
        }
        // getString(path, 既定値) は defaults を見ないので、既定値なしで引く
        String prefix = key == MessageKey.PREFIX ? null : yaml.getString(MessageKey.PREFIX.path());
        TagResolver all = TagResolver.builder()
                .resolver(Placeholder.parsed("prefix", prefix != null ? prefix : ""))
                .resolvers(resolvers)
                .build();
        return MINI.deserialize(raw, all);
    }

    /**
     * エラーの文面を組み立てる。
     *
     * @param e エラー
     * @return 組み立てた Component
     */
    public Component get(GameException e) {
        List<TagResolver> list = new ArrayList<>();
        for (Map.Entry<String, String> arg : e.args().entrySet()) {
            list.add(value(arg.getKey(), arg.getValue()));
        }
        return get(e.key(), list.toArray(TagResolver[]::new));
    }

    /**
     * エラーの文面を、色などを除いた文字列にする(ログ用)。
     *
     * @param e エラー
     * @return 文字列
     */
    public String plain(GameException e) {
        return PlainTextComponentSerializer.plainText().serialize(get(e));
    }

    /**
     * 値を差し込むタグ。値はタグとして解釈しない(プレイヤー名などに < が含まれても、そのまま表示する)。
     *
     * @param name タグ名(例: player)
     * @param value 値
     * @return タグ
     */
    public static TagResolver value(String name, Object value) {
        return Placeholder.unparsed(name, String.valueOf(value));
    }

    /**
     * Component を差し込むタグ。
     *
     * @param name タグ名(例: ok)
     * @param component 差し込む Component
     * @return タグ
     */
    public static TagResolver component(String name, Component component) {
        return Placeholder.component(name, component);
    }
}
