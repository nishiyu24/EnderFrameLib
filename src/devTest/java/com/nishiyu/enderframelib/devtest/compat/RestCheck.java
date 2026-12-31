package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.pixel;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.web.HTMLMediaElement;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;

/** 要らないページの論理のフレームを動かさないことの実機の確認（{@code -Dcompat.check=resting}。EF3-1）。 */
final class RestCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String MOVING = "enderframelib:devtest_perf_moving", STILL = "enderframelib:devtest_perf_still", SWATCHES = "enderframelib:devtest_swatches";
    private static final int[] PAINTED = {10, 20, 240};

    private RestCheck() {}

    static void run() {
        command("tp @a 0.5 -60 0.5 0 0", "kill @e[type=!player]");
        doing(() -> showHud(false));
        world();
        video();
        doing(() -> showHud(true));
        hud();
        screen();
    }

    private static void world() {
        for (int i = 0; i < 12; i++) place(7 - 4 * (i % 4), -60 + 3 * (i / 4), 12, STILL, "1152 768", "rest_s" + (char) ('a' + i));
        shown(12);
        say(logicPerSecond("rest_s", 2000) < 1, "見えている止まった画面 12 枚は動かさない（合計 %.1f 回/秒）", rate);
        place(1, -60, 6, MOVING, "1152 768", "rest_moving");
        place(-3, -60, 6, SWATCHES, "96 64", "rest_value");
        shown(14);
        logicPerSecond("rest_moving", 2000);
        say(rate > 24 && rate < 40, "動く画面は、描き直す間隔で動かす（%.1f 回/秒、%d fps）", rate, on(MC::getFps));

        AtomicInteger ticks = new AtomicInteger();
        page("rest_value", s -> s.view().window().setInterval(ticks::incrementAndGet, 100));
        turn(180);
        sleep(1500);
        say(on(() -> hidden("rest_moving") && hidden("rest_value")), "背を向けて 1 秒で、ページは隠れたと知る（document.hidden）");
        ticks.set(0);
        double all = logicPerSecond("rest_", 3000);
        int fired = ticks.get();
        say(logicPerSecond("rest_s", 1000) == 0 && logicPerSecond("rest_moving", 1000) == 0, "背を向けた画面は、止まった画面も動く画面も 0 回");
        say(all < 2 && fired >= 2 && fired <= 4, "見えないページのタイマー（100 ms ごと）は 1 秒に 1 度（3 秒で %d 回。全ての画面で %.1f 回/秒）", fired, all);

        // 見えない間に値が変わり、振り向く: 新しい絵が出るまでのフレームの数
        page("rest_value", s -> {
            s.dom().getBody().setAttribute("style", "display:block;background:rgb(10,20,240)");
            s.dom().getBody().setInnerHTML("");
        });
        sleep(300);
        turn(0);
        int stale = -1, fresh = -1;
        for (int i = 0; i < 40 && fresh < 0; i++) {
            frames(1);
            int[] got = on(() -> {
                try (NativeImage img = Picture.take()) {
                    return pixel(img, -3.5, -59.5, 6);
                }
            });
            if (near(got, PAINTED, 6)) fresh = i;
            else if (stale < 0 && near(got, new int[] {192, 0, 0}, 6)) stale = i;
        }
        say(fresh >= 0 && (stale < 0 || fresh - stale <= 4), "振り向くと、見えない間に変わった値が出る（前の絵が見えたのは %d フレーム）", stale < 0 ? 0 : fresh - stale);
        sleep(300);
        say(on(() -> !hidden("rest_moving")) && logicPerSecond("rest_moving", 1000) > 24, "動く画面も、また動く（%.1f 回/秒）", rate);
        cleared();
    }

    private static void video() {
        place(1, -60, 6, SWATCHES, "96 64", "rest_video");
        shown(1);
        page("rest_video", s -> s.dom().getBody().setInnerHTML(
                "<video id=v src='enderframelib:media/h264_aac.mp4' autoplay loop style='width:96px;height:64px'></video>"));
        until(() -> position() > 0.2, 5000);
        turn(180);
        sleep(1500);
        double from = position(), least = Double.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            sleep(400);
            double at = position();
            least = Math.min(least, Math.abs(at - from));
            from = at;
        }
        say(on(() -> hidden("rest_video")) && least > 0.2, "見えない画面の動画の音は、進み続ける（0.4 秒ごとに見て、最も小さい進みは %.2f 秒）", least);
        turn(0);
        cleared();
    }

    /** 動画の今の位置（秒。描く側が覚えている再生の位置）。 */
    private static double position() {
        return on(() -> session("rest_video").answer(() -> session("rest_video").element("v") instanceof HTMLMediaElement v ? v.getCurrentTime() : -1.0, () -> -1.0));
    }

    private static void hud() {
        AtomicInteger ticks = new AtomicInteger();
        ClientSession hud = on(() -> EnderFrameClientAPI.get().hud(Ui.html("<p id=n style='color:#fff'>0</p>").session("rest_hud")));
        shown(1);
        say(logicPerSecond("rest_hud", 1500) < 1, "止まった HUD は動かさない（%.1f 回/秒）", rate);
        hud.setInterval(ticks::incrementAndGet, 100);
        ticks.set(0);
        sleep(1000);
        say(ticks.get() >= 8 && ticks.get() <= 11, "見えている HUD のタイマーは、期限どおり動く（1 秒で %d 回）", ticks.get());
        doing(() -> showHud(false));
        sleep(1500);
        ticks.set(0);
        sleep(2000);
        say(ticks.get() <= 3, "F1 で隠した HUD のタイマーは 1 秒に 1 度（2 秒で %d 回）", ticks.get());
        hud.setRunsWhenHidden(true);
        sleep(300);
        ticks.set(0);
        sleep(1000);
        say(ticks.get() >= 7, "見えなくても動かすと決めたら、期限どおり動く（1 秒で %d 回）", ticks.get());
        doing(() -> showHud(true));
        doing(hud::close);
    }

    private static void screen() {
        ClientSession page = on(() -> EnderFrameClientAPI.get().open(Ui.html(
                "<style>button:hover{background:#0c0}</style><button id=b style='width:100%;height:200px'>b</button><input id=i>").session("rest_screen")));
        until(() -> on(() -> MC.screen != null && session("rest_screen").stats().repaints() > 0), 5000);
        sleep(500);
        say(logicPerSecond("rest_screen", 1500) < 1, "開いた画面も、触らず止まっていれば動かさない（%.1f 回/秒）", rate);
        double[] fired = {0};
        page.post(() -> page.document().getElementById("b").addEventListener("click", e -> page.setTimeout(() -> fired[0] = System.nanoTime() / 1e6, 400)));
        sleep(3000);
        double from = System.nanoTime() / 1e6;
        doing(() -> {
            session("rest_screen").input().press(50, 50, 0);
            session("rest_screen").input().release(50, 50, 0);
        });
        sleep(800);
        say(fired[0] - from > 380 && fired[0] - from < 480, "3 秒休んだ画面で登録した 400 ms のタイマーは、早くも遅くもない（%.0f ms）", fired[0] - from);
        doing(() -> MC.screen.onClose());
        doing(page::close);
    }

    // ---- ツール

    /** 最後の {@link #logicPerSecond} の答え。 */
    private static double rate;

    /** 名前が {@code prefix} で始まるページの、論理のフレームの合計（回/秒）。 */
    private static double logicPerSecond(String prefix, long ms) {
        long before = on(() -> logic(prefix)), from = System.nanoTime();
        sleep(ms);
        long after = on(() -> logic(prefix));
        return rate = (after - before) / ((System.nanoTime() - from) / 1e9);
    }

    private static long logic(String prefix) {
        return ClientWebManager.sessions().stream().filter(s -> s.sessionId().startsWith(prefix)).mapToLong(s -> s.stats().logicFrames()).sum();
    }

    private static void turn(float yaw) {
        doing(() -> {
            MC.player.setYRot(yaw);
            MC.player.yRotO = yaw;
            MC.player.setYHeadRot(yaw);
        });
    }

    private static boolean hidden(String id) { return session(id).answer(() -> session(id).dom().isHidden(), () -> false); }

    private static void page(String id, Consumer<SessionContext> change) {
        doing(() -> {
            SessionContext s = session(id);
            s.post(() -> change.accept(s));
        });
    }

    private static SessionContext session(String id) { return ClientWebManager.getSession(id); }

    private static void place(int x, int y, int z, String page, String size, String id) {
        command("ef dev place %d %d %d north 3 2 %s %s %s".formatted(x, y, z, page, size, id));
    }

    private static void shown(int count) {
        until(() -> on(() -> ClientWebManager.sessions().stream().filter(s -> s.stats().repaints() > 0).count()) == count, 20_000);
        sleep(1000);
    }

    private static void cleared() {
        command("fill -12 -60 6 12 -48 6 air", "fill -12 -60 12 12 -48 12 air");
        until(() -> on(() -> ClientWebManager.sessions().isEmpty()), 10_000);
    }
}
