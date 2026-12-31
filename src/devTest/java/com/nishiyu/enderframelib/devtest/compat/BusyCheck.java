package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.web.Window;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Minecraft;

/**
 * 重いワールドの画面があるとき、開いた画面と HUD の仕事が待つ時間の実機の確認（{@code -Dcompat.check=busy}。EF3-10）。重い画面は、1 フレームに
 * 50 ms かかる {@code requestAnimationFrame} を続けるページ。
 */
final class BusyCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String MOVING = "enderframelib:devtest_perf_moving", SWATCHES = "enderframelib:devtest_swatches";
    private static final int HEAVY_MS = 50, SPAN = 4000;

    private BusyCheck() {}

    static void run() {
        command("tp @a 0.5 -60 0.5 0 0", "kill @e[type=!player]");
        ClientSession hud = on(() -> EnderFrameClientAPI.get().hud(Ui.html("<p style='color:#fff'>hud</p>").session("busy_hud")));
        ClientSession gui = on(() -> EnderFrameClientAPI.get().open(Ui.html("<p style='color:#fff'>gui</p>").session("busy_gui")));
        until(() -> on(() -> MC.screen != null && session("busy_gui").stats().repaints() > 0), 5000);
        AtomicInteger frames = new AtomicInteger();
        gui.post(() -> again(session("busy_gui").view().window(), frames, 0));
        sleep(500);

        waits("ワールドの画面なし", frames, true);
        for (int i = 0; i < 4; i++) place(4 - 4 * (i % 2), -60 + 3 * (i / 2), 8, MOVING, "1152 768", "busy_m" + i);
        shown(6);
        waits("動く画面 4 枚", frames, true);
        command("fill -10 -60 8 10 -50 8 air");
        until(() -> on(() -> ClientWebManager.sessions().size()) == 2, 10_000);

        AtomicInteger heavy = new AtomicInteger();
        for (int i = 0; i < 2; i++) place(4 - 4 * i, -60, 8, SWATCHES, "96 64", "busy_h" + i);
        shown(4);
        for (int i = 0; i < 2; i++) {
            SessionContext s = session("busy_h" + i);
            doing(() -> s.post(() -> again(s.view().window(), heavy, HEAVY_MS)));
        }
        sleep(500);
        heavy.set(0);
        waits("1 フレーム 50 ms の画面 2 枚", frames, false);
        say(heavy.get() >= 0.7 * 2 * SPAN / HEAVY_MS, "重い画面も、前と同じだけ進む（2 枚で %.1f 回/秒）", heavy.get() * 1000.0 / SPAN);
        long from = System.nanoTime();
        ClientSession late = on(() -> EnderFrameClientAPI.get().open(Ui.html("<p style='color:#fff'>late</p>").session("busy_late")));
        boolean opened = until(() -> on(() -> session("busy_late").stats().repaints() > 0), 3000);
        say(opened && System.nanoTime() - from < 500_000_000L, "重い画面があっても、新しい画面が開く（%.0f ms）", (System.nanoTime() - from) / 1e6);
        doing(() -> MC.screen.onClose());
        doing(late::close);
        command("fill -10 -60 8 10 -50 8 air");
        until(() -> on(() -> ClientWebManager.sessions().size()) == 2, 10_000);
        doing(() -> {
            if (MC.screen != null) MC.screen.onClose();
        });
        doing(gui::close);
        doing(hud::close);
    }

    /** 50 ms ごとに仕事を 1 つ入れ、始まるまでの時間を集める。開いた画面の {@code requestAnimationFrame} の回数も見る。 */
    private static void waits(String when, AtomicInteger frames, boolean light) {
        List<Double> gui = new CopyOnWriteArrayList<>(), hud = new CopyOnWriteArrayList<>();
        SessionContext g = session("busy_gui"), h = session("busy_hud");
        frames.set(0);
        int asked = SPAN / 50;
        for (int i = 0; i < asked; i++) {
            long at = System.nanoTime();
            g.post(() -> gui.add((System.nanoTime() - at) / 1e6));
            h.post(() -> hud.add((System.nanoTime() - at) / 1e6));
            sleep(50);
        }
        double rate = frames.get() * 1000.0 / SPAN;
        int fps = on(MC::getFps);
        double worst = Math.max(worst(gui, asked), worst(hud, asked));
        say(worst < (light ? 20 : 25), "%s: 仕事が待つ時間 画面 %s、HUD %s", when, summary(gui, asked), summary(hud, asked));
        say(rate > 0.7 * fps, "%s: 開いた画面のフレーム %.0f 回/秒（%d fps）", when, rate, fps);
    }

    /** 95 パーセンタイル（動かなかった仕事があれば無限）。 */
    private static double worst(List<Double> all, int asked) {
        return all.size() < 0.95 * asked ? Double.POSITIVE_INFINITY : at(all, 0.95);
    }

    private static double at(List<Double> all, double share) {
        List<Double> sorted = all.stream().sorted().toList();
        return sorted.isEmpty() ? Double.NaN : sorted.get((int) Math.min(sorted.size() - 1, share * sorted.size()));
    }

    private static String summary(List<Double> all, int asked) {
        return "中央 %.2f・95%% %.1f・最長 %.1f ms（%d/%d 動いた）".formatted(at(all, 0.5), at(all, 0.95), at(all, 1), all.size(), asked);
    }

    private static void again(Window w, AtomicInteger calls, int ms) {
        w.requestAnimationFrame(t -> {
            calls.incrementAndGet();
            for (long end = System.nanoTime() + ms * 1_000_000L; System.nanoTime() < end; ) Thread.onSpinWait();
            again(w, calls, ms);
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
}
