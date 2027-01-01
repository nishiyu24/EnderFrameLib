package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.pixel;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.RepaintTurns;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * ワールドに置いた画面の描き直しと細かさの実機の確認（{@code -Dcompat.check=screens}。EF3-2）: 1 フレームの枚数・順番・小さく映るときの回数・寄ったときの
 * 細かさと、回して置いた構造物の画面の向き（EF2-22）。{@code sharpness} は、同じページを決まった距離から撮るだけ（{@code -Dcompat.set=worldSharpness=1x} と {@code 2x} の起動で撮り比べる）。
 */
final class ScreensCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    static final String MOVING = "enderframelib:devtest_perf_moving", STILL = "enderframelib:devtest_perf_still", SWATCHES = "enderframelib:devtest_swatches";
    /** サンプルのページの中央（左下が緑・中下が赤）。ページを塗り替えた後の色。 */
    private static final int[] RED = {192, 0, 0}, PAINTED = {10, 20, 240};

    private ScreensCheck() {}

    static void run() {
        command("tp @a 0.5 -60 0.5 0 0", "kill @e[type=!player]");
        doing(() -> showHud(false));
        many();
        alone();
        nearer();
        video();
        turned();
        doing(() -> showHud(true));
    }

    static void place(int x, int y, int z, String page, String size, String id) {
        command("ef dev place %d %d %d north 3 2 %s %s %s".formatted(x, y, z, page, size, id));
    }

    static boolean shown(int count) {
        boolean all = until(() -> on(() -> ClientWebManager.sessions().stream().filter(s -> s.stats().repaints() > 0).count()) == count, 20_000);
        sleep(1000);
        return all;
    }

    /** スクリプトが画面を置く奥行き（z = 3・5・12・48）を空にする。 */
    static void cleared() {
        command("fill -12 -60 3 12 -48 3 air", "fill -12 -60 5 12 -48 5 air", "fill -12 -60 12 12 -48 12 air", "fill -12 -60 48 12 -48 48 air");
        until(() -> on(() -> ClientWebManager.sessions().isEmpty()), 10_000);
    }

    private record Count(Map<String, Long> repaints, long frame, long at) {
        static Count now() {
            Map<String, Long> all = new TreeMap<>();
            for (SessionContext s : ClientWebManager.sessions()) all.put(s.sessionId(), s.stats().repaints());
            return new Count(all, CompatCheck.frameCount(), System.nanoTime());
        }
    }

    /** {@code ms} の間の、ページごとの描き直しの回数（回/秒）と、1 フレームあたりの枚数（{@code ""}）。 */
    static Map<String, Double> rates(long ms) {
        Count from = on(Count::now);
        sleep(ms);
        Count to = on(Count::now);
        Map<String, Double> out = new TreeMap<>();
        double seconds = (to.at - from.at) / 1e9;
        long all = 0;
        for (var e : to.repaints.entrySet()) {
            long n = e.getValue() - from.repaints.getOrDefault(e.getKey(), 0L);
            all += n;
            out.put(e.getKey(), n / seconds);
        }
        out.put("", all / (double) (to.frame - from.frame));
        return out;
    }

    /** 動く画面 12 枚と止まった画面 1 枚: 枚数を抑え、どれも同じだけ進む。照準を当てた画面は待たない。 */
    private static void many() {
        for (int i = 0; i < 12; i++) place(7 - 4 * (i % 4), -60 + 3 * (i / 4), 12, MOVING, "1152 768", "screens_m" + (char) ('a' + i));
        say(shown(12), "動く画面 12 枚が全て映る");
        shot("screens-many");
        Map<String, Double> r = rates(3000);
        double perFrame = r.remove(""), least = r.values().stream().mapToDouble(d -> d).min().orElse(0), most = r.values().stream().mapToDouble(d -> d).max().orElse(0);
        say(perFrame <= RepaintTurns.PER_FRAME + 0.05, "1 フレームに描き直すのは %d 枚まで（平均 %.2f 枚）", RepaintTurns.PER_FRAME, perFrame);
        say(least > 0.8 * most, "どの画面も同じだけ進む（%.1f〜%.1f 回/秒、%d fps）", least, most, on(MC::getFps));

        place(1, -60, 5, SWATCHES, "96 64", "screens_still");
        say(shown(13), "動く画面が並んで待っていても、止まった画面が映る");
        sleep(500);
        long repaints = on(() -> session("screens_still").stats().repaints());
        doing(() -> { // ページの値が変わったのと同じ
            SessionContext s = session("screens_still");
            s.onLogic(() -> s.dom().getBody().setAttribute("style", "display:block;background:rgb(10,20,240)"));
            s.onLogic(() -> s.dom().getBody().setInnerHTML(""));
        });
        long from = System.nanoTime();
        say(until(() -> on(() -> session("screens_still").stats().repaints()) > repaints, 2000), "待つ画面があっても、変わった値がすぐ映る（%.0f ms）", (System.nanoTime() - from) / 1e6);
        frames(30);
        seen("止まった画面の新しい色", 0.5, -59.5, 5, PAINTED);
        command("fill -12 -60 5 12 -48 5 air");

        place(1, -60, 3, MOVING, "1152 768", "screens_aim"); // 照準（目の高さ）が当たる
        say(shown(13), "照準の先の画面が映る");
        r = rates(2000);
        double aimed = r.remove("screens_aim");
        say(aimed > 24, "照準の当たった画面は待たせない（%.1f 回/秒。ほかは %.1f〜%.1f）", aimed, r.values().stream().filter(d -> d > 3).mapToDouble(d -> d).min().orElse(0),
                r.values().stream().mapToDouble(d -> d).max().orElse(0));
        cleared();
    }

    /** 1 枚だけのときの回数: 近ければ約 30 回/秒、小さく映れば約 15 回/秒。 */
    private static void alone() {
        place(1, -60, 12, MOVING, "1152 768", "screens_near");
        shown(1);
        double close = rates(2000).get("screens_near");
        cleared();
        place(1, -60, 48, MOVING, "1152 768", "screens_far");
        shown(1);
        double far = rates(2000).get("screens_far");
        say(close > 24 && close < 34, "近くの動く画面は約 30 回/秒（%.1f）", close);
        say(far > 11 && far < 17, "小さく映る画面は約 15 回/秒（%.1f）", far);
        cleared();
    }

    /** 細かいページは 1 倍で作り、作り直さない。寄ったら、消えずに 2 倍になり、離れても行き来しない。 */
    private static void nearer() {
        place(1, -60, 12, STILL, "1152 768", "screens_dense");
        place(5, -60, 12, SWATCHES, "96 64", "screens_plain");
        shown(2);
        say(density("screens_dense") == 1f && density("screens_plain") == 2f, "2 ブロックから見て足りるページだけ 1 倍（%.1f 倍と %.1f 倍）", density("screens_dense"), density("screens_plain"));
        say(on(() -> session("screens_dense").stats().rebuilds()) == 0, "描画器を作り直さない");
        command("tp @a 0.5 -60 11.2 0 0");
        boolean blank = false, finer = false;
        for (long end = System.currentTimeMillis() + 3000; System.currentTimeMillis() < end && !finer; ) {
            blank |= on(() -> {
                try (NativeImage img = Picture.take()) {
                    return light(CompatCheck.average(img, img.getWidth() / 2, img.getHeight() / 2)) > 200 || light(CompatCheck.average(img, 40, 40)) > 200; // 空の色
                }
            });
            finer = density("screens_dense") == 2f;
        }
        say(finer, "間近に寄ると 2 倍になる");
        say(!blank, "替わる間も、ページが消えない");
        shot("screens-near");
        command("tp @a 0.5 -60 0.5 0 0");
        sleep(2500);
        say(density("screens_dense") == 2f, "離れても、作り直さない（%.1f 倍）", density("screens_dense"));
        seen("離れた後のサンプルの色", 4.5, -59.5, 12, RED);
        cleared();
    }

    /** 動画のページは、小さく映っても回数を減らさない。 */
    private static void video() {
        place(1, -60, 48, SWATCHES, "96 64", "screens_video");
        shown(1);
        doing(() -> {
            SessionContext s = session("screens_video");
            s.onLogic(() -> s.dom().getBody().setInnerHTML("<video src='enderframelib:media/h264_aac.mp4' autoplay loop muted style='width:96px;height:64px'></video>"));
        });
        say(until(() -> on(() -> session("screens_video").frame().video()), 5000), "ページに動画があると分かる");
        sleep(1500);
        double rate = rates(2000).get("screens_video");
        say(rate > 18, "小さく映る動画も、減らさない（%.1f 回/秒）", rate);
        cleared();
    }

    /** 構造物を反転して・回して置いた画面が、正しい向きで、左右も逆にならずに映る（EF2-22）。元の画面は後ろに置く。 */
    private static void turned() {
        command("ef dev place -3 -60 -10 south 3 2 " + SWATCHES + " 96 64 screens_mirrored", "ef dev place 4 -60 -8 east 3 2 " + SWATCHES + " 96 64 screens_turned");
        MinecraftServer server = MC.getSingleplayerServer();
        server.submit(() -> {
            copy(server.overworld(), new BlockPos(-3, -60, -10), new BlockPos(3, 2, 1), Mirror.LEFT_RIGHT, Rotation.NONE, new BlockPos(-3, -60, 12));
            copy(server.overworld(), new BlockPos(4, -60, -10), new BlockPos(1, 2, 3), Mirror.NONE, Rotation.COUNTERCLOCKWISE_90, new BlockPos(2, -60, 12));
        }).join();
        say(shown(2), "反転した画面と、回した画面が映る");
        shot("screens-turned");
        int[][] colors = {{0, 192, 0}, RED, {0, 0, 192}}; // 下の段の、左から
        for (int i = 0; i < 3; i++) {
            seen("反転した画面の下の段、左から " + (i + 1) + " 番目の色", -0.5 - i, -59.5, 12, colors[i]);
            seen("回した画面の下の段、左から " + (i + 1) + " 番目の色", 4.5 - i, -59.5, 12, colors[i]);
        }
        command("fill -3 -60 -10 4 -59 -8 air");
        cleared();
    }

    private static void copy(ServerLevel level, BlockPos from, BlockPos size, Mirror mirror, Rotation rotation, BlockPos to) {
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, from, size, false, null);
        BlockPos at = template.getZeroPositionWithTransform(to, mirror, rotation);
        template.placeInWorld(level, at, at, new StructurePlaceSettings().setMirror(mirror).setRotation(rotation), level.getRandom(), 2);
    }

    /** 決まった距離から撮る（{@code compat/sharpness-<細かさ>-<距離>.png}）。 */
    static void sharpness() {
        doing(() -> showHud(false));
        for (int at : new int[] {2, 3, 8, 16, 32, 48}) {
            command("tp @a 0.5 -60 0.5 0 0");
            place(1, -60, at, STILL, "1152 768", "screens_sharp");
            shown(1);
            shot("sharpness-%.0f-%d".formatted(density("screens_sharp"), at));
            command("fill -2 -60 %d 2 -58 %d air".formatted(at, at));
            until(() -> on(() -> ClientWebManager.sessions().isEmpty()), 10_000);
        }
        doing(() -> showHud(true));
    }

    private static SessionContext session(String id) { return ClientWebManager.getSession(id); }

    static float density(String id) { return on(() -> session(id).stats().density()); }

    private static int light(int[] c) { return (c[0] + c[1] + c[2]) / 3; }

    private static void seen(String what, double x, double y, double z, int[] want) {
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] got = pixel(img, x, y, z);
                say(near(got, want, 6), "%s（%s）", what, Arrays.toString(got));
            }
        });
    }
}
