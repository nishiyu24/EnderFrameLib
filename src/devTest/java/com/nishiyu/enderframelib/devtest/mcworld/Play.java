package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.bulixengine.extension.scene3d.Scene3D;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Element;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 遊びの中身: ワールド（{@link WorldView}）と HUD（{@link GuiView}）を {@link Sheet} に映し、キーとマウスを中の体（{@link Body}）へ渡す（Minecraft のスレッドだけ）。
 * 外のワールドのコピーと、中のワールドの 2 つの使い方がある。どこに置かれたか（画面・モニター）は知らない。ページが読めてからワールドを作り、閉じたら全て放す。
 */
final class Play implements Playing, AutoCloseable {
    /** 置かれた所に頼む、OS のカーソルの扱い。 */
    interface Cursor {
        /** カーソルが指す、ページの中の場所（ページの面を指していなければ null）。 */
        @Nullable Spot at();

        /** カーソルを、ページの中の場所へ動かす。 */
        void to(Spot at);
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final Sheet sheet;
    private final Cursor cursor;
    /** 中のワールドへ入る口（null なら、外のワールドのコピーを歩く）。 */
    @Nullable
    private final Function<Tunnel.Pick, InnerClient> door;
    /** 開くワールド（まだ選んでいなければ null）と、それを選ぶ板・開く前の確認の板（出していなければ null）。 */
    private Tunnel.@Nullable Pick pick;
    @Nullable
    private Chooser chooser;
    /** 中のワールド（{@link #door} のとき、入るよう頼んでから閉じるまで）。 */
    @Nullable
    private InnerClient client;
    private String note = "";
    private boolean asked;
    /** 読めたページの、ワールドを映す窓の大きさ（読めるまで null）。 */
    @Nullable
    private volatile Part part;
    private volatile boolean full;
    private boolean empty;
    @Nullable
    private WorldView view;
    /** 中のワールドの HUD と画面（中のワールドのとき、{@link #view} と一緒に作る）。 */
    @Nullable
    private GuiView gui;
    /** ページの絵の置き場（読めるまで null）。 */
    @Nullable
    private volatile Album album;
    /** 中の画面が開いている。閉じたら、開く前の捕捉へ戻す。 */
    private boolean desk, resume;
    /** マウスを捕捉している（カーソルを隠して窓に閉じ込め、動きを視点に使う）。 */
    private boolean captured;
    private final double[] mouseX = new double[1], mouseY = new double[1];
    private double lastX, lastY;
    private boolean status;
    private int ticks;
    /** スクリプトのキー（計測。null なら本物のキー）。 */
    private Body.@Nullable Keys script;

    /** @param pick 選ばせずに開くワールド（選ばせるなら null） */
    Play(Sheet sheet, Cursor cursor, @Nullable Function<Tunnel.Pick, InnerClient> door, Tunnel.@Nullable Pick pick) {
        this.sheet = sheet;
        this.cursor = cursor;
        this.door = door;
        this.pick = pick;
    }

    /** ページの要素 {@code id} を論理の側で変える（まだ読めていなければ何もしない）。 */
    private void page(String id, Consumer<Element> task) {
        View of = sheet.view();
        if (of == null) return;
        sheet.execute(() -> {
            Element e = of.window().getDocument().getElementById(id);
            if (e != null) task.accept(e);
        });
    }

    /** ワールド（まだ作れなければ null。頼まれるたびに、作るところまで進める）。 */
    @Nullable
    @Override
    public WorldView view() {
        View of = sheet.view();
        if (view != null || of == null || mc.level == null || mc.player == null) return view;
        if (part == null) {
            if (asked) return null;
            asked = true;
            sheet.execute(() -> {
                var w = of.window();
                Element world = w.getDocument().getElementById("world");
                if (world != null && full) w.getDocument().getBody().getClassList().add("full");
                album = of.extensions().require(Album.class);
                if (world != null) part = Part.of(world, w);
                asked = false;
            });
            return null;
        }
        if (empty) return null;
        if (door == null) {
            open(of, new Walker(mc.level, mc.player), mc.options.getEffectiveRenderDistance());
        } else if (client == null) {
            if (pick == null) choose(of);
            else client = door.apply(pick);
        } else if (client.why() != null) {
            note(client.why());
        } else if (client.question() != null) {
            note("");
            if (chooser == null) chooser = Chooser.ask(sheet, of, client.question(), this::answered);
        } else if (client.ready()) {
            open(of, client, client.radius());
        } else {
            note(client.said());
            client.step(Body.Keys.NONE);
        }
        return view;
    }

    /** 開くワールドを選ばせる。スクリプトで動かすときは、いつもの中のワールドにする。 */
    private void choose(View of) {
        if (script != null) picked(Tunnel.Pick.USUAL);
        else if (chooser == null) {
            chooser = Chooser.list(sheet, of, this::picked);
            if (pick != null) chooser = null; // 選ぶ物が無く、その場で決まった
        }
    }

