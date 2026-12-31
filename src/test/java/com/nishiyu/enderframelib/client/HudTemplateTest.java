package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.boot.EnderFrameClientAPIImpl;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.command.NoCommands;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * HUD のテンプレート（{@code data-hud} の器と {@code {{@…}}} のテンプレート変数）がセッションのビューで動くこと（M6f-7C。ゲームの中で
 * 変数が置き換わらなかった〔間引きの時刻が実時間とゲームの時刻で食い違った〕不具合と、照準の先をコピーすると器が空になった〔浅い
 * cloneNode でテンプレートの子をコピーしなかった〕不具合の再現）。時刻はゲームの時刻を渡し、実時間を読まない。
 */
class HudTemplateTest {
    private static final String SESSION = "hud-template-test";

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(SESSION);
        ClientPubSubManager.clearAll(); // 購読のコピーを、同じプロセスの次の試験へ残さない
    }

    private static SessionContext open() throws Exception {
        String html = Files.readString(Path.of("src/gametest/resources/data/enderframelib/enderframe_ui/hud_test.html"));
        ClientWebManager.initOrBindSession(SESSION, html, null, 1280, 720, false);
        SessionContext s = ClientWebManager.getSession(SESSION);
        SessionTesting.step(s, 1_000);
        return s;
    }

    /** 確定したフレームに描く文字（公開 DOM の本文と描画の実行）。 */
    private static String text(SessionContext s) {
        String raw = SessionTesting.read(s, () -> s.dom().getBody().getTextContent());
        return raw == null ? "" : raw.replaceAll("\\s+", " ");
    }

    private static Map<String, String> env(String fps) {
        return Map.of("@fps", fps, "@hp", "18", "@max_hp", "20", "@held_item_name", "Stone", "@time", "12:00");
    }

    @Test
    void templateVariablesFollowTheGameClockAndTheEnvironment() throws Exception {
        SessionContext s = open();
        assertNotNull(s.hud().config(), "data-hud の器を結んだ");
        s.requestTick(1_200, env("60"));
        SessionTesting.step(s);
        String shown = text(s);
        assertTrue(shown.contains("60 FPS"), shown);
        assertTrue(shown.contains("Held: Stone"), shown);
        assertFalse(shown.contains("{{@"), "変数は全て置き換わる: " + shown);
        int[] fps60 = drawn(s);

        // 2 回目以降も値をコピーする（M6f-7D で穴②を直した。以前は表示の木そのものを雛形として書き換え、1 回目で原文が消えた）
        s.requestTick(1_400, env("30"));
        SessionTesting.step(s);
        shown = text(s);
        assertTrue(shown.contains("30 FPS"), "2 回目の値: " + shown);
        assertFalse(shown.contains("60 FPS"), shown);
        assertFalse(java.util.Arrays.equals(fps60, drawn(s)), "2 回目の値で描いた絵も替わる");
        s.requestTick(1_450, env("15"));
        SessionTesting.step(s);
        assertTrue(text(s).contains("30 FPS"), "コピーする間隔（100 ms）より短ければコピーしない: " + text(s));
        s.requestTick(1_600, env("15"));
        SessionTesting.step(s);
        assertTrue(text(s).contains("15 FPS"), text(s));
    }

    @Test
    void theFirstFrameCarriesTheEnvironmentBeforeTheDocumentArrives() throws Exception {
        String html = Files.readString(Path.of("src/gametest/resources/data/enderframelib/enderframe_ui/hud_test.html"));
        ClientWebManager.initOrBindSession(SESSION, html, null, 1280, 720, false);
        SessionContext s = ClientWebManager.getSession(SESSION);
        // ゲームの毎フレームの合図（ClientWebManager#beginFrame）と同じく、最初のフレームからテンプレート変数の値を渡す。時刻はゲームの時刻で、実時間より遥かに小さい
        for (long t = 5_000; t <= 5_500; t += 50) {
            s.requestTick(t, s.wantsEnv(t) ? env(String.valueOf(t)) : null);
        }
        SessionTesting.step(s);
        String shown = text(s);
        assertFalse(shown.contains("{{@"), "文書が届いた後のフレームで変数が置き換わる: " + shown);
    }

    @Test
    void anotherModCanAddAndRemoveAVariable() {
        // EF8-4: 以前は内部の型を呼ぶしかなく、1 つだけを外す口が無かった
        EnderFrameClientAPI api = new EnderFrameClientAPIImpl(NoCommands.none());
        api.registerVariable("ef84_mana", () -> "42");
        api.registerVariable("@ef84_rank", () -> "gold");
        try {
            Map<String, String> env = ClientLocalEnvProvider.captureCurrentEnv();
            assertEquals("42", env.get("@ef84_mana"));
            assertEquals("gold", env.get("@ef84_rank"));
            api.unregisterVariable("@ef84_mana");
            env = ClientLocalEnvProvider.captureCurrentEnv();
            assertFalse(env.containsKey("@ef84_mana"));
            assertEquals("gold", env.get("@ef84_rank"), "ほかの変数は残る");
        } finally {
            api.unregisterVariable("ef84_mana");
            api.unregisterVariable("ef84_rank");
        }
    }

    @Test
    void variablesRegisteredFromAViewContextReachTheGameThread() throws Exception {
        // セッションの論理のスレッドはビューの文脈の中で動く。そこで登録しても、Minecraft のスレッド（全体の文脈）がコピーする値に入る
        try (var view = io.github.bulixengine.host.BulixEngine.empty().manualTime().build()) {
            view.post(w -> ClientLocalEnvProvider.registerCustomVariable("hud_test_mana", () -> "42")).get();
            view.frame(0, false);
            try {
                @SuppressWarnings("unchecked")
                Map<String, String>[] inView = new Map[1];
                view.post(w -> inView[0] = ClientLocalEnvProvider.captureCurrentEnv()).get();
                view.frame(16, false);
                assertEquals("42", ClientLocalEnvProvider.captureCurrentEnv().get("@hud_test_mana"));
                assertEquals("42", inView[0].get("@hud_test_mana"), "どのスレッド・文脈からコピーしても全体の文脈の値");
            } finally {
                ClientLocalEnvProvider.clearCustomVariables();
            }
        }
    }

    @Test
    void theHudContainerIsHiddenWithoutATarget() throws Exception {
        SessionContext s = open();
        s.post(() -> HudLogic.frameStart(s, Map.of(), null));
        SessionTesting.step(s);
        assertEquals("none", SessionTesting.read(s, () -> s.element("look_target_hud").getStyle().getPropertyValue("display")),
                "照準の先が無ければ器を隠す");
        s.post(() -> HudLogic.frameStart(s, Map.of("name", "Zombie", "type", "entity", "is_entity", "true"), Map.of()));
        SessionTesting.step(s);
        assertTrue(text(s).contains("Target: Zombie"), text(s));
        assertEquals("flex", SessionTesting.read(s, () -> s.element("look_target_hud").getStyle().getPropertyValue("display")));
        int[] zombie = drawn(s);
        s.post(() -> HudLogic.frameStart(s, Map.of("name", "Creeper", "type", "entity", "is_entity", "true"), Map.of()));
        SessionTesting.step(s);
        assertFalse(java.util.Arrays.equals(zombie, drawn(s)), "照準の先が替わると描いた絵も替わる（器の中身の差し替えをビューが組み直す）");
    }

    /** 確定したフレームを描いた画素（ビューの描画の側。DOM でなく絵で見る）。 */
    private static int[] drawn(SessionContext s) {
        s.view().render(s.frame().committed(), s.nowMs());
        return s.view().pixels().clone();
    }
}
