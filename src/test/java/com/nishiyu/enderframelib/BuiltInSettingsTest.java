package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.api.config.ConfigTexts;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.TrackerBoards;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.config.WorldRepaints;
import com.nishiyu.enderframelib.config.WorldSharpness;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** プレイヤーの設定（EF5-2）。 */
class BuiltInSettingsTest {
    private static final String MOD = "built_in_settings_test";

    @Test
    @DisplayName("設定画面に出す項目は、どれも MOD のどこかが読む")
    void everySettingIsRead() throws IOException {
        StringBuilder code = new StringBuilder();
        for (Path f : ModRatchetSupport.javaFiles(Path.of("src/main/java"))) {
            code.append(ModRatchetSupport.stripCommentsAndStrings(Files.readString(f, StandardCharsets.UTF_8), false)).append('\n');
        }
        List<String> unread = new ArrayList<>();
        for (Field field : EnderFrameBuiltInConfig.class.getDeclaredFields()) {
            if (!field.isAnnotationPresent(ConfigEntry.class)) continue;
            // 宣言と代入の左辺（name = …）のほかに出てくること
            if (!Pattern.compile("\\b" + field.getName() + "\\b(?!\\s*=[^=])").matcher(code).find()) unread.add(field.getName());
        }
        assertEquals(List.of(), unread, "設定画面にあるのに、どこも読まない");
    }

    @Test
    @DisplayName("描き直しの間隔: 自動は画面が決めたとおり。ほかは上限で、画面が決めた間隔を縮めない")
    void theRepaintSettingIsALimit() {
        assertEquals(33, WorldRepaints.AUTO.intervalMs(0));
        assertEquals(16, WorldRepaints.AUTO.intervalMs(16));
        assertEquals(500, WorldRepaints.AUTO.intervalMs(500));
        assertEquals(List.of(200, 66, 33, 16, 0), List.of(WorldRepaints.FPS_5, WorldRepaints.FPS_15, WorldRepaints.FPS_30, WorldRepaints.FPS_60, WorldRepaints.UNLIMITED)
                .stream().map(r -> r.intervalMs(0)).toList());
        assertEquals(33, WorldRepaints.FPS_30.intervalMs(16), "速く動かしたい画面にも、上限が効く");
        assertEquals(500, WorldRepaints.UNLIMITED.intervalMs(500), "ゆっくりでよい画面を、速くはしない");
    }

    @Test
    @DisplayName("距離: 一番大きい値では、画面とホログラムが決めた距離のまま。小さくすると、それより遠くを描かない")
    void theDistanceOnlyShortens() {
        EnderFrameBuiltInConfig config = new EnderFrameBuiltInConfig();
        assertEquals(24, config.drawDistance(24));
        assertEquals(128, config.drawDistance(128), "もっと遠くまで見せるホログラムを縮めない");
        config.worldDistance = 32;
        assertEquals(24, config.drawDistance(24));
        assertEquals(32, config.drawDistance(64));
        assertEquals(32, config.drawDistance(128));
    }

    @Test
    @DisplayName("何も変えなければ、今までと同じに映る")
    void theDefaultsChangeNothing() throws Exception {
        EnderFrameBuiltInConfig config = new EnderFrameBuiltInConfig();
        assertEquals(WorldRepaints.AUTO, config.worldRepaints);
        assertEquals(WorldSharpness.AUTO, config.worldSharpness);
        assertTrue(config.showHud);
        assertTrue(config.hudInFront);
        assertTrue(config.pageZoom);
        assertEquals(100, config.mediaVolume);
        assertEquals(TrackerBoards.LIMIT, config.trackerLimit);
        ConfigEntry boards = EnderFrameBuiltInConfig.class.getDeclaredField("trackerLimit").getAnnotation(ConfigEntry.class);
        assertEquals(TrackerBoards.LIMIT, boards.max(), "出せる数より多くは選べない");
    }

    @Test
    @DisplayName("前の版の設定ファイルを読める: 効かない 2 つは消え、ほかの値は残る。選ぶ設定は、画面に出る名前で書く")
    void anOlderFileKeepsItsValues(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("enderframelib.json");
        Files.writeString(file, """
                {"Rendering": {"accentColor": "#89B4FA", "uiZoomPercent": 150}, "Developer Tools": {"defaultTheme": "enderframelib:brass.css"},
                 "World Screens": {"worldRepaints": "5", "worldSharpness": "1x", "worldDistance": 7}, "HUD": {"showHud": false}}""");
        Supplier<Path> saved = EnderConfigManager.configDirProvider;
        EnderConfigManager.configDirProvider = () -> dir;
        try {
            EnderFrameBuiltInConfig config = new EnderFrameBuiltInConfig();
            var registered = EnderConfigManager.register(MOD, EnderFrameBuiltInConfig.class, config);
            assertEquals(150, config.uiZoomPercent);
            assertEquals(WorldRepaints.FPS_5, config.worldRepaints);
            assertEquals(WorldSharpness.ONE, config.worldSharpness);
            assertEquals(16, config.worldDistance, "範囲の外は、端の値にする");
            assertFalse(config.showHud);
            String text = Files.readString(file);
            assertFalse(text.contains("accentColor") || text.contains("defaultTheme"), text);
            assertTrue(text.contains("\"worldRepaints\": \"5\"") && text.contains("\"worldSharpness\": \"1x\""), text);
            assertFalse(Files.exists(dir.resolve("enderframelib.json.broken")), "消えた項目は、読めない項目ではない");
            assertFalse(EnderFrameBuiltInConfig.CURRENT == config || !EnderFrameBuiltInConfig.CURRENT.showHud, "登録したエンティティだけが変わる");

            var ja = LanguageFiles.read("ja_jp");
            String page = EnderConfigManager.generateStandardHtml5Config(registered, new ConfigTexts("enderframelib", ja::getOrDefault), "", "");
            assertTrue(page.contains("<option value=\"5\" selected=\"true\">5</option>") && page.contains("<option value=\"Unlimited\">無制限</option>"),
                    "出す文だけを訳し、設定ファイルに書く値は変えない: " + page);
        } finally {
            EnderConfigManager.configDirProvider = saved;
        }
    }
}
