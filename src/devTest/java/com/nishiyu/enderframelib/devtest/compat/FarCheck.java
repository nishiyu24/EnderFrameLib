package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.joml.Quaternionf;
import org.joml.Vector2d;
import org.joml.Vector3f;

/**
 * 見かけの大きさで決める詳しさの実機の確認（{@code -Dcompat.check=far}。EF5-5）: 大きければ遠くても鮮明に見え、小さければ溶けて消え、消えた頁は動かない。
 */
final class FarCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    /** 見本の頁の 6 色（上の段の左から。{@code devtest_swatches.html}）。 */
    private static final int[][] SWATCHES = {{255, 255, 255}, {128, 128, 128}, {255, 255, 255}, {0, 192, 0}, {192, 0, 0}, {0, 0, 192}};
    /** 16×16 の看板の、奥行きと左下（正面から見て）の x。重ならないように並べる。 */
    private static final int[][] BOARDS = {{48, 8}, {100, 48}, {180, -44}, {250, 138}};

    private FarCheck() {}

    static void run() {
        doing(() -> {
            MC.options.hideGui = true;
            MC.options.renderDistance().set(24);
            MC.options.broadcastOptions();
        });
        boards();
        fog();
        for (int[] b : BOARDS) command("fill %d -60 %d %d -45 %d air".formatted(b[1] - 15, b[0], b[1], b[0]));
        doing(() -> {
            MC.options.renderDistance().set(12);
            MC.options.broadcastOptions();
        });
        until(() -> on(() -> ClientWebManager.sessions().isEmpty()), 5000);
        crowd();
        fading();
        doing(() -> {
            MC.options.hideGui = false;
            MC.options.renderDistance().set(8);
            MC.options.broadcastOptions();
        });
    }

    private static SessionContext session(String id) { return ClientWebManager.getSession(id); }

    private static boolean painted(String id) { return on(() -> session(id) != null && session(id).stats().repaints() > 0); }

    // ------------------------------------------------------------------ 大きい画面

    private static void boards() {
        for (int[] b : BOARDS) until(() -> on(() -> MC.level.getChunkSource().hasChunk(b[1] >> 4, b[0] >> 4) && MC.level.getChunkSource().hasChunk(b[1] - 15 >> 4, b[0] >> 4)), 20_000);
        for (int[] b : BOARDS) command("ef screen place %d -60 %d north 16 16 %s 96 64 far_%d".formatted(b[1], b[0], ScreensCheck.SWATCHES, b[0]));
        for (int[] b : BOARDS) say(until(() -> painted("far_" + b[0]), 3000), "%d ブロック先の 16×16 の画面の頁が映る", b[0]);
        sleep(1000);
        for (int turn : new int[] {0, -25}) {
            doing(() -> { MC.player.setYRot(turn); MC.player.yRotO = turn; });
            sleep(300);
            for (int[] b : BOARDS) look(b, turn == 0 ? "正面" : "斜め");
            shot("far-boards" + turn);
        }
        doing(() -> { MC.player.setYRot(0); MC.player.yRotO = 0; });
    }

    /** 画面の中の画素（色の境の 3 画素は除く）が、頁の色か。ブロックの面とちらつけば、1 画素でも違う色になる。5 枚続けて見る。 */
    private static void look(int[] board, String how) {
        int[] r = new int[3]; // 違う色の画素の数・見た画素の数・最大の差
        for (int shot = 0; shot < 5; shot++) {
            doing(() -> {
                try (NativeImage img = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
                    for (int i = 0; i < 6; i++) cell(img, board, i, r);
                }
            });
            CompatCheck.frames(7);
        }
        say(r[1] > 0 && r[0] == 0, "%s %d ブロック先: 違う色の画素 %d / %d（最大の差 %d）", how, board[0], r[0], r[1], r[2]);
    }

    /** 頁は 96×64 なので、面の中では幅 16・高さ 10.67（上下の真ん中）。その中の {@code i} 番目の色。 */
    private static void cell(NativeImage img, int[] board, int i, int[] r) {
        double cell = 16 / 3.0, left = board[1] + 1 - i % 3 * cell, top = -52 + cell - i / 3 * cell;
        Vector2d corner = project(img, left, top, board[0]), across = project(img, left - cell, top, board[0]), down = project(img, left, top - cell, board[0]);
        int nx = (int) corner.distance(across), ny = (int) corner.distance(down);
        for (int y = 3; y < ny - 3; y++) for (int x = 3; x < nx - 3; x++) {
            Vector2d at = project(img, left - (x + 0.5) / nx * cell, top - (y + 0.5) / ny * cell, board[0]);
            if (at.x < 0 || at.y < 0 || at.x >= img.getWidth() || at.y >= img.getHeight()) continue;
            int abgr = img.getPixelRGBA((int) at.x, (int) at.y), diff = 0;
            for (int c = 0; c < 3; c++) diff = Math.max(diff, Math.abs((abgr >> 8 * c & 255) - SWATCHES[i][c]));
            r[1]++;
            if (diff > 6) r[0]++;
            r[2] = Math.max(r[2], diff);
        }
    }

    /** 世界の点が映る画素。 */
    private static Vector2d project(NativeImage img, double x, double y, double z) {
        var camera = MC.gameRenderer.getMainCamera();
        var eye = camera.getPosition();
        Vector3f v = camera.rotation().conjugate(new Quaternionf()).transform(new Vector3f((float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z)));
        double f = img.getHeight() / 2.0 / Math.tan(Math.toRadians(MC.options.fov().get() / 2.0)) / -v.z;
        return new Vector2d(img.getWidth() / 2.0 + v.x * f, img.getHeight() / 2.0 - v.y * f);
    }

    /** 霧の中では、地形と同じに見えなくなる。 */
    private static void fog() {
        command("effect give @a minecraft:blindness 30 0 true");
        sleep(1500);
        int[] near = on(() -> { try (NativeImage img = Screenshot.takeScreenshot(MC.getMainRenderTarget())) { return CompatCheck.pixel(img, 7, -49, 48); } });
        shot("far-blind");
        say(near[0] + near[1] + near[2] < 30, "目がくらんでいる間は、48 ブロック先の画面も見えない（白い所が %d,%d,%d）", near[0], near[1], near[2]);
        command("effect clear @a");
        doing(() -> { MC.options.renderDistance().set(12); });
        sleep(2500);
        int[] edge = on(() -> { try (NativeImage img = Screenshot.takeScreenshot(MC.getMainRenderTarget())) { return CompatCheck.pixel(img, -52, -50.7, 180); } });
        shot("far-fog");
        say(edge[0] < 188 && edge[0] > 10, "描画距離の端（192 ブロック）に近い 180 ブロック先の画面は、霧に溶けかかる（赤い所が %d,%d,%d）", edge[0], edge[1], edge[2]);
    }

    // ------------------------------------------------------------------ 混み合った所

    private record Count(long logic, long repaints) {}

    private static Count count(String prefix) {
        List<SessionContext> all = on(() -> ClientWebManager.sessions().stream().filter(s -> s.sessionId().startsWith(prefix)).toList());
        return new Count(all.stream().mapToLong(s -> s.stats().logicFrames()).sum(), all.stream().mapToLong(s -> s.stats().repaints()).sum());
    }

    /** 目の前の動く画面 3 枚と、遠くの小さい動く画面。遠くは、小さく見えるほど動かさない。 */
    private static void crowd() {
        for (int i = 0; i < 3; i++) ScreensCheck.place(5 - 4 * i, -60, 9, ScreensCheck.MOVING, "1152 768", "far_near_" + i);
        for (int i = 0; i < 40; i++) command("ef screen place %d %d 45 north 1 1 %s 384 384 far_small_%d".formatted(20 - i % 20 * 2, -56 + i / 20 * 2, ScreensCheck.MOVING, i));
        for (int i = 0; i < 20; i++) command("ef screen place %d -52 100 north 1 1 %s 384 384 far_tiny_%d".formatted(20 - i * 2, ScreensCheck.MOVING, i));
        until(() -> painted("far_near_2") && painted("far_small_39"), 6000);
        sleep(4000);
        shot("far-crowd");
        String[] groups = {"far_near", "far_small", "far_tiny"};
        Count[] from = new Count[3];
        for (int g = 0; g < 3; g++) from[g] = count(groups[g]);
        long frames = CompatCheck.frameCount(), at = System.nanoTime();
        sleep(4000);
        double s = (System.nanoTime() - at) / 1e9;
        int[] sizes = {3, 40, 20};
        double[] logic = new double[3], paints = new double[3];
        for (int g = 0; g < 3; g++) {
            Count to = count(groups[g]);
            logic[g] = (to.logic - from[g].logic) / s;
            paints[g] = (to.repaints - from[g].repaints) / s;
        }
        String[] names = {"目の前の画面 3 枚", "45 ブロック先の 1×1 が 40 枚", "100 ブロック先の 1×1 が 20 枚"};
        for (int g = 0; g < 3; g++) CompatCheck.note("%s: 1 枚あたり 論理 %.1f 回/秒、描き直し %.1f 回/秒（合わせて 論理 %.0f、描き直し %.0f）",
                names[g], logic[g] / sizes[g], paints[g] / sizes[g], logic[g], paints[g]);
        CompatCheck.note("%.0f fps、開いている頁 %d 枚", (CompatCheck.frameCount() - frames) / s, on(() -> ClientWebManager.sessions().size()));
        say(paints[0] / 3 > 24, "目の前の画面は、遠くに小さい画面が多くても待たされない（%.1f 回/秒）", paints[0] / 3);
        say(logic[1] / 40 < 8, "小さく映る画面は、論理も描き直しも減らす（論理 %.1f 回/秒）", logic[1] / 40);
        say(logic[2] < 1 && paints[2] == 0, "見分けられない画面の頁は動かない（論理 %.1f 回/秒）", logic[2]);
        command("fill -20 -60 9 20 -58 9 air", "fill -20 -60 45 20 -50 45 air", "fill -20 -60 100 20 -50 100 air");
        until(() -> on(() -> ClientWebManager.sessions().isEmpty()), 10_000);
    }

    // ------------------------------------------------------------------ 小さい画面

    /** 1×1 の画面から離れていくと、急に切り替わらず、だんだん見えなくなる。視野角を狭めて（望遠鏡）見れば、また見える。 */
    private static void fading() {
        command("ef screen place 0 -59 60 north 1 1 " + ScreensCheck.SWATCHES + " 96 96 far_fade");
        double[] at = {20, 44, 49, 54, 59, 64, 69, 74, 90};
        double before = Double.NaN, step = 0;
        StringBuilder seen = new StringBuilder();
        double first = 0, last = 0;
        for (double d : at) {
            command("tp @a 0.5 -60 %.1f 0 0".formatted(60 - d));
            until(() -> painted("far_fade"), d == 20 ? 5000 : 0);
            sleep(700);
            double light = on(() -> lightOf(0.5, -58.5, 60, d));
            seen.append(" %.0f:%.0f".formatted(d, light));
            if (!Double.isNaN(before)) step = Math.max(step, before - light);
            if (d == 20) first = light;
            before = last = light;
        }
        say(first > 90 && last < 12, "近ければ頁の明るさ、遠ければ消した画面の明るさ（%.0f と %.0f）", first, last);
        say(step < 0.45 * (first - last), "その間で、急に切り替わらない（距離:明るさ%s）", seen);
        shot("far-gone");
        int fov = on(() -> MC.options.fov().get());
        doing(() -> MC.options.fov().set(30));
        sleep(3000);
        double zoomed = on(() -> lightOf(0.5, -58.5, 60, 90));
        shot("far-zoomed");
        say(zoomed > 0.8 * first, "90 ブロック先でも、視野を狭めて大きく見れば映る（明るさ %.0f）", zoomed);
        doing(() -> MC.options.fov().set(fov));
        command("fill 0 -59 60 0 -59 60 air", "tp @a 0.5 -60 0.5 0 0");
        until(() -> on(() -> ClientWebManager.sessions().isEmpty()), 5000);
    }

    /** 1×1 の画面の真ん中 6 割の、平均の明るさ。 */
    private static double lightOf(double x, double y, double z, double distance) {
        try (NativeImage img = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
            var eye = MC.gameRenderer.getMainCamera().getPosition();
            double f = img.getHeight() / 2.0 / Math.tan(Math.toRadians(MC.options.fov().get() / 2.0)) / (z - eye.z);
            double cx = img.getWidth() / 2.0 + (eye.x - x) * f, cy = img.getHeight() / 2.0 + (eye.y - y) * f;
            long sum = 0, n = 0;
            for (int py = (int) Math.round(cy - 0.3 * f); py <= cy + 0.3 * f; py++) for (int px = (int) Math.round(cx - 0.3 * f); px <= cx + 0.3 * f; px++) {
                int abgr = img.getPixelRGBA(px, py);
                sum += (abgr & 255) + (abgr >> 8 & 255) + (abgr >> 16 & 255);
                n += 3;
            }
            return n == 0 ? 0 : sum / (double) n;
        }
    }
}
