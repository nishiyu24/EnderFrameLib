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
 * 世界（{@link WorldView}）を、外の世界の手前に置いた窓に映し、キーとマウスを中の体（{@link Body}）へ渡す画面。外の世界の写しと、中の世界の 2 つの使い方がある。EnderFrameLib に触るのはこの型だけ。
 * 頁（{@code assets/mcworld/world.html}）が読めてから世界を作り、閉じたら全て放す。
 */
final class McWorldScreen extends AbstractEnderScreen {
    private static int opened;

    /** 中の世界で遊ぶ（false なら、外の世界の写しを歩く）。 */
    private final boolean inner;
    /** 中の世界（{@link #inner} のとき、入るよう頼んでから閉じるまで）。 */
    @Nullable
    private InnerClient client;
    private String note = "";
    private boolean asked;
    /** 読めた頁の、世界を映す窓の大きさ（読めるまで null）。 */
    @Nullable
    private volatile Part part;
    private volatile boolean full;
    private boolean empty;
    @Nullable
    private WorldView view;
    /** マウスを捕捉している（カーソルを隠して窓に閉じ込め、動きを視点に使う）。 */
    private boolean captured;
    private final double[] mouseX = new double[1], mouseY = new double[1];
    private double lastX, lastY;
    private boolean status;
    private int ticks;
    /** 台本のキー（計測。null なら本物のキー）。 */
    private Body.@Nullable Keys script;

    McWorldScreen(boolean inner) {
        super(Component.literal("Minecraft in Minecraft"), "mcworld_" + opened++, 0, 0);
        this.inner = inner;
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
        if (part == null) {
            if (asked) return null;
            asked = true;
            session.post(() -> {
                var w = session.view().window();
                Element world = w.getDocument().getElementById("world");
                if (world != null && full) w.getDocument().getBody().getClassList().add("full");
                if (world != null) part = Part.of(world, w);
                asked = false;
            });
            return null;
        }
        if (empty) return null;
        if (!inner) {
            open(session, new Walker(minecraft.level, minecraft.player), minecraft.options.getEffectiveRenderDistance());
        } else if (client == null) {
            client = InnerClient.enter();
        } else if (client.why() != null) {
            note(client.why());
        } else if (client.ready()) {
            open(session, client, client.radius());
        } else {
            note("中の世界を用意しています");
            client.step(Body.Keys.NONE);
        }
        return view;
    }

    private void open(SessionContext session, Body body, int radius) {
        view = new WorldView(body, session::post, () -> session.view().extensions().require(Scene3D.class), "world", part, radius);
        note("");
        if (script == null) capture(true);
    }

    /** 画面の中央の知らせ（空なら消す）。 */
    private void note(String text) {
        if (note.equals(text)) return;
        note = text;
        page("note", e -> {
            e.setTextContent(text);
            e.getClassList().toggle("on", !text.isEmpty());
        });
    }

    @Override
    public void render(GuiGraphics g, int x, int y, float partialTick) {
        WorldView v = view();
        if (v != null && v.stale()) {
            v.close();
            view = null;
            SessionContext session = session();
            if (!v.body.gone() && session != null) open(session, v.body, v.radius); // 資源の読み直し
            v = view;
        }
        if (v != null) {
            turn(v.body);
            v.frame(minecraft.getTimer().getGameTimeDeltaPartialTick(true));
        }
        super.render(g, x, y, partialTick);
    }

    @Override
    public void tick() {
        super.tick();
        if (view == null) return;
        view.tick(script != null ? script : captured ? keys() : Body.Keys.NONE);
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
    private Body.Keys keys() {
        var o = minecraft.options;
        return new Body.Keys(down(o.keyUp), down(o.keyDown), down(o.keyLeft), down(o.keyRight), down(o.keyJump), down(o.keyShift), down(o.keySprint), down(o.keyAttack), down(o.keyUse));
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
    private void turn(Body body) {
        if (!captured) return;
        if (!minecraft.isWindowActive()) {
            capture(false);
            return;
        }
        GLFW.glfwGetCursorPos(minecraft.getWindow().getWindow(), mouseX, mouseY);
        double k = minecraft.options.sensitivity().get() * 0.6 + 0.2, f = k * k * k * 8;
        body.self().turn((mouseX[0] - lastX) * f, (mouseY[0] - lastY) * f * (minecraft.options.invertYMouse().get() ? -1 : 1));
        lastX = mouseX[0];
        lastY = mouseY[0];
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        if (view == null || script != null) return true;
        if (captured) view.body.press(InputConstants.Type.MOUSE.getOrCreate(button));
        else capture(true);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) { return true; }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) { return true; }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        if (captured) view.body.scroll(sy);
        return true;
    }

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
        } else if (captured) {
            view.body.press(InputConstants.getKey(key, scan));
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
        if (client != null) client.close();
        client = null;
        part = null;
        asked = true; // 閉じた後に作り直さない
    }

    // ------------------------------------------------------------------ 計測

    /** 本物のキーとマウスの代わりに台本で動かす。 */
    void script(Body.Keys keys) {
        script = keys;
        capture(false);
        if (session() != null) page("help", e -> e.getClassList().remove("on"));
    }

    boolean captured() { return captured; }

    /** 外の世界の写しを歩く体。 */
    Walker walker() { return (Walker) view.body; }

    @Nullable InnerClient client() { return client; }

    /** 描画のスレッドで UI（3D を含む）が使った時間の合計（ns）。 */
    static long uiNanos() { return InGameProfiler.PROFILER.totalNanos(HostStageTimes.Stage.HOST_UI_FRAME); }

    static void measure() { InGameProfiler.PROFILER.enable(true); }

    /** 世界を作らずに頁だけを動かす（3D の費用を比べる相手）。 */
    void empty() { empty = true; }

    /** 窓を画面いっぱいに広げ、枠を消す（本物の画面と比べるとき。画面を開く前に呼ぶ）。 */
    void full() { full = true; }

    /** 本物の画面と並べるときに、照準を消す。 */
    void bare() { page("cross", e -> e.setAttribute("style", "display: none")); }
}
