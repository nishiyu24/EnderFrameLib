package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.HostStageTimes.Stage;
import io.github.bulixengine.host.View;
import io.github.bulixengine.inspect.Inspector;
import io.github.bulixengine.inspect.StageTime;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * ゲーム内のフレーム時間を取るための入口（クライアントコマンド {@code /enderframe_profile}）。Minecraft の側の段は MOD の
 * {@link HostStageTimes}、エンジンの段は MOD のビュー（{@link ClientViews}）ごとの公開の {@link Inspector} から読み、段の名前で足して
 * 1 つの表にする（M6f-7F。以前はエンジンの内部の計測器を全ての面で分け合った）。
 *
 * <ul>
 *   <li>{@code start}: 集計を消して計測を始める。</li>
 *   <li>{@code report}: 現在の表をチャットとログに出す。</li>
 *   <li>{@code stop}: 計測を止めて表を出す。</li>
 *   <li>{@code reset}: 集計を消す。</li>
 * </ul>
 * 計測中は約 30 秒ごとに表をログへ出す。{@code -Denderframe.profile=true} で起動時から有効にもできる（読むのはホストのこの入口だけ。
 * エンジンの本体はシステムプロパティを読まない。M3b-4.31）。
 * 無効の間のコストは各段 volatile の読み 1 回だけ。段の意味は {@code core/MEASUREMENT.md}。
 */
public final class InGameProfiler {

    /** Minecraft の側の段の時間。 */
    public static final HostStageTimes PROFILER = new HostStageTimes();

    private static final int LOG_INTERVAL_TICKS = 20 * 30;
    private static int ticks;
    private static int reports;
    private static final int EXIT_AFTER = Integer.getInteger("enderframe.profile.exitAfter", 0);

    /** 今のフレームの初めの論理の側への受け渡しにかかった時間と、そのときの面の段の合計（{@link #frame}）。 */
    private static long frameStartNs;
    private static long surfaceAtFrameStart;

    private InGameProfiler() {}

    /**
     * 1 フレームの論理の側への受け渡し（{@code beginFrame}）を測って動かし、前のフレームの描画スレッドの UI の時間（前の受け渡し ＋ その後に
     * 面を描いた時間）を {@link Stage#HOST_UI_FRAME} に記録する（M3f-9b。無効なら測らずに動かすだけ）。
     */
    public static void frame(Runnable beginFrame) {
        if (!PROFILER.enabled()) {
            beginFrame.run();
            return;
        }
        long surface = PROFILER.totalNanos(Stage.SURFACE);
        if (surfaceAtFrameStart > 0 || frameStartNs > 0) {
            PROFILER.record(Stage.HOST_UI_FRAME, frameStartNs + Math.max(0, surface - surfaceAtFrameStart));
        }
        long t0 = System.nanoTime();
        beginFrame.run();
        frameStartNs = System.nanoTime() - t0;
        surfaceAtFrameStart = PROFILER.totalNanos(Stage.SURFACE);
    }

    public static void init() {
        if (Boolean.getBoolean("enderframe.profile")) enable(true);
        NeoForge.EVENT_BUS.addListener(InGameProfiler::registerCommands);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            if (PROFILER.enabled() && ++ticks >= LOG_INTERVAL_TICKS) {
                ticks = 0;
                EnderFrameLib.LOGGER.info("[EnderFrameLib] in-game profile (fps={})\n{}",
                        net.minecraft.client.Minecraft.getInstance().getFps(), report());
                // 計測の自動化用: -Denderframe.profile.exitAfter=N なら N 回目の表を出したところでゲームを閉じる
                if (EXIT_AFTER > 0 && ++reports >= EXIT_AFTER) net.minecraft.client.Minecraft.getInstance().stop();
            }
        });
    }

    private static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("enderframe_profile")
                .then(Commands.literal("start").executes(c -> start(c.getSource())))
                .then(Commands.literal("report").executes(c -> report(c.getSource(), false)))
                .then(Commands.literal("stop").executes(c -> report(c.getSource(), true)))
                .then(Commands.literal("reset").executes(c -> {
                    reset();
                    c.getSource().sendSuccess(() -> Component.literal("EnderFrame profile: reset"), false);
                    return 1;
                })));
    }

    private static int start(net.minecraft.commands.CommandSourceStack src) {
        reset();
        enable(true);
        ticks = 0;
        src.sendSuccess(() -> Component.literal("EnderFrame profile: started"), false);
        return 1;
    }

    /** 計測を始める・止める（MOD の段と、今ある全ての MOD のビューのエンジンの段。後から作るビューは {@link #viewCreated} で合わせる）。 */
    static void enable(boolean on) {
        PROFILER.enable(on);
        for (View v : ClientViews.live()) Inspector.of(v).profile(on);
    }

    /** MOD のビューを作った（計測中ならそのビューも測る）。 */
    static void viewCreated(View view) {
        if (PROFILER.enabled()) Inspector.of(view).profile(true);
    }

    private static void reset() {
        PROFILER.reset();
        for (View v : ClientViews.live()) Inspector.of(v).resetStages();
    }

    /** 表: Minecraft の側の段と、全てのビューのエンジンの段を段の名前で足したもの。 */
    static String report() {
        StringBuilder sb = new StringBuilder(HostStageTimes.header()).append(PROFILER.report());
        Map<String, double[]> engine = new TreeMap<>(); // 段 → {回数, 合計 ms, 最大 ms}
        for (View v : ClientViews.live()) {
            for (StageTime t : Inspector.of(v).stages()) {
                double[] a = engine.computeIfAbsent(t.stage(), k -> new double[3]);
                a[0] += t.count();
                a[1] += t.totalMs();
                a[2] = Math.max(a[2], t.maxMs());
            }
        }
        engine.forEach((stage, a) -> sb.append(HostStageTimes.row("engine " + stage, (long) a[0], a[1], a[2])));
        return sb.toString();
    }

    private static int report(net.minecraft.commands.CommandSourceStack src, boolean stop) {
        if (stop) enable(false);
        String table = report();
        EnderFrameLib.LOGGER.info("[EnderFrameLib] in-game profile\n{}", table);
        for (String line : table.split("\\R")) {
            if (!line.isBlank()) src.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }
}
