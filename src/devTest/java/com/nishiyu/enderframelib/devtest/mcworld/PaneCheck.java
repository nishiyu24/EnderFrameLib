package com.nishiyu.enderframelib.devtest.mcworld;

import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.Y;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.as;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.result;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.server;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.command;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.doing;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.frames;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.on;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.shot;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.sleep;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.until;

import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Matrix4d;
import org.joml.Vector4d;
import org.lwjgl.glfw.GLFW;

/**
 * 遊ぶのをやめた後に残る景色の、実機の確認（{@link MonitorCheck} の段）: 窓としての見え方と「画面を消す」（pane）、歩く・しゃがむときの見え方（sway）、やめた直後に急いで何かをしたとき（hurry・again）、重さ（still）。
 */
final class PaneCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    /** 見る場所（x, z。モニターの面は z = 4）: 正面・遠く・近く・斜め。 */
    private static final double[][] PLACES = {{0, 2.4}, {0, 0.5}, {0, -4}, {-3, 2}, {3, 2}, {-5, 2.8}, {5, 2.8}};

    private PaneCheck() {}

    /** {@code (x, z)} に立って、モニターの真ん中を見る。 */
    private static void stand(double x, double z) {
        PlaceCheck.look(x, z, new Vec3(0, Y + 1, 4));
        frames(5);
    }

    /** 遊んで、形が揃ったらやめる。景色が止まるのを待たずに {@code then} をする。 */
    private static MonitorView quit(Runnable before, Runnable then) {
        command(MonitorCheck.HOME);
        sleep(300);
        doing(() -> MC.options.hideGui = false);
        MonitorView v = MonitorCheck.enter();
        InnerCheck.world(6000, false, Difficulty.PEACEFUL);
        before.run();
        InnerCheck.settle(v, 60_000, "形");
        doing(() -> MC.setScreen(null));
        then.run();
        return v;
    }

    private static boolean stops(MonitorView v) { return until(() -> on(v::still), 15_000, "止まる"); }

    private static boolean ended() { return until(() -> server(() -> InnerWorld.level() == null), 60_000, "中のワールドを閉じる"); }

    // ------------------------------------------------------------------ 見え方

    /** 窓の右半分を、赤い塊が横切る場面。切り口は、窓の面にちょうど重なる。 */
    private static void red() {
        as("gamemode spectator @s");
        as("tp @s 0 " + Y + " 0 0 0");
        sleep(1500);
        String run = InnerCheck.NAMED + "run fill ";
        command(run + "-16 " + Y + " -6 16 " + (Y + 11) + " 18 minecraft:air", run + "-16 " + (Y - 1) + " -6 16 " + (Y - 1) + " 18 minecraft:grass_block", run + "-14 " + Y + " -5 -1 " + (Y + 8) + " 3 minecraft:red_concrete");
        as("tp @s 0 " + Y + " 0.5 0 0");
        as("item replace entity @s weapon.mainhand with minecraft:diamond_sword");
        as("gamemode creative @s");
        sleep(600);
    }

    static void look() {
        MonitorView v = quit(PaneCheck::red, () -> { });
        long left = System.nanoTime();
        result(on(() -> MC.screen == null && MC.mouseHandler.isMouseGrabbed() || !MC.isWindowActive()), "やめると、操作は外へ戻る");
        boolean still = stops(v);
        double took = (System.nanoTime() - left) / 1e9;
        result(still && ended(), "揃ってから止まり、中のワールドは閉じる", String.format(Locale.ROOT, "%.1f 秒で止まった", took));
        doing(() -> MC.options.hideGui = true); // 外の手が、窓の縁に重なる
        for (int i = 0; i < PLACES.length; i++) {
            stand(PLACES[i][0], PLACES[i][1]);
            shot("pane-" + i);
            corners(v, "場所 " + i);
            edges(v, "場所 " + i);
        }
        head(v);
        doing(() -> MC.options.hideGui = false);

        double u = 1.0 / v.face.pageUnits();
        PlaceCheck.look(0, 1.8, new Vec3(-2 + 56 * u, Y + 22 * u, 4)); // 見る人の右下の「画面を消す」
        frames(5);
        shot("pane-off");
        result(MonitorCheck.button(GLFW.GLFW_MOUSE_BUTTON_LEFT) && on(() -> MonitorView.now() == null && MC.screen == null && McWorldScreen.pages() == 0), "「画面を消す」を押すと、消える");
    }

    /** 窓の面の上の点を通る視線の先の点が、どの奥行きでも、ページの同じ所に映るか（CSS px のずれ。窓の四隅を含む）。 */
    private static void corners(MonitorView v, String where) {
        Pane p = on(() -> v.view().pane());
        double u = v.face.pageUnits(), worst = 0;
        for (double[] at : new double[][] {{0, 0}, {1, 0}, {0, 1}, {1, 1}, {0.5, 0.5}, {0.1, 0.9}, {0.9, 0.3}}) for (double k : new double[] {1, 1.5, 8, 60}) {
            double[] g = v.view().shown(p.beyond(at[0], at[1], k)).join();
            worst = Math.max(worst, Math.hypot(g[0] - at[0] * v.face.width() * u, g[1] - at[1] * v.face.height() * u));
        }
        result(worst < 1, where + ": 奥の物が、目と窓を結ぶ線の上に映る", String.format(Locale.ROOT, "ずれ %.3f CSS px、画角 %.0f", worst, p.fov()));
    }

    /** 立ったまま首を左右に振っても、奥の景色が窓の中でずれないか（壁に開いた穴と同じ）。 */
    private static void head(MonitorView v) {
        stand(0, 1.6);
        float yaw = on(() -> MC.player.getYRot());
        Vec3 far = on(() -> v.view().pane()).beyond(0.5, 0.5, 12);
        double[] at = new double[3];
        for (int i = 0; i < 3; i++) {
            float turn = 28 * (i - 1);
            doing(() -> MC.player.setYRot(yaw + turn));
            sleep(150);
            frames(5);
            at[i] = v.view().shown(far).join()[0];
        }
        doing(() -> MC.player.setYRot(yaw));
        result(Math.abs(at[0] - at[1]) < 0.5 && Math.abs(at[2] - at[1]) < 0.5, "立ったまま首を振っても、奥の景色は窓の中で動かない", String.format(Locale.ROOT, "ずれ %.3f・%.3f CSS px", at[0] - at[1], at[2] - at[1]));
    }

    /** 画面の写真の、窓のうちの割合の場所の色（写っていなければ null）。 */
    private static int[] pixel(NativeImage img, double[] at) {
        if (at[0] < 0.01 || at[0] > 0.99 || at[1] < 0.01 || at[1] > 0.99) return null;
        int c = img.getPixelRGBA((int) (at[0] * img.getWidth()), (int) (at[1] * img.getHeight()));
        return new int[] {c & 255, c >> 8 & 255};
    }

    /** {@link #red} の切り口は、どこから見てもページの同じ所が端まで赤いか（隙間・枠・穴が無い）。 */
    private static void edges(MonitorView v, String where) {
        int[] n = on(() -> {
            int seen = 0, bad = 0;
            double pp = v.face.pagePixels(), right = v.face.width() - 0.03, bottom = v.face.height() - 0.8;
            try (NativeImage img = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
                for (int i = 0; i < 900; i++) {
                    double[] o = v.over(new Spot((3.06 + (right - 3.06) * (i % 30) / 29) * pp, (0.03 + (bottom - 0.03) * (i / 30) / 29) * pp));
                    if (o == null || pixel(img, o) == null) continue;
                    seen++;
                    boolean red = false; // 斜めでは、縁までの幅が 1 画素に満たないので、すぐ隣の画素までに赤があればよい
                    for (int k = 0; k < 9; k++) {
                        int[] c = pixel(img, new double[] {o[0] + (k % 3 - 1.0) / img.getWidth(), o[1] + (k / 3 - 1.0) / img.getHeight()});
                        red |= c != null && c[0] >= 60 && c[0] >= 2 * c[1];
                    }
                    if (!red) bad++;
                }
            }
            return new int[] {seen, bad};
        });
        result(n[0] > 100 && n[1] == 0, where + ": 切り口が、窓の端まで隙間なく続く", "見た点 " + n[0], "赤くない " + n[1]);
    }

    // ------------------------------------------------------------------ 歩く・しゃがむ

    /** 奥の赤い目印の、真ん中（中のワールド）。 */
    private static final Vec3 MARK = new Vec3(0, Y + 2, 16);

    private static void mark() {
        red();
        String run = InnerCheck.NAMED + "run fill ";
        command(run + "-14 " + Y + " -5 -1 " + (Y + 8) + " 3 minecraft:air", run + "-1 " + (Y + 1) + " 16 0 " + (Y + 2) + " 16 minecraft:red_concrete");
        sleep(600);
    }

    /**
     * 動いている間の、フレームごとのずれ: 窓の計算に使った目と、Minecraft がそのフレームで本当に使った目（描いた行列から逆算する）のずれ（ブロック）と、
     * 奥の目印が写った所と、本物の窓なら見える所のずれ（画素。写真を撮るのは 7 フレームに 1 度。目印の端が窓の枠か画面の外に隠れるときは測らない）。
     */
    private static final class Drift {
        final MonitorView v;
        int frames, shots;
        double eye, mark, high = -1e9, low = 1e9;

        Drift(MonitorView v) { this.v = v; }

        /** 窓の中の点（窓の真ん中から、右・上・手前）を、外のワールドの場所にする。 */
        private Vec3 out(Vec3 inside, Pane.Window w) {
            var into = w.cut().into();
            var out = v.face.facing();
            var side = out.getCounterClockWise();
            Vec3 p = inside.subtract(w.at());
            double a = -p.x * into.getStepZ() + p.z * into.getStepX(), d = -(p.x * into.getStepX() + p.z * into.getStepZ());
            return v.face.center().add(side.getStepX() * a + out.getStepX() * d, p.y, side.getStepZ() * a + out.getStepZ() * d);
        }

        /** 目 {@code eye} から、窓の奥の点 {@code far} が、窓の枠と画面の端に隠れずに見えるか。 */
        private boolean clear(Vec3 eye, Vec3 camera, Matrix4d clip, Vec3 far) {
            Vec3 c = v.face.center(), n = Vec3.atLowerCornerOf(v.face.facing().getNormal());
            double near = eye.subtract(c).dot(n), t = near / (near - far.subtract(c).dot(n));
            Vec3 at = eye.lerp(far, t).subtract(c);
            Vector4d s = clip.transform(new Vector4d(far.x - camera.x, far.y - camera.y, far.z - camera.z, 1));
            return Math.hypot(at.x, at.z) < v.face.width() / 2.0 - 0.02 && Math.abs(at.y) < v.face.height() / 2.0 - 0.02 && Math.abs(s.x / s.w) < 0.98 && Math.abs(s.y / s.w) < 0.98;
        }

        void look(RenderLevelStageEvent e) {
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
            Pane p = v.view().pane();
            Matrix4d clip = new Matrix4d(e.getProjectionMatrix()).mul(new Matrix4d(e.getModelViewMatrix()));
            Vec3 camera = e.getCamera().getPosition();
            Vector4d at = new Matrix4d(clip).invert().transform(new Vector4d(0, 0, 1, 0));
            Vec3 real = camera.add(at.x / at.w, at.y / at.w, at.z / at.w);
            eye = Math.max(eye, real.distanceTo(out(new Vec3(p.x(), p.y(), p.z()), p.window())));
            high = Math.max(high, real.y);
            low = Math.min(low, real.y);
            if (frames++ % 7 != 0) return;
            for (int k = 0; k < 4; k++) if (!clear(real, camera, clip, out(MARK.add(k % 2 * 2 - 1, k / 2 * 2 - 1, 0), p.window()))) return;
            Vec3 m = out(MARK, p.window()).subtract(camera);
            Vector4d to = clip.transform(new Vector4d(m.x, m.y, m.z, 1));
            double sx = 0, sy = 0;
            int n = 0;
            try (NativeImage img = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
                for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) {
                    int c = img.getPixelRGBA(x, y), r = c & 255;
                    if (r < 60 || r < 2 * (c >> 8 & 255) || r < 2 * (c >> 16 & 255)) continue;
                    sx += x + 0.5;
                    sy += y + 0.5;
                    n++;
                }
                if (n < 20) return;
                shots++;
                mark = Math.max(mark, Math.hypot(sx / n - (to.x / to.w + 1) / 2 * img.getWidth(), sy / n - (1 - to.y / to.w) / 2 * img.getHeight()));
            }
        }
    }

    /** @param marked 目印も測るか（後ろからの視点では、自分の体が目印を隠す） */
    private static void drift(MonitorView v, String what, boolean marked, Runnable move) {
        Drift d = new Drift(v);
        java.util.function.Consumer<RenderLevelStageEvent> look = d::look;
        doing(() -> NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, look));
        move.run();
        doing(() -> NeoForge.EVENT_BUS.unregister(look));
        result(d.frames > 20 && d.eye < 0.002 && (!marked || d.shots > 4 && d.mark < 2), what + ": 奥の景色が、本物の窓と同じに見える", String.format(Locale.ROOT, "目のずれ %.4f ブロック、目印のずれ %s、目の高さの幅 %.3f、%d フレーム・写真 %d 枚", d.eye, marked ? String.format(Locale.ROOT, "%.1f 画素", d.mark) : "-", d.high - d.low, d.frames, d.shots));
    }

    private static void press(KeyMapping k, long ms) {
        doing(() -> KeyMapping.set(k.getKey(), true));
        sleep(ms);
        doing(() -> KeyMapping.set(k.getKey(), false));
    }

    /** 窓の前で歩く・しゃがむ・傷つくと、目が揺れる。窓の奥は、その目から見えるとおりに動くか（枠と一緒に揺れると、貼った絵に見える）。 */
    static void sway() {
        MonitorView v = quit(PaneCheck::mark, () -> { });
        stops(v);
        ended();
        doing(() -> MC.options.hideGui = true);
        stand(0, 1.2);
        sleep(1000);
        drift(v, "立つ", true, () -> sleep(500));
        drift(v, "左右に歩く", true, () -> {
            for (int i = 0; i < 4; i++) press(i % 2 == 0 ? MC.options.keyLeft : MC.options.keyRight, i == 0 ? 300 : 600);
        });
        stand(0, -2);
        drift(v, "前後に歩く", true, () -> {
            for (int i = 0; i < 2; i++) press(i % 2 == 0 ? MC.options.keyUp : MC.options.keyDown, 700);
        });
        stand(0, 1.2);
        sleep(500);
        drift(v, "しゃがむ・立つ", true, () -> {
            for (int i = 0; i < 2; i++) {
                press(MC.options.keyShift, 500);
                sleep(500);
            }
        });
        drift(v, "跳ぶ", true, () -> {
            press(MC.options.keyJump, 100);
            sleep(900);
        });
        drift(v, "歩きながら傷つく", true, () -> {
            command("damage @p 1 minecraft:generic");
            press(MC.options.keyLeft, 300);
            press(MC.options.keyRight, 300);
        });
        for (CameraType t : new CameraType[] {CameraType.THIRD_PERSON_BACK, CameraType.FIRST_PERSON}) {
            doing(() -> MC.options.setCameraType(t));
            if (t != CameraType.FIRST_PERSON) drift(v, "後ろからの視点で歩く", false, () -> {
                press(MC.options.keyLeft, 400);
                press(MC.options.keyRight, 400);
            });
        }
        doing(() -> MC.options.bobView().set(false));
        drift(v, "揺れを切って歩く", true, () -> {
            for (int i = 0; i < 2; i++) press(i % 2 == 0 ? MC.options.keyLeft : MC.options.keyRight, i == 0 ? 300 : 600);
        });
        doing(() -> {
            MC.options.bobView().set(true);
            MC.options.hideGui = false;
            v.close();
        });
        command(MonitorCheck.HOME);
    }

    // ------------------------------------------------------------------ やめた直後に急ぐ

    /** 待ってから見たときの、描く三角形の数。 */
    private static long whole;

    private static MonitorView hurry(Runnable then) { return quit(PaneCheck::red, then); }

    /** 正面へ戻って見る: 景色が残り、描く量が、待ってから見たときと同じか。 */
    private static void kept(MonitorView v, String how) {
        boolean still = stops(v), out = ended();
        doing(() -> MC.options.hideGui = true);
        stand(0, 1.6);
        if (!still || on(MonitorView::now) != v) {
            result(false, "急ぐ: " + how, "止まった " + still, on(v::why));
            return;
        }
        doing(() -> v.view().count());
        sleep(200);
        long triangles = on(() -> v.view().counts()).triangles();
        if (whole == 0) whole = triangles;
        result(out && Math.abs(triangles - whole) < whole / 50, "急ぐ: " + how, "三角形 " + triangles + " / " + whole, "中のワールドを閉じた " + out);
        edges(v, how);
        doing(v::close);
    }

    private static void gone(MonitorView v, String how) {
        result(until(() -> on(() -> MonitorView.now() == null && McWorldScreen.pages() == 0), 10_000, how) && ended(), "急ぐ: " + how + "（景色は残らない）", on(v::why));
    }

    static void hurry() {
        // 1 度入って、続きの場所をそろえる（初めの出現場所は毎回違い、隣の塊から移ると、Minecraft が端の柱を 1 列多く持つ）
        MonitorView v = hurry(() -> { });
        stops(v);
        doing(v::close);
        ended();
        kept(hurry(() -> { }), "そのまま待つ");
        kept(hurry(() -> command("tp @a 0.0 " + Y + " -12 0 0")), "すぐに離れる");
        kept(hurry(() -> command("tp @a 0.0 " + Y + " 8 0 0")), "すぐに裏へ回る");
        kept(hurry(() -> command("damage @p 1 minecraft:generic")), "すぐに傷つく");
        kept(hurry(() -> on(() -> MC.reloadResourcePacks()).join()), "すぐに資源を読み直す");
        kept(hurry(() -> {
            until(() -> on(() -> MonitorView.now().still()), 15_000, "止まる");
            on(() -> MC.reloadResourcePacks()).join();
            sleep(500);
        }), "止まった後に資源を読み直す");
        doing(() -> MC.options.hideGui = false);
    }

    /** やめた直後に、また遊ぶ・壊す。入る前にやめる。 */
    static void again() {
        MonitorView[] again = new MonitorView[1];
        MonitorView first = hurry(() -> again[0] = MonitorCheck.enter());
        InnerCheck.settle(again[0], 60_000, "形");
        doing(() -> MC.setScreen(null));
        result(again[0] != first, "急ぐ: すぐにまた遊ぶ");
        kept(again[0], "すぐにまた遊んで、またやめる");
        gone(hurry(() -> command("setblock -1 " + (Y + 1) + " 4 minecraft:air")), "すぐに壊す");
        MonitorCheck.build(MonitorCheck.MAIN, 4, 2);
        command(MonitorCheck.HOME);
        sleep(500);
        MonitorView early = MonitorCheck.click();
        doing(() -> MC.setScreen(null));
        gone(early, "入る前にやめる");
        doing(() -> MC.options.hideGui = false);
    }

    // ------------------------------------------------------------------ 重さ

    /** 誰も遊んでいないモニターと、残した景色の前で、立つ・見回す・左右に歩く・目をそらす。 */
    static void weigh() throws Exception {
        McWorldCheck.Times[] t = {new McWorldCheck.Times("誰も遊んでいないモニターの前で左右に歩く"), new McWorldCheck.Times("景色の前に立つ"), new McWorldCheck.Times("景色の前で見回す"), new McWorldCheck.Times("景色の前で左右に歩く"),
                new McWorldCheck.Times("景色から目をそらす")};
        stand(0, 1.6);
        strafe(null);
        strafe(t[0]);
        MonitorView v = quit(() -> as("gamemode creative @s"), () -> { });
        stops(v);
        ended();
        for (int round = 0; round < 3; round++) { // 最初の 1 回は暖機
            boolean count = round > 0;
            stand(0, 1.6);
            turning(count ? t[1] : null, 0, 0);
            turning(count ? t[2] : null, 0, 20);
            strafe(count ? t[3] : null);
            stand(0, 1.6);
            turning(count ? t[4] : null, 180, 0);
        }
        StringBuilder text = new StringBuilder("モニター（残した景色）・4×2 ブロック・ページ " + v.face.pagePixels() * 4 + "x" + v.face.pagePixels() * 2 + "・窓 " + on(() -> MC.getWindow().getWidth() + "x" + MC.getWindow().getHeight()) + "（ms。描画のスレッド）\n");
        for (McWorldCheck.Times each : t) text.append(each.rows());
        Files.writeString(Path.of("mcworld", "monitor-still.txt"), text);
        McWorld.LOG.info("[inner] 時間 {}", text);
        doing(v::close);
        command(MonitorCheck.HOME);
    }

    private static void turning(McWorldCheck.Times to, float away, float swing) {
        float from = on(() -> MC.player.getYRot()) + away;
        doing(() -> MC.player.setYRot(from));
        frames(5);
        McWorldCheck.measuring = to;
        for (long t0 = System.nanoTime(), t; (t = System.nanoTime() - t0) < 2_500_000_000L; ) {
            float yaw = from + swing * (float) Math.sin(t / 4e8);
            doing(() -> MC.player.setYRot(yaw));
            sleep(4);
        }
        McWorldCheck.measuring = null;
    }

    private static void strafe(McWorldCheck.Times to) {
        stand(0, 1.6);
        McWorldCheck.measuring = to;
        for (int i = 0; i < 6; i++) {
            KeyMapping k = i % 2 == 0 ? MC.options.keyLeft : MC.options.keyRight;
            doing(() -> KeyMapping.set(k.getKey(), true));
            sleep(i == 0 ? 400 : 800);
            doing(() -> KeyMapping.set(k.getKey(), false));
        }
        McWorldCheck.measuring = null;
    }
}
