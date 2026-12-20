package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * HUD のテンプレート（{@code data-hud} の器と {@code {{@…}}} のテンプレート変数）がセッションのビューで動くこと（M6f-7C。ゲームの中で
 * 変数が置き換わらなかった〔間引きの時刻が実時間とゲームの時刻で食い違った〕不具合と、照準の先を写すと器が空になった〔浅い
 * cloneNode でテンプレートの子を写さなかった〕不具合の再現）。時刻はゲームの時刻を渡し、実時間を読まない。
 */
class HudTemplateTest {
    private static final String SESSION = "hud-template-test";

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(SESSION);
    }

    private static SessionContext open() throws Exception {
        String html = Files.readString(Path.of("mod/src/main/resources/data/enderframelib/enderframe_ui/hud_test.html"));
        assertTrue(ClientWebManager.initOrBindSession(SESSION, html, null, 1280, 720, false));
        SessionContext s = ClientWebManager.getSession(SESSION);
        SessionTesting.step(s, 1_000);
        return s;
    }

    /** 確定したフレームに描く文字（DOM ではなく描く中身。内部の口で書いた DOM をビューが組み直したかまで見る）。 */
    private static String text(SessionContext s) {
        StringBuilder out = new StringBuilder();
        for (var item : io.github.bulixengine.common.TestItems.of(s.view())) {
            if (item.text() != null && !item.text().isEmpty()) out.append(item.text()).append(' ');
        }
        return out.toString().replaceAll("\\s+", " ");
    }

    private static Map<String, String> env(String fps) {
        return Map.of("@fps", fps, "@hp", "18", "@max_hp", "20", "@held_item_name", "Stone", "@time", "12:00");
    }

    @Test
    void templateVariablesFollowTheGameClockAndTheEnvironment() throws Exception {
        SessionContext s = open();
        assertNotNull(s.hudConfig(), "data-hud の器を結んだ");
        s.requestTick(1_200, env("60"));
        SessionTesting.step(s);
        String shown = text(s);
        assertTrue(shown.contains("60 FPS"), shown);
        assertTrue(shown.contains("Held: Stone"), shown);
        assertFalse(shown.contains("{{@"), "変数は全て置き換わる: " + shown);

        // 2 回目以降も値を写す（M6f-7D で穴②を直した。以前は表示の木そのものを雛形として書き換え、1 回目で原文が消えた）
        s.requestTick(1_400, env("30"));
        SessionTesting.step(s);
        shown = text(s);
        assertTrue(shown.contains("30 FPS"), "2 回目の値: " + shown);
        assertFalse(shown.contains("60 FPS"), shown);
        s.requestTick(1_450, env("15"));
        SessionTesting.step(s);
        assertTrue(text(s).contains("30 FPS"), "写す間隔（100 ms）より短ければ写さない: " + text(s));
        s.requestTick(1_600, env("15"));
        SessionTesting.step(s);
        assertTrue(text(s).contains("15 FPS"), text(s));
    }

    @Test
    void theFirstFrameCarriesTheEnvironmentBeforeTheDocumentArrives() throws Exception {
        String html = Files.readString(Path.of("mod/src/main/resources/data/enderframelib/enderframe_ui/hud_test.html"));
        assertTrue(ClientWebManager.initOrBindSession(SESSION, html, null, 1280, 720, false));
        SessionContext s = ClientWebManager.getSession(SESSION);
        // ゲームの毎フレームの合図（ClientWebManager#processRenderQueue）と同じく、最初のフレームからテンプレート変数の値を渡す。時刻はゲームの時刻で、実時間より遥かに小さい
        for (long t = 5_000; t <= 5_500; t += 50) {
            s.requestTick(t, s.wantsEnv(t) ? env(String.valueOf(t)) : null);
        }
        SessionTesting.step(s);
        String shown = text(s);
        assertFalse(shown.contains("{{@"), "文書が届いた後のフレームで変数が置き換わる: " + shown);
    }

    @Test
    void variablesRegisteredFromAViewContextReachTheGameThread() {
        // セッションの論理のスレッドはビューの文脈の中で動く。そこで登録しても、Minecraft のスレッド（全体の文脈）が写す値に入る
        io.github.bulixengine.core.EngineContext.runWith(new io.github.bulixengine.core.EngineContext(),
                () -> ClientLocalEnvProvider.registerCustomVariable("hud_test_mana", () -> "42"));
        try {
            Map<String, String>[] inView = new Map[1];
            io.github.bulixengine.core.EngineContext.runWith(new io.github.bulixengine.core.EngineContext(),
                    () -> inView[0] = ClientLocalEnvProvider.captureCurrentEnv());
            assertEquals("42", ClientLocalEnvProvider.captureCurrentEnv().get("@hud_test_mana"));
            assertEquals("42", inView[0].get("@hud_test_mana"), "どのスレッド・文脈から写しても全体の文脈の値");
        } finally {
            ClientLocalEnvProvider.clearCustomVariables();
        }
    }

    @Test
    void theHudContainerIsHiddenWithoutATarget() throws Exception {
        SessionContext s = open();
        s.post(() -> HudLogic.frameStart(s, 1280, 720, Map.of(), null));
        SessionTesting.step(s);
        assertEquals("none", SessionTesting.read(s, () -> s.element("look_target_hud").getStyle().getPropertyValue("display")),
                "照準の先が無ければ器を隠す");
        s.post(() -> HudLogic.frameStart(s, 1280, 720, Map.of("name", "Zombie", "type", "entity", "is_entity", "true"), Map.of()));
        SessionTesting.step(s);
        assertTrue(text(s).contains("Target: Zombie"), text(s));
        assertEquals("flex", SessionTesting.read(s, () -> s.element("look_target_hud").getStyle().getPropertyValue("display")));
        int[] zombie = drawn(s);
        s.post(() -> HudLogic.frameStart(s, 1280, 720, Map.of("name", "Creeper", "type", "entity", "is_entity", "true"), Map.of()));
        SessionTesting.step(s);
        assertFalse(java.util.Arrays.equals(zombie, drawn(s)), "照準の先が替わると描いた絵も替わる（器の中身の差し替えをビューが組み直す）");
    }

    /** 確定したフレームを描いた画素（ビューの描画の側。DOM でなく絵で見る）。 */
    private static int[] drawn(SessionContext s) {
        s.view().render(s.frame().committed(), s.nowMs());
        return s.view().pixels().clone();
    }
}
