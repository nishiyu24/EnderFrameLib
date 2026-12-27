package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.api.config.EnderConfig;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import java.nio.file.Files;
import java.nio.file.Path;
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
        screen.reloadWebUI(false);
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

    /** 欄 {@code id} の値を打ち替える（画面のキーの経路を通す）。 */
    private void type(String id, String text) {
        screen.getUiDelegate().focusWebInput(screen, id, "");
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

    /** 以前は Esc だけがセッションを消し、保存と取り消しは親の画面へ差し替えるだけだった（EF2-1）。 */
    @Test
    @DisplayName("保存でも取り消しでも、画面のセッションを残さない")
    void savingAndCancellingCloseTheSession() {
        for (String action : new String[] {"save_config", "cancel_config"}) {
            screen.reloadWebUI(false);
            try {
                screen.dispatchRoutedAction(action);
            } catch (NullPointerException ignored) {
                // 親の画面を出すところは Minecraft の実体が要る（試験には無い）
            }
            assertNull(ClientWebManager.getSession(screen.getWebSessionId()), action);
        }
    }

    @Test
    @DisplayName("検索しても頁を読み直さず、保存前の変更が残る")
    void searchKeepsUnsavedEdits() {
        type("field_domains", "a.example");
        Element edited = el("field_domains");
        type("cfg_search", "zoom");
        assertSame(edited, el("field_domains"), "頁を読み直している");
        assertEquals("a.example", value("field_domains"));
        assertEquals("zoom", value("cfg_search"));
        assertEquals(0, el("field_domains").getBoundingClientRect().getHeight(), "合わない行は隠す");
        assertTrue(el("field_zoom").getBoundingClientRect().getHeight() > 0);
    }

    @Test
    @DisplayName("文字の欄を空にして保存できる")
    void aTextEntryCanBeCleared() throws Exception {
        screen.getUiDelegate().focusWebInput(screen, "field_domains", "x");
        SessionTesting.step(session);
        screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE, 0, 0);
        SessionTesting.step(session);
        assertEquals("", value("field_domains"));
        try {
            screen.getUiDelegate().dispatchRoutedAction("save_config");
        } catch (NullPointerException ignored) {
            // Minecraft の無い試験: 保存の後に画面を閉じるところ
        }
        assertEquals("", Cfg.domains);
        assertTrue(Files.readString(dir.resolve("config_screen_cfg.json")).contains("\"domains\": \"\""));
        assertEquals(150, Cfg.zoom, "触っていない項目は変わらない");
    }
}
