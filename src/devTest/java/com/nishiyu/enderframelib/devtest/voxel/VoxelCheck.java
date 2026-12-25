package com.nishiyu.enderframelib.devtest.voxel;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.HostStageTimes.Stage;
import com.nishiyu.enderframelib.client.InGameProfiler;
import java.io.File;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.lwjgl.glfw.GLFW;

/**
 * P6e の Minecraft の中の計測（開発の起動だけ。{@code -Denderframe.voxel=<回数>} で始まる）: ワールドに入ったら {@link VoxelScreen} を開き、
 * {@link VoxelReplay} を 60 Hz の実時間で再生する。3D のある回と無い回を交互に回し、描画スレッドで UI が使った時間（MOD の
 * {@link Stage#HOST_UI_FRAME}）と、フレームの間隔をログへ出してゲームを閉じる。最初の 1 組は暖機で、絵を {@code run/screenshots} に残す。
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
final class VoxelCheck {
    private static final int ROUNDS = Integer.getInteger("enderframe.voxel", 0), RADIUS = 8, HZ = Integer.getInteger("enderframe.voxel.hz", 144);
    private static final String[] PHASES = {"読み込み", "歩く・壊す・置く", "持ち物", "メニュー", "看板", "また歩く"};
    private static final int[] FROM = {0, 60, VoxelReplay.BAG, VoxelReplay.MENU, VoxelReplay.SIGN, VoxelReplay.AGAIN, VoxelReplay.FRAMES};
    private static final int[] SHOTS = {300, VoxelReplay.BAG + 40, VoxelReplay.MENU + 40, VoxelReplay.AGAIN - 20};

    private static final Times[] WITH = times(), WITHOUT = times();
    private static ExecutorService builders;
    private static VoxelScreen screen;
    private static VoxelReplay replay;
    private static int round, step, shot, settle;
    private static long started, lastFrame, lastUi;

    private VoxelCheck() {}

    /** 1 つの段の値（ns）。 */
    private static final class Times {
        private long[] ui = new long[1 << 16], frame = new long[1 << 16];
        private int n;

        void add(long uiNs, long frameNs) {
            if (n == ui.length) return;
            ui[n] = uiNs;
            frame[n++] = frameNs;
        }

        static String row(long[] v, int n) {
            long[] s = Arrays.copyOf(v, n);
            Arrays.sort(s);
            if (n == 0) return "-";
            return String.format(Locale.ROOT, "p50 %7.3f  p95 %7.3f  p99 %7.3f  max %7.3f", s[n / 2] / 1e6, s[n * 95 / 100] / 1e6, s[n * 99 / 100] / 1e6, s[n - 1] / 1e6);
        }
    }

    private static Times[] times() {
        Times[] t = new Times[PHASES.length];
        for (int i = 0; i < t.length; i++) t[i] = new Times();
        return t;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onFrame(RenderFrameEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (ROUNDS == 0 || mc.level == null || mc.player == null || mc.getOverlay() != null) return;
        if (settle++ < 600) { // ワールドの読み込みが落ち着くまで待つ
            if (settle == 1) {
                InGameProfiler.PROFILER.enable(true);
                mc.options.enableVsync().set(false);
                mc.getWindow().setFramerateLimit(HZ);
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(1280, 720); // 手元の計測器と同じ大きさ
                builders = Executors.newFixedThreadPool(2, r -> {
                    Thread t = new Thread(r, "voxel-chunks");
                    t.setDaemon(true);
                    return t;
                });
            }
            return;
        }
        long now = System.nanoTime();
        if (screen == null) {
            if (round == 2 * (ROUNDS + 1)) {
                report();
                mc.stop();
                return;
            }
            if (mc.getWindow().getWidth() != 1280 || mc.getWindow().getHeight() != 720) { // 途中で広げられたら、戻してから次の回を測る
                GLFW.glfwRestoreWindow(mc.getWindow().getWindow());
                mc.getWindow().setWindowed(1280, 720);
                settle = 480;
                return;
            }
            screen = new VoxelScreen(builders, round % 2 == 0 ? RADIUS : -1);
            mc.setScreen(screen);
            replay = null;
            return;
        }
        if (!screen.ready()) return;
        long ui = InGameProfiler.PROFILER.totalNanos(Stage.HOST_UI_FRAME);
        if (replay == null) {
            replay = new VoxelReplay(screen.pageWidth(), screen.pageHeight());
            EnderFrameLib.LOGGER.info("[voxel] round {} page {}x{} window {}x{}", round, screen.pageWidth(), screen.pageHeight(), mc.getWindow().getWidth(), mc.getWindow().getHeight());
            step = shot = 0;
            started = now;
        } else if (round >= 2) {
            int phase = 0;
            while (step >= FROM[phase + 1] && phase < PHASES.length - 1) phase++;
            (round % 2 == 0 ? WITH : WITHOUT)[phase].add(ui - lastUi, now - lastFrame);
        }
        lastUi = ui;
        lastFrame = now;
        for (long due = (now - started) * 60 / 1_000_000_000L; step <= due && step < VoxelReplay.FRAMES; step++) replay.at(step, screen::input);
        if (round < 2 && shot < SHOTS.length && step > SHOTS[shot]) {
            Screenshot.grab(new File("."), "voxel-" + (round == 0 ? "3d-" : "ui-") + shot++ + ".png", mc.getMainRenderTarget(), m -> EnderFrameLib.LOGGER.info("[voxel] {}", m.getString()));
        }
        if (step == VoxelReplay.FRAMES) {
            VoxelScreen done = screen;
            var session = com.nishiyu.enderframelib.client.ClientWebManager.getSession(done.getWebSessionId());
            int r = round;
            session.post(() -> EnderFrameLib.LOGGER.info("[voxel] round {} commits {} chunks {} pending {} sign '{}'", r, done.game().commits(), done.game().chunks(),
                    done.game().pendingChunks(), session.view().window().getDocument().getElementById("signSaid").getTextContent()));
            step++;
        } else if (step > VoxelReplay.FRAMES && step++ > VoxelReplay.FRAMES + 30) {
            mc.setScreen(null);
            screen = null;
            round++;
        }
    }

    private static void report() {
        StringBuilder s = new StringBuilder("[voxel] 結果（ms、" + ROUNDS + " 回ずつ、上限 " + HZ + " fps）\n");
        for (int p = 0; p < PHASES.length; p++) {
            s.append('[').append(PHASES[p]).append("]\n");
            for (int k = 0; k < 2; k++) {
                Times t = (k == 0 ? WITH : WITHOUT)[p];
                s.append(k == 0 ? "  3D あり" : "  3D なし").append(" UI       ").append(Times.row(t.ui, t.n)).append("  (").append(t.n).append(")\n");
                s.append(k == 0 ? "  3D あり" : "  3D なし").append(" フレーム ").append(Times.row(t.frame, t.n)).append('\n');
            }
        }
        EnderFrameLib.LOGGER.info("{}", s);
    }
}
