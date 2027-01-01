package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.api.config.EnderConfig;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.config.WorldRepaints;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLSelectElement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 設定画面の全初期化・検索・空欄（EF1-6）。画面は下書きだけを触り、保存で初めて設定に入る。 */
class EnderConfigScreenTest {

    private static final String MOD = "config_screen_test";

    @EnderConfig(fileName = "config_screen_cfg")
    public static class Cfg {
        @ConfigEntry(category = "Media") public static volatile String domains = "";
        @ConfigEntry(category = "Media") public static volatile boolean enabled = false;
        @ConfigEntry(category = "Look") public static volatile int zoom = 100;
        @ConfigEntry(category = "Look", colorPicker = true) public static volatile String tint = "#3c44aa";
        @ConfigEntry(category = "Look") public static volatile WorldRepaints rate = WorldRepaints.AUTO;
    }

    @TempDir Path dir;
    private Supplier<Path> savedDir;
    private EnderConfigScreen screen;
    private SessionContext session;

    @BeforeEach
    void open() {
        savedDir = EnderConfigManager.configDirProvider;
        EnderConfigManager.configDirProvider = () -> dir;
        EnderConfigManager.register(MOD, Cfg.class);
        Cfg.domains = "example.com";
        Cfg.enabled = true;
        Cfg.zoom = 150;
        screen = new EnderConfigScreen(null, MOD);
        screen.support().load(false);
        session = ClientWebManager.getSession(screen.getWebSessionId());
        SessionTesting.step(session, 1000);
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(screen.getWebSessionId());
        EnderConfigManager.configDirProvider = savedDir;
        Cfg.domains = "";
        Cfg.enabled = false;
        Cfg.zoom = 100;
        Cfg.tint = "#3c44aa";
        Cfg.rate = WorldRepaints.AUTO;
    }

    private Element el(String id) {
        return SessionTesting.read(session, () -> session.element(id));
    }

    private String value(String id) {
        return ((HTMLInputElement) el(id)).getValue();
    }

    private void click(String selector) {
        Element target = SessionTesting.read(session, () -> session.dom().querySelector(selector));
        session.post(() -> ((io.github.bulixengine.web.HTMLElement) target).click());
        SessionTesting.step(session);
    }

    /** 動作 {@code action} のボタンを押す。 */
    private void press(String action) {
        try {
            click("[onclick='" + action + "']");
        } catch (NullPointerException ignored) {
            // 親の画面を出すところは Minecraft のエンティティが要る（試験には無い）
        }
    }

    /** 欄 {@code id} の値を打ち替える（画面のキーの経路を通す）。 */
    private void type(String id, String text) {
        screen.focusWebInput(id, "");
        SessionTesting.step(session);
        for (char c : text.toCharArray()) screen.charTyped(c, 0);
        SessionTesting.step(session);
    }

    @Test
    @DisplayName("全部を既定に戻すと、欄が既定値になる（設定は保存まで変わらない）")
    void resetAllShowsTheDefaults() {
        assertEquals("example.com", value("field_domains"));
        click(".cfg-footer button");
        assertEquals("", value("field_domains"));
        assertEquals("100", value("field_zoom"));
        assertFalse(((HTMLInputElement) el("field_enabled")).isChecked());
        assertEquals(150, Cfg.zoom, "保存するまで設定には触らない");
    }

    /** 選ぶ設定（EF5-2）は、名前の並びから 1 つを選び、保存で入る。 */
    @Test
    @DisplayName("選択肢の欄をキーで変えて保存でき、既定に戻すこともできる")
    void aChoiceCanBeChangedAndReset() throws Exception {
        assertEquals("Auto", choice());
        screen.focusWebInput("field_rate", "");
        SessionTesting.step(session);
        choose(2);
        assertEquals("15", choice());
        click("[onclick='reset_field:rate']");
        assertEquals("Auto", choice());
        choose(1);
        press("save_config");
        assertEquals(WorldRepaints.FPS_5, Cfg.rate);
        assertTrue(Files.readString(dir.resolve("config_screen_cfg.json")).contains("\"rate\": \"5\""));
    }

    /** フォーカスのある選択肢の一覧を開き、{@code down} 個下を選ぶ。 */
    private void choose(int down) {
        List<Integer> keys = new ArrayList<>(Collections.nCopies(down, org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN));
        keys.addFirst(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE);
        keys.add(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
        for (int key : keys) {
            screen.keyPressed(key, 0, 0);
            screen.keyReleased(key, 0, 0);
            SessionTesting.step(session);
        }
    }

    private String choice() {
        return ((HTMLSelectElement) el("field_rate")).getValue();
    }

    /** 以前は Esc だけがセッションを消し、保存と取り消しは親の画面へ差し替えるだけだった（EF2-1）。 */
    @Test
    @DisplayName("保存でも取り消しでも、画面のセッションを残さない")
    void savingAndCancellingCloseTheSession() {
        for (String action : new String[] {"save_config", "cancel_config"}) {
            screen.support().load(false);
            session = ClientWebManager.getSession(screen.getWebSessionId());
            press(action);
            assertNull(ClientWebManager.getSession(screen.getWebSessionId()), action);
        }
    }

    @Test
    @DisplayName("検索してもページを読み直さず、保存前の変更が残る")
    void searchKeepsUnsavedEdits() {
        type("field_domains", "a.example");
        Element edited = el("field_domains");
        type("cfg_search", "zoom");
        assertSame(edited, el("field_domains"), "ページを読み直している");
        assertEquals("a.example", value("field_domains"));
        assertEquals("zoom", value("cfg_search"));
        assertEquals(0, el("field_domains").getBoundingClientRect().getHeight(), "合わない行は隠す");
        assertTrue(el("field_zoom").getBoundingClientRect().getHeight() > 0);
    }

    /** 以前は、色の欄を押しても何も起きなかった（EF15-1）。 */
    @Test
    @DisplayName("色の欄を押すと色を選ぶ窓が開き、選んだ色を保存できる")
    void aColorCanBeChosen() throws Exception {
        click("#field_tint");
        click(".mc-color-dyes button");
        String chosen = value("field_tint");
        assertNotEquals("#3c44aa", chosen);
        press("save_config");
        assertEquals(chosen, Cfg.tint);
        assertTrue(Files.readString(dir.resolve("config_screen_cfg.json")).contains(chosen));
    }

    @Test
    @DisplayName("文字の欄を空にして保存できる")
    void aTextEntryCanBeCleared() throws Exception {
        screen.focusWebInput("field_domains", "x");
        SessionTesting.step(session);
        screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE, 0, 0);
        SessionTesting.step(session);
        assertEquals("", value("field_domains"));
        press("save_config");
        assertEquals("", Cfg.domains);
        assertTrue(Files.readString(dir.resolve("config_screen_cfg.json")).contains("\"domains\": \"\""));
        assertEquals(150, Cfg.zoom, "触っていない項目は変わらない");
    }
}
