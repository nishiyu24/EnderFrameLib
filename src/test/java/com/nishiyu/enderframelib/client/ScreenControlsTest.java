package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.state.PageControl;
import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/** よく使う部品（EF15-1）を、画面の口から動かす。部品だけの決まりは {@link PageControlsTest}。 */
class ScreenControlsTest {
    private static final String ID = "screen_controls_test";

    private static final class Probe extends AbstractEnderScreen {
        int closed;

        Probe() {
            super(Component.literal("controls"), ID, 0, 0);
            this.width = 400;
            this.height = 300;
            addControl(PageControl.menu("#row", "#menu"));
            init();
            SessionTesting.step(session());
        }

        @Override protected String buildInitialHtml() {
            return "<style>body { margin: 0 } #row { height: 40px }</style><div id=row tabindex=0>row</div><menu id=menu popover><button>Drop</button></menu>";
        }

        @Override public void onClose() { closed++; }

        boolean key(int key) {
            boolean used = keyPressed(key, 0, 0);
            SessionTesting.step(session());
            return used;
        }
    }

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private static SessionContext session() { return ClientWebManager.getSession(ID); }

    private static boolean open() { return SessionTesting.read(session(), () -> session().dom().querySelector("#menu:popover-open") != null); }

    @Test
    @DisplayName("右クリックで開いたメニューは、1 度目の Esc で閉じ、画面は 2 度目の Esc で閉じる")
    void escapeClosesTheMenuBeforeTheScreen() {
        Probe screen = new Probe();
        screen.mouseClicked(50, 20, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        screen.mouseReleased(50, 20, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        SessionTesting.step(session());
        assertTrue(open());
        assertTrue(screen.key(GLFW.GLFW_KEY_ESCAPE));
        assertFalse(open());
        assertEquals(0, screen.closed);
        screen.key(GLFW.GLFW_KEY_ESCAPE);
        assertEquals(1, screen.closed);
    }

    /** ページの処理を手で進める。 */
    private static void busy(Consumer<ArrayDeque<Runnable>> test) {
        ArrayDeque<Runnable> pending = new ArrayDeque<>();
        Executor was = ClientLogicThreads.executor();
        ClientLogicThreads.use(pending::add);
        try {
            test.accept(pending);
        } finally {
            ClientWebManager.clearSession(ID);
            ClientLogicThreads.use(was);
        }
    }

    private static void finish(ArrayDeque<Runnable> pending) { while (!pending.isEmpty()) pending.poll().run(); }

    @Test
    @DisplayName("ページの処理が動いている間の Esc も、開いているメニューだけを閉じる。何も開いていなければ、処理が済んでから画面を閉じる")
    void escapeWaitsForABusyPage() {
        busy(pending -> {
            Probe screen = new Probe();
            finish(pending);
            screen.mouseClicked(50, 20, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            screen.mouseReleased(50, 20, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            finish(pending);
            assertTrue(open());
            finish(pending);
            session().post(() -> {}); // 終わっていない仕事がある
            screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            finish(pending);
            assertFalse(open());
            assertEquals(0, screen.closed, "メニューだけを閉じる");
            finish(pending);
            session().post(() -> {});
            screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            finish(pending);
            assertEquals(1, screen.closed);
        });
    }

    @Test
    @DisplayName("ページが固まっていても、Esc を 2 度押せば画面を閉じられる")
    void aStuckPageCanBeLeft() {
        busy(pending -> {
            Probe screen = new Probe();
            finish(pending);
            session().post(() -> {}); // 終わらない仕事
            screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            assertEquals(1, screen.closed);
        });
    }
}
