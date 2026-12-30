package com.nishiyu.enderframelib.devtools.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/** F12 の案内（EF13-7。以前は本体の {@code WebDevTools}）。 */
class InspectorTest {
    private static final String ID = "devtools_inspector";
    private static final String PAGE = "<style>body{margin:0}div{position:absolute;width:40px;height:20px}</style>"
            + "<div id=plain class='a b' data-bind=n onclick=go></div><div id=slot data-slot=3 style='left:50px'></div>";

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private static AbstractEnderScreen screen() { return new AbstractEnderScreen(Component.literal("probe"), ID, 400, 300) { }; }

    private static SessionContext load() {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        session.post(() -> session.loadLocalHtml(PAGE, 400, 300));
        SessionTesting.step(session);
        return session;
    }

    @Test
    @DisplayName("カーソルの下の要素の、名前・箱・頁とつなぐ属性を出す。何も無い所では出さない")
    void showsWhatIsUnderTheCursor() {
        SessionContext session = load();
        var plain = InspectorOverlay.inspect(session, 5, 5);
        assertEquals(new InspectorOverlay.Inspection(0, 0, 40, 20,
                List.of("§b<div> §e#plain§a.a.b", "§7Rect: §f40x20 §7at (0, 0)", "§ddata-bind: §fn", "§conclick: §fgo")), plain);
        assertEquals(List.of("§b<div> §e#slot§a", "§7Rect: §f40x20 §7at (50, 0)", "§6data-slot: §f#3"), InspectorOverlay.inspect(session, 55, 5).lines());
        assertNull(InspectorOverlay.inspect(session, 300, 250));
    }

    @Test
    @DisplayName("DevTools を入れた画面では、F12 が頁より先に道具へ届く。ほかのキーは頁に届く")
    void theScreenGivesF12ToTheTool() {
        AbstractEnderScreen screen = screen();
        SessionContext session = load();
        List<String> keys = new ArrayList<>();
        session.post(() -> session.dom().addEventListener("keydown", e -> keys.add(((io.github.bulixengine.web.KeyboardEvent) e).getKey())));
        assertTrue(screen.support().keyPressed(GLFW.GLFW_KEY_F12, 0, 0), "開発の起動では、設定を入れなくても効く");
        screen.support().keyPressed(GLFW.GLFW_KEY_F11, 0, 0);
        screen.support().keyPressed(GLFW.GLFW_KEY_F5, 0, 0);
        assertEquals(List.of("F11", "F5"), keys);
    }

    @Test
    @DisplayName("配った JAR の起動では、開発者モードを入れている間だけ効く")
    void worksOnlyWhileItIsAllowed() {
        boolean[] allowed = {false};
        InspectorOverlay overlay = new InspectorOverlay(() -> allowed[0], new ProblemWatch(line -> { }, Runnable::run));
        assertFalse(overlay.keyPressed(GLFW.GLFW_KEY_F12, 0, 0));
        allowed[0] = true;
        assertFalse(overlay.showing(), "効かない間に押した分は、数えない");
        assertFalse(overlay.keyPressed(GLFW.GLFW_KEY_F5, 0, 0));
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_F12, 0, 0));
        assertTrue(overlay.showing());
        allowed[0] = false;
        assertFalse(overlay.showing(), "設定を切ると、出ている案内も消える");
        allowed[0] = true;
        assertTrue(overlay.keyPressed(GLFW.GLFW_KEY_F12, 0, 0));
        assertFalse(overlay.showing());
    }

    @Test
    @DisplayName("動く頁を毎フレーム調べても、描画のスレッドで頁を読むのは初めの 1 度だけ")
    void readsThePageOffTheRenderThread() {
        ArrayDeque<Runnable> pending = new ArrayDeque<>();
        Executor was = ClientLogicThreads.executor();
        SessionContext session = load();
        ClientLogicThreads.use(pending::add);
        try {
            long before = -1;
            for (int i = 0; i < 100; i++) {
                int x = i;
                session.post(() -> session.element("slot").getStyle().setProperty("left", 50 + x + "px"));
                ClientWebManager.beginFrame();
                while (!pending.isEmpty()) pending.poll().run();
                assertEquals(0, InspectorOverlay.inspect(session, 5, 5).x());
                if (i == 0) before = session.stats().answered();
            }
            assertEquals(before, session.stats().answered());
        } finally {
            ClientLogicThreads.use(was);
        }
    }
}