    private void picked(Tunnel.Pick p) {
        if (chooser != null) chooser.close();
        chooser = null;
        pick = p;
    }

    /** 開く前の確認の答え。やめるなら、選び直させる。 */
    private void answered(boolean yes) {
        chooser = null;
        if (client == null) return;
        if (yes) {
            client.agree();
            return;
        }
        client.close();
        client = null;
        pick = null;
        note("");
    }

    /** 選んだワールドの、続きから開く形（まだ選んでいなければ null）。 */
    Tunnel.@Nullable Pick picked() { return pick == null ? null : pick.again(); }

    private void open(View of, Body body, int radius) {
        view = new WorldView(body, sheet, () -> of.extensions().require(Scene3D.class), "world", part, radius);
        if (body == client) {
            gui = new GuiView(client, sheet, () -> of.window().getDocument(), album, part);
            page("cross", e -> e.getClassList().add("off")); // 照準は、中の HUD が出す
        }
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

    /** 1 フレーム（ページを描く前）。 */
    void frame() {
        WorldView v = view();
        if (chooser != null && script == null) chooser.move(cursor.at());
        if (v != null && v.stale()) {
            shut();
            View of = sheet.view();
            if (!v.body.gone() && of != null) open(of, v.body, v.radius); // 資源の読み直し
            v = view;
        }
        if (v == null) return;
        if (gui != null) follow();
        turn(v.body);
        v.frame(mc.getTimer().getGameTimeDeltaPartialTick(true));
        if (gui != null) gui.frame();
    }

    /** 1 刻み。中のワールドを出るよう頼まれていれば false。 */
    boolean tick() {
        if (view == null) return true;
        view.tick(script != null ? script : captured ? keys() : Body.Keys.NONE);
        if (client != null && client.gui().leaving()) return false;
        if (status && ++ticks % 10 == 0) {
            view.count();
            String text = describe(view) + (gui == null ? "" : "\n" + gui.counts());
            page("status", e -> e.setTextContent(text));
        }
        return true;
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
        var o = mc.options;
        return new Body.Keys(down(o.keyUp), down(o.keyDown), down(o.keyLeft), down(o.keyRight), down(o.keyJump), down(o.keyShift), down(o.keySprint), down(o.keyAttack), down(o.keyUse));
    }

    /** 画面を開いている間は {@link KeyMapping#isDown} が下りたままなので、キーそのものに聞く。 */
    private boolean down(KeyMapping k) {
        InputConstants.Key key = k.getKey();
        long window = mc.getWindow().getWindow();
        return switch (key.getType()) {
            case KEYSYM -> key != InputConstants.UNKNOWN && InputConstants.isKeyDown(window, key.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> false;
        };
    }

    boolean captured() { return captured; }

    /** 操作を外へ返す（映すのは続ける）。 */
    void rest() {
        capture(false);
        resume = false;
    }

    void capture(boolean on) {
        if (captured == on) return;
        captured = on;
        long window = mc.getWindow().getWindow();
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, on ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL);
        GLFW.glfwGetCursorPos(window, mouseX, mouseY);
        lastX = mouseX[0];
        lastY = mouseY[0];
        boolean help = !on && !desk;
        page("help", e -> e.getClassList().toggle("on", help));
    }

    /** 中の画面が開いたらカーソルを出し（本物と同じく真ん中から）、閉じたら元の捕捉へ戻す。開いている間は、マウスの場所を伝える。 */
    private void follow() {
        boolean open = client.screen() != null;
        if (open != desk) {
            desk = open;
            if (open) {
                resume = captured;
                capture(false);
                GuiView.Place p = gui.place();
                if (resume) cursor.to(new Spot(p.left() + p.width() / 2.0, p.top() + p.height() / 2.0));
            } else if (resume) {
                capture(true);
            }
        }
        if (script != null) return;
        client.gui().list(captured && down(mc.options.keyPlayerList));
        if (open) point(cursor.at());
    }

    /** ページの中の場所を、中の窓の GUI の座標にして伝える。窓の外なら false。 */
    boolean point(@Nullable Spot at) {
        if (at == null) return false;
        GuiView.Place p = gui.place();
        double x = p.x(at.x()), y = p.y(at.y());
        InnerMouse m = client.gui().mouse;
        m.x = x / client.gui().scale();
        m.y = y / client.gui().scale();
        return p.has(x, y);
    }

    /** 中の画面が開いていれば、マウスの場所を伝えて渡す。開いていれば true。{@code only} なら、中の窓の外は渡さない（放すのと引きずるのは、外でも届く）。 */
    private boolean pass(@Nullable Spot at, boolean only, BiConsumer<Screen, InnerMouse> what) {
        if (client == null || gui == null || client.screen() == null) return false;
        if (point(at) || !only) client.act(s -> what.accept(s, client.gui().mouse));
        return true;
    }

    /** マウスの動きで向きを変える（感度の式は {@code MouseHandler#turnPlayer} と同じ）。 */
    private void turn(Body body) {
        if (!captured) return;
        if (!mc.isWindowActive()) {
            capture(false);
            return;
        }
        GLFW.glfwGetCursorPos(mc.getWindow().getWindow(), mouseX, mouseY);
        double k = mc.options.sensitivity().get() * 0.6 + 0.2, f = k * k * k * 8;
        body.self().turn((mouseX[0] - lastX) * f, (mouseY[0] - lastY) * f * (mc.options.invertYMouse().get() ? -1 : 1));
        lastX = mouseX[0];
        lastY = mouseY[0];
    }

    void clicked(@Nullable Spot at, int button) {
        if (chooser != null) chooser.button(at, button, true);
        if (view == null || pass(at, true, (s, m) -> s.mouseClicked(m.x, m.y, button)) || script != null) return;
        if (captured) view.body.press(InputConstants.Type.MOUSE.getOrCreate(button));
        else capture(true);
    }

    void released(@Nullable Spot at, int button) {
        if (chooser != null) chooser.button(at, button, false);
        pass(at, false, (s, m) -> s.mouseReleased(m.x, m.y, button));
    }

    /** @param dx ページの画素で動いた長さ */
    void dragged(@Nullable Spot at, int button, double dx, double dy) { pass(at, false, (s, m) -> s.mouseDragged(m.x, m.y, button, dx / client.gui().scale(), dy / client.gui().scale())); }

    void scrolled(@Nullable Spot at, double sx, double sy) {
        if (chooser != null) chooser.wheel(at, sx, sy);
        else if (!pass(at, true, (s, m) -> s.mouseScrolled(m.x, m.y, sx, sy)) && captured) view.body.scroll(sy);
    }

    void typed(char c, int modifiers) { if (client != null) client.act(s -> s.charTyped(c, modifiers)); }

    void keyUp(int key, int scan, int modifiers) { if (client != null) client.act(s -> s.keyReleased(key, scan, modifiers)); }

    /** 中の画面が開いていれば、キーは全て中の画面の物。開いていないときの Esc だけは、どうするかを置かれた所が決める（false）。 */
    boolean keyDown(int key, int scan, int modifiers) {
        if (client != null && client.screen() != null) {
            client.act(s -> s.keyPressed(key, scan, modifiers));
        } else if (key == GLFW.GLFW_KEY_ESCAPE) {
            return false;
        } else if (key == GLFW.GLFW_KEY_F3) {
            status = !status;
            boolean on = status;
            page("status", e -> e.getClassList().toggle("on", on));
        } else if (captured) {
            view.body.press(InputConstants.getKey(key, scan));
        }
        return true;
    }

    // ------------------------------------------------------------------ 終わり

    /** 中のワールドからも出る（サーバーが保存する）。 */
    @Override
    public void close() {
        capture(false);
        if (chooser != null) chooser.close();
        chooser = null;
        shut();
        if (client != null) client.close();
        client = null;
        part = null;
        asked = true; // 閉じた後に作り直さない
    }

    /** 中のワールドから出て、最後の姿だけを {@link #view} に残す。中のワールドと中の人は、もう指さない（指していると、景色を消すまでメモリに残る）。 */
    void freeze() {
        client.close();
        client = null;
        if (gui != null) gui.close();
        gui = null;
        view.freeze();
    }

    private void shut() {
        if (view != null) view.close();
        view = null;
        if (gui != null) gui.close();
        gui = null;
    }

    // ------------------------------------------------------------------ 計測

    @Override
    public void script(Body.Keys keys) {
        script = keys;
        capture(false);
        page("help", e -> e.getClassList().remove("on"));
    }

    @Nullable @Override public InnerClient client() { return client; }

    @Nullable GuiView gui() { return gui; }

    @Nullable Chooser chooser() { return chooser; }

    /** コピーと HUD・画面のために、描画のスレッドで使った時間の合計（ns）。 */
    long hostNanos() { return (view == null ? 0 : view.hostNanos()) + (gui == null ? 0 : gui.nanos()); }

    /** 中の窓の GUI の座標の、ページの中の場所（スクリプトがマウスを動かすとき）。 */
    Spot spot(double x, double y) {
        GuiView.Place p = gui.place();
        int scale = client.gui().scale();
        return new Spot(x * scale + Math.round(p.left()), y * scale + Math.round(p.top()));
    }

    /** ワールドを作らずにページだけを動かす（3D の費用を比べる相手）。 */
    void empty() { empty = true; }

    /** 窓をページいっぱいに広げ、枠を消す（ページを開く前に呼ぶ）。 */
    void full() { full = true; }

    void hud(boolean on) { for (String id : new String[] {"cross", "sight", "hud"}) page(id, e -> e.getClassList().toggle("off", !on || id.equals("cross"))); }
}
