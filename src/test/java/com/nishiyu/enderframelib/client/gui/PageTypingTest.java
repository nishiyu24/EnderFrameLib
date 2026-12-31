package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.lwjgl.glfw.GLFW;

/** ページの欄に打つキーは、ほかの MOD より先にページへ入る（EF6-5・EF7-5。差し込む所は {@code KeyboardHandlerMixin}）。 */
@ExtendWith(MinecraftTestBootstrap.class)
public class PageTypingTest {
    @AfterEach
    void close() { ViewerProbe.close(); }

    private static boolean press(Screen screen, int key) { return PageTyping.take(new KeyPress(screen, key, 0, 0)); }

    private static ViewerProbe typing() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        ((HTMLInputElement) ViewerProbe.session().element("ime-field")).focus();
        SessionTesting.step(ViewerProbe.session());
        assertTrue(screen.support().editing());
        return screen;
    }

    @Test
    @DisplayName("欄に打っている間だけ、キーはページへ 1 度だけ入り、ほかの受け手には見せない")
    void keysTypedInAFieldGoToThePageFirst() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        assertFalse(press(screen, GLFW.GLFW_KEY_R), "欄の外の R は、ほかの MOD へ");
        assertEquals(0, screen.keys);
        ((HTMLInputElement) ViewerProbe.session().element("ime-field")).focus();
        SessionTesting.step(ViewerProbe.session());
        assertTrue(press(screen, GLFW.GLFW_KEY_R), "欄に打つ R は渡さない");
        assertEquals(1, screen.keys, "ページには 1 度だけ届く");
    }

    @Test
    @DisplayName("ページの外を押すと欄から離れ、その後のキーはほかの MOD へ行く。ページの中を押しても離れない")
    void aPressOutsideThePageLeavesTheField() throws ReflectiveOperationException {
        ViewerProbe screen = typing();
        Rect2i page = screen.getWebViewportBounds();
        PageTyping.pressed(screen, page.getX() + page.getWidth() / 2.0, page.getY() + page.getHeight() / 2.0, 0);
        SessionTesting.step(ViewerProbe.session());
        assertTrue(screen.support().editing(), "ページの中");
        PageTyping.pressed(screen, 1, 1, 0);
        SessionTesting.step(ViewerProbe.session());
        assertFalse(screen.support().editing(), "ページの外（一覧の検索の欄など）");
        assertFalse(press(screen, GLFW.GLFW_KEY_R));
        assertEquals(0, screen.keys);
    }

    @Test
    @DisplayName("ほかの MOD が画面に足した欄に打つ間は、そちらへ。ページを押すと、ページへ戻る")
    void anotherFieldOnTheScreenKeepsItsKeys() throws ReflectiveOperationException {
        ViewerProbe screen = typing();
        boolean[] focused = {false};
        screen.setFocused(new GuiEventListener() {
            @Override public void setFocused(boolean now) { focused[0] = now; }

            @Override public boolean isFocused() { return focused[0]; }
        });
        assertTrue(focused[0]);
        assertFalse(press(screen, GLFW.GLFW_KEY_R), "EMI の検索の欄など");
        Rect2i page = screen.getWebViewportBounds();
        PageTyping.pressed(screen, page.getX() + page.getWidth() / 2.0, page.getY() + page.getHeight() / 2.0, 0);
        assertFalse(focused[0]);
        assertTrue(press(screen, GLFW.GLFW_KEY_R));
        assertEquals(1, screen.keys);
    }

    @Test
    @DisplayName("ほかの MOD の画面に置いたページでも同じ。Esc だけは PageParts が受ける")
    void aPageOnAnotherScreenKeepsItsKeys() {
        List<GuiEventListener> children = new ArrayList<>();
        Screen other = new Screen(Component.literal("other")) {
            @Override public List<? extends GuiEventListener> children() { return children; }
        };
        EnderPageWidget part = new EnderPageWidget(other, ViewerProbe.SESSION, 200, 20, 80, 60);
        children.add(part);
        SessionContext session = ViewerProbe.session();
        session.loadLocalHtml("<body style='margin:0'><input id=f></body>", 80, 60);
        SessionTesting.step(session);
        part.focusWebInput("f", "");
        SessionTesting.step(session);
        assertFalse(press(other, GLFW.GLFW_KEY_R), "部品に入っていない");
        other.setFocused(part);
        assertTrue(press(other, GLFW.GLFW_KEY_R));
        assertFalse(press(other, GLFW.GLFW_KEY_ESCAPE), "Esc は PageParts が受ける");
        assertTrue(part.support().editing());
    }
}
