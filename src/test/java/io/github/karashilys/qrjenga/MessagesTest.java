package io.github.karashilys.qrjenga;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesTest {

    /** messages.yml で使うタグ名。値はタグ名そのものにして、差し込まれたことを確かめる。 */
    private static final List<String> TAGS = List.of(
            "player", "next", "voted", "judges", "count", "min", "text", "size", "max", "file", "reason");

    static YamlConfiguration bundled;
    static Messages messages;

    @BeforeAll
    static void load() throws Exception {
        try (InputStream in = MessagesTest.class.getClassLoader().getResourceAsStream(Messages.FILE)) {
            assertNotNull(in, "jarに messages.yml がない");
            bundled = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        messages = new Messages(bundled);
    }

    private static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    private static TagResolver[] allTags() {
        TagResolver[] list = new TagResolver[TAGS.size() + 2];
        for (int i = 0; i < TAGS.size(); i++) {
            list[i] = Messages.value(TAGS.get(i), TAGS.get(i));
        }
        list[TAGS.size()] = Messages.component("ok", Component.text("ok"));
        list[TAGS.size() + 1] = Messages.component("ng", Component.text("ng"));
        return list;
    }

    @Test
    void すべてのキーがjarの既定にあり未知のタグが残らない() {
        for (MessageKey key : MessageKey.values()) {
            assertTrue(bundled.isString(key.path()), "キーがない: " + key.path());
            String text = plain(messages.get(key, allTags()));
            // 解釈できないタグ(綴りの誤りなど)は < のまま残る
            assertFalse(text.contains("<"), key.path() + " に未知のタグがある: " + text);
        }
    }

    @Test
    void プレイヤー名のタグは解釈せずそのまま表示する() {
        String text = plain(messages.get(MessageKey.TURN_OTHERS, Messages.value("player", "<red>Bob")));
        assertTrue(text.endsWith("<red>Bob の番です"), text);
    }

    @Test
    void prefixが差し込まれる() {
        assertEquals("[QRジェンガ] ゲームを終了しました", plain(messages.get(MessageKey.GAME_STOPPED)));
    }

    @Test
    void ファイルにないキーはjarの既定で補いどちらにもなければキー名を出す() {
        YamlConfiguration edited = new YamlConfiguration();
        edited.set("game.stopped", "<prefix>おしまい");
        edited.setDefaults(bundled);
        Messages m = new Messages(edited);
        assertEquals("[QRジェンガ] おしまい", plain(m.get(MessageKey.GAME_STOPPED)));
        assertEquals("[QRジェンガ] 終了。続けるときは /qj start", plain(m.get(MessageKey.RESULT_MATCH_ENDED)));
        assertEquals("game.stopped", plain(new Messages(new YamlConfiguration()).get(MessageKey.GAME_STOPPED)));
    }

    @Test
    void エラーの値が差し込まれる() {
        GameException e = new GameException(MessageKey.ERROR_NOT_ENOUGH_PLAYERS, "count", "1", "min", "2");
        assertEquals("参加者が足りません(1 / 2人)", messages.plain(e));
    }
}
