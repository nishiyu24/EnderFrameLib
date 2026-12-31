package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LanguageFiles;
import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.api.config.EnderConfig;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.dom.SpokenElement;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 設定の画面の文は、ゲームの言語で出る（EF5-6）。 */
class SettingsTextsTest {

    /** 言語ファイルを持たない MOD の設定。 */
    @EnderConfig(title = "Plain <Mod>")
    public static class Plain {
        @ConfigEntry(category = "Look", label = "Font size", description = "Bigger is easier to read.") public static volatile int size = 12;
        @ConfigEntry(category = "Look") public static volatile boolean darkMode = false;
    }

    @TempDir Path dir;
    private Supplier<Path> savedDir;
    private Runnable language;
    private EnderConfigScreen screen;
    private SessionContext session;

    @BeforeEach
    void keepTheUsersFiles() {
        savedDir = EnderConfigManager.configDirProvider;
        EnderConfigManager.configDirProvider = () -> dir;
        language = LanguageFiles.use("ja_jp");
    }

    @AfterEach
    void close() {
        if (screen != null) ClientWebManager.clearSession(screen.getWebSessionId());
        EnderConfigManager.configDirProvider = savedDir;
        language.run();
    }

    private void open(String mod) {
        screen = new EnderConfigScreen(null, mod);
        screen.support().load(false);
        session = ClientWebManager.getSession(screen.getWebSessionId());
        SessionTesting.step(session, 1000);
    }

    private <T> T read(Supplier<T> read) { return SessionTesting.read(session, read); }

    private List<String> texts(String selector) {
        return read(() -> {
            List<String> out = new ArrayList<>();
            var found = session.dom().querySelectorAll(selector);
            for (int i = 0; i < found.getLength(); i++) out.add(((Element) found.item(i)).getTextContent().strip());
            return out;
        });
    }

    /** 検索の欄に入れたときに残る項目。 */
    private List<String> found(String text) {
        session.post(() -> ((HTMLInputElement) session.element("cfg_search")).setValue(""));
        screen.focusWebInput("cfg_search", "");
        SessionTesting.step(session);
        for (char c : text.toCharArray()) screen.charTyped(c, 0);
        SessionTesting.step(session);
        return texts(".cfg-row:not([hidden]) .cfg-label");
    }

    @Test
    @DisplayName("この MOD の設定は、題・区分・名前・説明・選ぶ値・ボタンまで日本語で出て、日本語でも設定ファイルの名前でも探せる")
    void builtInSettingsSpeakTheLanguageOfTheGame() {
        EnderConfigManager.register("enderframelib", EnderFrameBuiltInConfig.class, new EnderFrameBuiltInConfig());
        open("enderframelib");
        assertEquals("EnderFrameLib の設定", screen.getTitle().getString());
        assertEquals(List.of("描画", "操作", "ワールドの画面", "HUD", "画像・動画", "開発者向け"), texts(".cfg-summary"));
        assertEquals(List.of("自動", "1x", "2x"), texts("#field_worldSharpness option"));
        assertEquals(List.of("全て既定に戻す", "キャンセル", "保存して適用"), texts(".cfg-footer button"));
        assertEquals(List.of(), texts(".cfg-row").stream().filter(t -> !t.matches("(?s).*[\\u3040-\\u30ff\\u4e00-\\u9fff].*")).toList());
        assertEquals(List.of("動画の音量 (%)"), found("音量"));
        assertEquals(List.of("動画の音量 (%)"), found("mediavolume"));

        SpokenElement volume = read(() -> SpokenElement.of(session.element("field_mediaVolume")));
        assertEquals("動画の音量 (%)", volume.name());
        assertTrue(volume.description().startsWith("ページの動画の音の大きさです。"), volume.description());
        SpokenElement reset = read(() -> SpokenElement.of(session.dom().querySelector("[onclick='reset_field:worldSharpness']")));
        assertEquals("細かさ 既定に戻す: 自動", reset.name());
    }

    @Test
    @DisplayName("言語ファイルの無い MOD の設定は、注釈の文で出る")
    void annotationsAreTheFallback() {
        EnderConfigManager.register("plain_mod_test", Plain.class);
        open("plain_mod_test");
        assertEquals("Plain <Mod>", screen.getTitle().getString());
        assertEquals(List.of("Plain <Mod>"), texts(".cfg-title"));
        assertEquals(List.of("Look"), texts(".cfg-summary"));
        assertEquals(List.of("Font size", "Dark Mode"), texts(".cfg-label"));
        assertEquals(List.of("Bigger is easier to read."), texts(".cfg-desc"));
        assertEquals("キャンセル", texts(".cfg-footer button").get(1), "ボタンは、この MOD の言語ファイルから");
    }
}
