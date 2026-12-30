package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.client.PartSupport;
import com.nishiyu.enderframelib.api.client.ScreenHooks;
import com.nishiyu.enderframelib.api.client.ScreenSupport;
import com.nishiyu.enderframelib.client.GlfwKeys;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 画面の一部に置いた頁（公開の {@code EnderPageWidget} の中身。EF8-7）。頁の処理は {@link ScreenPage} が受け持ち、ここは部品としての作法だけを
 * 持つ: 部品の所へ置く・Tab を画面の次の部品へ渡す・押したボタンを必ず離す・画面が閉じたら頁を閉じる。Minecraft のスレッドで使う。
 */
public final class PagePart implements PartSupport {
    /** Tab で止まれる要素。 */
    private static final String FOCUSABLE = "a[href], button, input, select, textarea, summary, [tabindex], [contenteditable]";
    /** 頁のどの要素の上でもない所。 */
    private static final double AWAY = -1e6;

    private final AbstractWidget widget;
    private final ScreenPage page;
    private boolean loaded;
    /** フォーカスが外れたので、次に描くときに頁の要素からも外す。 */
    private boolean leaving;
    /** この頁で押して、まだ離していないボタン（ビット）。 */
    private int held;

    public PagePart(AbstractWidget widget, ScreenHooks hooks, String sessionId) {
        this.widget = widget;
        this.page = ScreenPage.part(hooks, sessionId, widget.getWidth(), widget.getHeight());
        page.place(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
        page.follow(() -> comeback(hooks.screen()));
    }

    private static ScreenSupport.Comeback comeback(Screen screen) {
        return screen instanceof AbstractContainerScreen<?> container ? ScreenSupport.Comeback.of(container.getMenu()) : ScreenSupport.Comeback.UNKNOWN;
    }

    @Override public ScreenPage page() { return page; }

    // ------------------------------------------------------------------ 1 フレーム

    @Override
    public void draw(GuiGraphics graphics, int mouseX, int mouseY) {
        if (widget.getWidth() <= 0 || widget.getHeight() <= 0) return;
        beforeDraw();
        double[] mouse = mouse(mouseX, mouseY);
        // 部品の外の位置も渡す: 押したまま外へ出たドラッグを、Minecraft が知らせないボタンでも続ける
        if (widget.isActive() || held != 0) page.hover(mouse[0], mouse[1]);
        else page.hover(AWAY, AWAY);
        page.draw(graphics, Minecraft.getInstance().font, mouse[0], mouse[1]);
    }

    /** 頁を読み、部品の今の所へ置き、値を頁へ写す。 */
    void beforeDraw() {
        if (!loaded || page.session() == null) page.load(false);
        loaded = true;
        if (leaving) blur();
        leaving = false;
        page.place(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
        page.beforeFrame();
    }

    /** 頁の上のマウス。画面が渡した位置が本物のマウスなら、GUI の単位に丸める前の位置（上に別の画面がある間などは、画面が渡した位置）。 */
    private double[] mouse(int mouseX, int mouseY) {
        double[] real = page.mouse();
        double x = page.toWebX(mouseX), y = page.toWebY(mouseY);
        return Math.abs(real[0] - x) <= 1 && Math.abs(real[1] - y) <= 1 ? real : new double[] {x, y};
    }

    // ------------------------------------------------------------------ マウス

    @Override
    public boolean covers(double x, double y) {
        SessionContext session = page.session();
        return held != 0 || session != null && session.input().hitAt(page.toWebX(x), page.toWebY(y)).isPresent();
    }

    @Override
    public boolean mousePressed(double x, double y, int button) {
        boolean used = page.mousePressed(page.toWebX(x), page.toWebY(y), button);
        if (used) held |= 1 << button;
        return used;
    }

    /** Minecraft は、左のほかのボタンと、フォーカスが移った後の解放を部品へ知らせない。残りは {@link PageParts} が知らせる。 */
    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if ((held & 1 << button) == 0) return false;
        held &= ~(1 << button);
        page.mouseReleased(page.toWebX(x), page.toWebY(y), button);
        return true;
    }

    // ------------------------------------------------------------------ キーとフォーカス

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_TAB) return tab(scanCode, modifiers);
        boolean editing = page.editing();
        // 欄に打っている間のキーを、画面に使わせない（品物の枠の上で打った「1」が、品物を入れ替える）
        return page.keyPressed(keyCode, scanCode, modifiers) || editing;
    }

    /** エンジンの Tab は、頁の終わりまで来ると初めへ戻る。部品では、そこで頁を出て、画面の次の部品へ渡す。 */
    private boolean tab(int scanCode, int modifiers) {
        SessionContext session = page.session();
        if (session == null) return false;
        boolean back = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
        int before = session.answer(() -> focusedAt(session), () -> -1);
        page.keyPressed(GLFW.GLFW_KEY_TAB, scanCode, modifiers);
        int after = session.answer(() -> focusedAt(session), () -> Integer.MAX_VALUE);
        boolean left = after < 0 || before >= 0 && (back ? after >= before : after <= before);
        if (left) blur();
        return !left;
    }

    /** フォーカスのある要素の、文書の中の順番（無ければ -1。論理の側）。 */
    private static int focusedAt(SessionContext session) {
        Element active = session.dom().getActiveElement();
        if (active == null || active == session.dom().getBody()) return -1;
        int at = 0;
        for (Node e : session.dom().querySelectorAll("*")) {
            if (e == active) return at;
            at++;
        }
        return -1;
    }

    @Override
    public boolean focusable() {
        SessionContext session = page.session();
        return session != null && session.answer(() -> session.dom().querySelector(FOCUSABLE) != null, () -> true);
    }

    @Override
    public void focusChanged(boolean before, boolean now) {
        if (!now) {
            leaving |= before; // Minecraft は押すたびに外して付け直すので、頁の要素から外すのは、次に描くときまで待つ
            return;
        }
        boolean again = leaving;
        leaving = false;
        Minecraft mc = Minecraft.getInstance();
        if (before || again || mc == null || !mc.getLastInputType().isKeyboard()) return;
        page.keyPressed(GLFW.GLFW_KEY_TAB, 0, GlfwKeys.heldModifiers() & GLFW.GLFW_MOD_SHIFT); // Tab で入ってきた: 頁の端の要素へ
    }

    private void blur() {
        page.onView(window -> {
            Element active = window.getDocument().getActiveElement();
            if (active != null) active.blur();
        });
    }
}
