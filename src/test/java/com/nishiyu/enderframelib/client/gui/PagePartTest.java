package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.HiddenScreens;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import io.github.bulixengine.host.KeyMods;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Executor;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

/** 画面の一部に置いたページ（EF8-7。{@code EnderPageWidget}）。 */
class PagePartTest {
    private static final String ID = "page_part_test";
    private static final String PAGE = """
            <style>body { margin: 0 } input, button { display: block; width: 60px; height: 20px; margin: 0; padding: 0; border: 0 }</style>
            <input id=f><button id=go onclick=go>go</button><button id=last>last</button>""";

    /** 部品を置く、ほかの MOD の画面。 */
    private static final class Host extends Screen {
        /** 部品が使わず、画面が次の部品へ移るのに使った Tab。 */
        int tabs;

        Host() { super(Component.literal("host")); }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (getFocused() != null && getFocused().keyPressed(keyCode, scanCode, modifiers)) return true;
            if (keyCode == GLFW.GLFW_KEY_TAB) tabs++;
            return false;
        }

        <T extends GuiEventListener> T add(T child) {
            @SuppressWarnings("unchecked") List<GuiEventListener> children = (List<GuiEventListener>) children();
            children.add(child);
            return child;
        }
    }

    private static class Part extends EnderPageWidget {
        int pressed, registered;

        Part(Screen screen, int x, int y, int width, int height) { super(screen, ID, x, y, width, height); }

        @Override protected String buildInitialHtml() { return PAGE; }

        @Override
        protected void registerWebActions() {
            registered++;
            onAction("go", () -> pressed++);
        }

        /** 描く前まで進め、ページを 1 フレーム組む。 */
        Part frame() {
            ((PagePart) part()).beforeDraw();
            SessionTesting.step(session());
            return this;
        }
    }

    private final Host screen = new Host();
    private final HiddenScreens hidden = new HiddenScreens();
    private double now;

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private static SessionContext session() { return ClientWebManager.getSession(ID); }

    private static String focused() {
        return SessionTesting.read(session(), () -> {
            Element active = session().dom().getActiveElement();
            return active == null ? "" : active.getId();
        });
    }

    private void pass(Screen shown, double ms) {
        for (double end = now + ms; now < end; now += 500) hidden.tick(shown, now);
    }

    // ------------------------------------------------------------------ 置く所と大きさ

    @Test
    @DisplayName("Ctrl とホイールで大きさは変わらず、ページにふつうのホイールとして届く（置いた側が大きさを決める。EF14-4）")
    void thePageIsNotZoomed() {
        Part part = new Part(screen, 0, 0, 100, 80).frame();
        List<Event> seen = new ArrayList<>();
        SessionTesting.read(session(), () -> {
            session().dom().addEventListener("wheel", seen::add);
            return null;
        });
        SessionTesting.hold(session(), KeyMods.CONTROL);
        part.mouseScrolled(50, 50, 0, -1);
        SessionTesting.hold(session(), 0);
        part.frame();
        assertEquals(1, seen.size());
        assertFalse(seen.getFirst().isDefaultPrevented(), "拡大・縮小が、ページのホイールを取った"); // 届け終わった後の答え
        assertEquals(100, session().width());
    }

    @Test
    @DisplayName("ページは部品と同じ大きさで、GUI の 1 単位が 1 CSS px")
    void thePageIsAsLargeAsTheWidget() {
        Part part = new Part(screen, 30, 40, 100, 80).frame();
        assertEquals(100, session().width());
        assertEquals(80, session().height());
        assertEquals(1f, part.getGuiScaleFactor());
        Rect2i at = part.toScreenRect(5, 6, 10, 10);
        assertEquals(List.of(35, 46, 10, 10), List.of(at.getX(), at.getY(), at.getWidth(), at.getHeight()));

        part.setX(200);
        part.setWidth(150);
        part.frame();
        assertEquals(150, session().width(), "大きさを変えたら、ページを組み直す（引き伸ばさない）");
        assertEquals(200, part.getWebViewportBounds().getX());
    }

    @Test
    @DisplayName("窓の大きさが変わって部品が作り直されても、ページは続き、動作は新しい部品へ届く")
    void aWidgetMadeAgainShowsTheSamePage() {
        Part first = new Part(screen, 0, 0, 100, 80).frame();
        SessionContext before = session();
        first.setInputValue("f", "typed");
        first.frame();

        Part second = new Part(screen, 10, 10, 120, 90).frame();
        assertSame(before, session());
        assertEquals("typed", second.getInputValue("f"));
        assertEquals(120, session().width());
        assertTrue(second.mouseClicked(15, 35, 0));
        assertTrue(second.mouseReleased(15, 35, 0));
        assertEquals(0, first.pressed);
        assertEquals(1, second.pressed);
    }

    // ------------------------------------------------------------------ 開閉

    @Test
    @DisplayName("画面が閉じたら、少し後にページも閉じる。部品がもう画面に無くても同じ")
    void thePageClosesAfterItsScreen() {
        new Part(screen, 0, 0, 100, 80).frame();
        pass(screen, 60_000);
        assertNotNull(session(), "画面が出ている間は閉じない");
        HiddenScreens.closing(screen);
        pass(null, HiddenScreens.GRACE_MS - 1000);
        assertNotNull(session(), "すぐ出し直すものがあるので少し待つ");
        pass(null, 2000);
        assertNull(session());
    }

    @Test
    @DisplayName("上に別の画面が出ている間は残り、戻ると続きが出る")
    void thePageWaitsUnderAnotherScreen() {
        Part part = new Part(screen, 0, 0, 100, 80).frame();
        SessionContext before = session();
        pass(screen, 1000);
        Host above = new Host();
        HiddenScreens.closing(screen);
        pass(above, 60_000);
        HiddenScreens.closing(above);
        pass(screen, 60_000);
        part.frame();
        assertSame(before, session());
        assertEquals(1, part.registered, "読み直していない");
    }

    @Test
    @DisplayName("部品を作っただけで、画面が開かなければ、ページを残さない")
    void aPageWhoseScreenNeverOpensIsClosed() {
        Part part = new Part(screen, 0, 0, 100, 80);
        assertNotNull(session());
        pass(null, 7000);
        assertNull(session());
        part.frame();
        assertEquals("go", SessionTesting.read(session(), () -> session().element("go").getTextContent()), "後で出したら、読み直す");
        pass(screen, 10_000);
        assertNotNull(session());
    }

    // ------------------------------------------------------------------ マウス

    @Test
    @DisplayName("ページに何も無い所のマウスは、後ろの画面が使う")
    void emptyPlacesLetTheMouseThrough() {
        Part part = new Part(screen, 10, 10, 100, 100).frame();
        assertTrue(part.isMouseOver(15, 15), "欄の上");
        assertFalse(part.isMouseOver(15, 90), "何も無い所");
        assertFalse(part.mouseClicked(15, 90, 0));
        assertFalse(part.isMouseOver(5, 15), "部品の外");
        part.active = false;
        assertFalse(part.mouseClicked(15, 15, 0));
    }

    @Test
    @DisplayName("Minecraft が部品へ知らせない解放も、1 度だけページへ届く")
    void everyPressIsReleasedOnce() {
        IEventBus bus = BusBuilder.builder().build();
        PageParts.register(new ClientEvents(bus));
        Part part = screen.add(new Part(screen, 0, 0, 100, 100).frame());
        assertTrue(part.mouseClicked(5, 25, 0));
        assertTrue(part.isMouseOver(5, 90), "押したままの間は、ページが受け続ける");
        assertTrue(part.mouseReleased(5, 25, 0));
        bus.post(new ScreenEvent.MouseButtonReleased.Post(screen, 5, 25, 0, true));
        assertEquals(1, part.pressed);

        assertTrue(part.mouseClicked(5, 25, 1));
        bus.post(new ScreenEvent.MouseButtonReleased.Post(screen, 500, 500, 1, false)); // 部品の外で離した
        assertFalse(part.isMouseOver(5, 90));
        assertFalse(part.mouseReleased(5, 25, 1));
    }

    // ------------------------------------------------------------------ キー

    @Test
    @DisplayName("Tab はページの中を進み、終わりまで来たら画面の次の部品へ渡す")
    void tabLeavesThePageAtItsEnd() {
        Part part = new Part(screen, 0, 0, 100, 100).frame();
        for (String next : List.of("f", "go", "last")) {
            assertTrue(part.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0));
            assertEquals(next, focused());
        }
        assertFalse(part.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0));
        assertEquals("", focused(), "ページの要素に残さない");

        for (String next : List.of("last", "go", "f")) {
            assertTrue(part.keyPressed(GLFW.GLFW_KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT));
            assertEquals(next, focused());
        }
        assertFalse(part.keyPressed(GLFW.GLFW_KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT));
    }

    @Test
    @DisplayName("ページのスレッドが塞がっている間の Tab も、終わりまで来たら画面の次の部品へ渡す（EF2-19）")
    void tabLeavesABusyPageAtItsEnd() {
        Executor was = ClientLogicThreads.executor();
        Queue<Runnable> logic = new ArrayDeque<>();
        ClientLogicThreads.use(logic::add);
        try {
            Part part = screen.add(new Part(screen, 0, 0, 100, 100)).frame();
            run(logic);
            screen.setFocused(part);
            for (String next : List.of("f", "go", "last", "")) {
                session().post(() -> { });
                assertTrue(screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0), "まだ分からない");
                run(logic);
                assertEquals(next, focused());
                assertEquals(next.isEmpty() ? 1 : 0, screen.tabs);
            }
        } finally {
            ClientLogicThreads.use(was);
        }
    }

    private static void run(Queue<Runnable> tasks) { for (Runnable next; (next = tasks.poll()) != null;) next.run(); }

    @Test
    @DisplayName("押せるものの無いページには、Tab で止まらない")
    void tabSkipsAPageWithNothingToFocus() {
        assertTrue(new Part(screen, 0, 0, 100, 100).frame().part().focusable());
        ClientWebManager.clearSession(ID);
        Part text = new Part(screen, 0, 0, 100, 100) {
            @Override protected String buildInitialHtml() { return "<p>only text</p>"; }
        };
        assertFalse(text.frame().part().focusable());
    }

    @Test
    @DisplayName("欄に打っている間のキーを、画面に使わせない")
    void keysTypedInAFieldDoNotReachTheScreen() {
        Part part = new Part(screen, 0, 0, 100, 100).frame();
        assertFalse(part.keyPressed(GLFW.GLFW_KEY_1, 0, 0));
        part.focusWebInput("f", "");
        part.frame();
        assertTrue(part.keyPressed(GLFW.GLFW_KEY_1, 0, 0), "アイテムを入れ替えるキー");
        assertTrue(part.charTyped('1', 0));
        assertEquals("1", part.getInputValue("f"));
    }

    @Test
    @DisplayName("Esc は、欄の編集を終えるのに使ったときだけ、画面を閉じない")
    void escapeFirstLeavesTheField() {
        IEventBus bus = BusBuilder.builder().build();
        PageParts.register(new ClientEvents(bus));
        Part part = screen.add(new Part(screen, 0, 0, 100, 100).frame());
        part.focusWebInput("f", "");
        part.frame();
        assertFalse(escape(bus), "フォーカスのある部品は、ページではない");
        screen.setFocused(part);
        assertTrue(escape(bus));
        part.frame();
        assertEquals("", focused());
        assertFalse(escape(bus), "2 度目は画面が閉じる");
    }

    private boolean escape(IEventBus bus) { return bus.post(new ScreenEvent.KeyPressed.Pre(screen, GLFW.GLFW_KEY_ESCAPE, 0, 0)).isCanceled(); }

    @Test
    @DisplayName("フォーカスが外れたらページの要素からも外し、押し直しで付け直したときは外さない")
    void theFocusOfThePageFollowsTheWidget() {
        Part part = screen.add(new Part(screen, 0, 0, 100, 100).frame());
        screen.setFocused(part);
        part.focusWebInput("f", "");
        part.frame();
        screen.setFocused(part); // Minecraft は押すたびに外して付け直す
        part.frame();
        assertEquals("f", focused());
        screen.setFocused(null);
        part.frame();
        assertEquals("", focused());
    }

    @Test
    @DisplayName("一覧などの中に置いた部品も見つかる")
    void partsInsideOtherWidgetsAreFound() {
        Part part = new Part(screen, 0, 0, 100, 100).frame();
        AbstractContainerEventHandler box = screen.add(new AbstractContainerEventHandler() {
            @Override public List<? extends GuiEventListener> children() { return List.of(part); }
        });
        box.setFocused(part);
        screen.setFocused(box);
        assertEquals(List.of(part), PageParts.on(screen));
        assertSame(part, PageParts.focused(screen));
        assertSame(part, PageParts.at(screen, 5, 5));
        part.visible = false;
        assertEquals(List.of(), PageParts.on(screen));
        assertNull(PageParts.focused(screen));
    }
}
