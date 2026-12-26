package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.HostStageTimes;
import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.AbstractEnderScreen;
import io.github.bulixengine.extension.scene3d.Scene3D;
import io.github.bulixengine.web.Element;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 写しの世界（{@link WorldView}）を画面いっぱいに映し、キーとマウスを歩く実体へ渡す画面。EnderFrameLib に触るのはこの型だけ。
 * 頁（{@code assets/mcworld/world.html}）が読めてから世界を作り、閉じたら全て放す。
 */
final class McWorldScreen extends AbstractEnderScreen {
    private static int opened;

    private boolean asked;
    private volatile boolean loaded;
    @Nullable
    private WorldView view;
    /** マウスを捕捉している（カーソルを隠して窓に閉じ込め、動きを視点に使う）。 */
    private boolean captured;
    private final double[] mouseX = new double[1], mouseY = new double[1];
    private double lastX, lastY;
    private boolean status;
    private int ticks;
    /** 台本のキー（計測。null なら本物のキー）。 */
    private Walker.@Nullable Keys script;

    McWorldScreen() {
        super(Component.literal("Minecraft in Minecraft"), "mcworld_" + opened++, 0, 0);
        setHtmlResource(McWorld.PAGE);
    }

    @Nullable
    private SessionContext session() { return ClientWebManager.getSession(getWebSessionId()); }

    /** 頁の要素 {@code id} を論理の側で変える（まだ読めていなければ何もしない）。 */
    private void page(String id, Consumer<Element> task) {
        onView(w -> {
            Element e = w.getDocument().getElementById(id);
            if (e != null) task.accept(e);
        });
    }

    /** 世界（まだ作れなければ null）。 */
    @Nullable
    WorldView view() {
        SessionContext session = session();
        if (view != null || session == null || minecraft.level == null || minecraft.player == null) return view;
        if (!loaded) {
            if (asked) return null;
            asked = true;
            session.post(() -> {
                loaded = session.view().window().getDocument().getElementById("world") != null;
                asked = false;
            });
            return null;
        }
        open(session, new Walker(minecraft.level, minecraft.player));
        return view;
    }

    private void open(SessionContext session, Walker walker) {
        view = new WorldView(minecraft.level, walker, session::post, () -> session.view().extensions().require(Scene3D.class), "world", minecraft.options.getEffectiveRenderDistance());
        if (script == null) capture(true);
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float partialTick) {
        WorldView v = view();
        if (v != null && v.stale()) {
            v.close();
            view = null;
            SessionContext session = session();
            if (minecraft.level != null && session != null) open(session, minecraft.level == v.walker.level() ? v.walker : new Walker(minecraft.level, minecraft.player));
            v = view;
        }
        if (v != null) {
            turn(v.walker);
            v.frame(minecraft.getTimer().getGameTimeDeltaPartialTick(true));
        }
        super.render(g, x, y, partialTick);
    }

    @Override
    public void tick() {
        super.tick();
        if (view == null) return;
        view.tick(script != null ? script : captured ? keys() : Walker.Keys.NONE);
        if (status && ++ticks % 10 == 0) {
            view.count();
            String text = describe(view);
            page("status", e -> e.setTextContent(text));
        }
    }

    private static String describe(WorldView v) {
        Eye e = v.eye();
        WorldScene.Counts c = v.counts();
        String at = String.format(Locale.ROOT, "%.2f / %.2f / %.2f", e.x(), e.y(), e.z());
        return c == null ? at : at + String.format(Locale.ROOT, "\n区画 %d（見える %d、まとまり %d） 形 %d 面 %,d\n描画の命令 %d 三角形 %,d\n当て直し %,d 光 %d（ずれ %.1f）", c.sections(), c.shown(), c.regions(), c.meshes(), c.quads(),
                c.drawCalls(), c.triangles(), c.refills(), c.bake(), c.drift());
    }

    // ------------------------------------------------------------------ キーとマウス

    /** 本物と同じキーの割り当て。 */
    private Walker.Keys keys() {
        var o = minecraft.options;
        return new Walker.Keys(down(o.keyUp), down(o.keyDown), down(o.keyLeft), down(o.keyRight), down(o.keyJump), down(o.keyShift), down(o.keySprint));
    }

    /** 画面を開いている間は {@link KeyMapping#isDown} が下りたままなので、キーそのものに聞く。 */
    private boolean down(KeyMapping k) {
        InputConstants.Key key = k.getKey();
        long window = minecraft.getWindow().getWindow();
        return switch (key.getType()) {
            case KEYSYM -> key != InputConstants.UNKNOWN && InputConstants.isKeyDown(window, key.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> false;
        };
    }

    private void capture(boolean on) {
        if (captured == on) return;
        captured = on;
        long window = minecraft.getWindow().getWindow();
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, on ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL);
        GLFW.glfwGetCursorPos(window, mouseX, mouseY);
        lastX = mouseX[0];
        lastY = mouseY[0];
        if (session() != null) page("help", e -> e.getClassList().toggle("on", !on));
    }

    /** マウスの動きで向きを変える（感度の式は {@code MouseHandler#turnPlayer} と同じ）。 */
    private void turn(Walker walker) {
        if (!captured) return;
        if (!minecraft.isWindowActive()) {
            capture(false);
            return;
        }
        GLFW.glfwGetCursorPos(minecraft.getWindow().getWindow(), mouseX, mouseY);
        double k = minecraft.options.sensitivity().get() * 0.6 + 0.2, f = k * k * k * 8;
        walker.turn((mouseX[0] - lastX) * f, (mouseY[0] - lastY) * f * (minecraft.options.invertYMouse().get() ? -1 : 1));
        lastX = mouseX[0];
        lastY = mouseY[0];
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (view != null && script == null) capture(true);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) { return true; }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) { return true; }

    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) { return true; }

    @Override public boolean charTyped(char c, int modifiers) { return true; }

    /** 捕捉の間の Esc は捕捉を解き、解けていれば画面を閉じる。 */
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (captured) capture(false);
            else onClose();
        } else if (key == GLFW.GLFW_KEY_F3) {
            status = !status;
            boolean on = status;
            page("status", e -> e.getClassList().toggle("on", on));
        } else if (key == GLFW.GLFW_KEY_F12) {
            return super.keyPressed(key, scan, modifiers);
        }
        return true;
    }

    // ------------------------------------------------------------------ 終わり

    @Override
    public void onClose() {
        release();
        super.onClose();
    }

    @Override
    public void removed() {
        release();
        super.removed();
    }

    private void release() {
        capture(false);
        if (view != null) view.close();
        view = null;
        loaded = false;
        asked = true; // 閉じた後に作り直さない
    }

    // ------------------------------------------------------------------ 計測

    /** 本物のキーとマウスの代わりに台本で動かす。 */
    void script(Walker.Keys keys) {
        script = keys;
        capture(false);
        if (session() != null) page("help", e -> e.getClassList().remove("on"));
    }

    boolean captured() { return captured; }

    /** 描画のスレッドで UI（3D を含む）が使った時間の合計（ns）。 */
    static long uiNanos() { return InGameProfiler.PROFILER.totalNanos(HostStageTimes.Stage.HOST_UI_FRAME); }

    static void measure() { InGameProfiler.PROFILER.enable(true); }

    /** 世界を作らずに頁だけを動かす（3D の費用を比べる相手）。 */
    void empty() { asked = true; }

    /** 本物の画面と並べるときに、照準を消す。 */
    void bare() { page("cross", e -> e.setAttribute("style", "display: none")); }
}
