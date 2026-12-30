package com.nishiyu.enderframelib.mc.client;

import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.InvisibleInputScreen;
import io.github.bulixengine.host.EditState;
import io.github.bulixengine.host.FocusInfo;
import io.github.bulixengine.web.DOMRect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.renderer.Rect2i;
import org.jetbrains.annotations.Nullable;

/**
 * 1 つの画面か、画面の一部に置いた頁の、頁の文字の欄への打ち込み。26 の Minecraft は、欄を選んだと知らされた間だけ、日本語の入力を許し（26.1.2・26.2）、文字を届ける（26.3）。
 * 変換の途中の文字も、OS ではなく画面が出す決まりなので、頁の欄に出させる。
 */
final class McTyping {
    /** 画面か、画面の部品。 */
    private final GuiEventListener owner;
    /** 欄を選んだと知らせてあるか。 */
    private boolean on;
    /** 知らせた欄の場所（GUI の単位。変換の候補の窓が、ここを避けて出る）。 */
    private @Nullable Rect2i place;

    McTyping(GuiEventListener owner) { this.owner = owner; }

    /** 知らせる頁（開いていなければ null）。 */
    private @Nullable SessionContext page() {
        String id = owner instanceof EnderScreen page ? page.support().sessionId() : owner instanceof InvisibleInputScreen field ? field.sessionId() : null;
        return id == null ? null : ClientWebManager.getSession(id);
    }

    /** 毎フレーム: 頁の欄を編集しているかと、欄の場所を知らせる。 */
    void frame() {
        SessionContext page = page();
        typing(page != null && (owner instanceof Screen || owner.isFocused()) && page.view().input().focus().map(FocusInfo::textEntry).orElse(false));
        if (!on) return;
        Rect2i now = page.view().input().edit().map(this::place).orElse(null);
        if (now == null || same(now, place)) return;
        place = now;
        Minecraft.getInstance().textInputManager().setTextInputArea(now.getX(), now.getY(), now.getX() + now.getWidth(), now.getY() + now.getHeight());
    }

    /** 画面か、部品のフォーカスが外れた。 */
    void end() {
        if (on) Minecraft.getInstance().onTextInputFocusChange(owner, false);
        on = false;
    }

    private void typing(boolean now) {
        if (now == on) return;
        on = now;
        place = null;
        // 同じ画面の Minecraft の部品へ移ったのなら、その欄が知らせた後なので、取り消さない（26.1.2・26.2 は、誰の知らせかを区別しない）
        if (now || !(owner instanceof Screen screen) || screen.getFocused() == null) Minecraft.getInstance().onTextInputFocusChange(owner, now);
    }

    /** キャレットの場所。世界の中の欄は、照準を合わせて押した所なので、窓の中央とみなす。 */
    private Rect2i place(EditState edit) {
        DOMRect caret = edit.caret();
        if (owner instanceof EnderScreen page) return page.support().toScreenRect((int) caret.getX(), (int) caret.getY(), Math.max(1, (int) caret.getWidth()), Math.max(1, (int) caret.getHeight()));
        Screen screen = (Screen) owner;
        return new Rect2i(screen.width / 2, screen.height / 2, 1, 10);
    }

    private static boolean same(Rect2i a, @Nullable Rect2i b) {
        return b != null && a.getX() == b.getX() && a.getY() == b.getY() && a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight();
    }

    /** 変換の途中の文字（null なら終わり）。頁の欄が受けたか。 */
    boolean composing(@Nullable PreeditEvent event) {
        SessionContext page = page();
        if (page == null || !on && event != null) return false;
        page.input().composing(event == null ? null : event.fullText(), event == null ? 0 : event.caretPosition());
        return on;
    }
}
