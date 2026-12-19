package com.nishiyu.enderframelib.client;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.nishiyu.enderframelib.EnderFrameLib;
import io.github.bulixengine.core.diag.StageProfiler;
import io.github.bulixengine.core.diag.PipelineStage;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * ゲーム内のフレーム時間を {@link StageProfiler} で取るための入口（クライアントコマンド {@code /enderframe_profile}）。
 *
 * <ul>
 *   <li>{@code start [alloc]}: 集計を消して計測を始める。{@code alloc} を付けると段ごとの割り当て量も取る。</li>
 *   <li>{@code report}: 現在の表をチャットとログに出す。</li>
 *   <li>{@code stop}: 計測を止めて表を出す。</li>
 *   <li>{@code reset}: 集計を消す。</li>
 * </ul>
 * 計測中は約 30 秒ごとに表をログへ出す。{@code -Denderframe.profile=true} で起動時から有効にもできる（読むのはホストのこの入口だけ。
 * エンジンの本体はシステムプロパティを読まない。M3b-4.31）。
 * 無効の間のコストは各段 volatile の読み 1 回だけ。段の意味は {@code core/MEASUREMENT.md}。
 */
public final class InGameProfiler {

    /** ゲームの中の全ての面の段の時間を 1 つの表にまとめる計測器（面ごとのビューにこの実体を渡す。M6f-4C でビューごとの計測器になった）。 */
    public static final StageProfiler PROFILER = new StageProfiler();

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
     * 面を描いた時間）を {@link PipelineStage#HOST_UI_FRAME} に記録する（M3f-9b。無効なら測らずに動かすだけ）。
     */
    public static void frame(Runnable beginFrame) {
        if (!PROFILER.enabled()) {
            beginFrame.run();
            return;
        }
        long surface = PROFILER.totalNanos(PipelineStage.SURFACE);
        if (surfaceAtFrameStart > 0 || frameStartNs > 0) {
            PROFILER.record(PipelineStage.HOST_UI_FRAME, frameStartNs + Math.max(0, surface - surfaceAtFrameStart));
        }
        long t0 = System.nanoTime();
        beginFrame.run();
        frameStartNs = System.nanoTime() - t0;
        surfaceAtFrameStart = PROFILER.totalNanos(PipelineStage.SURFACE);
    }

    public static void init() {
        if (Boolean.getBoolean("enderframe.profile")) PROFILER.enable(true);
        NeoForge.EVENT_BUS.addListener(InGameProfiler::registerCommands);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> {
            if (PROFILER.enabled() && ++ticks >= LOG_INTERVAL_TICKS) {
                ticks = 0;
                EnderFrameLib.LOGGER.info("[EnderFrameLib] in-game profile (fps={})\n{}",
                        net.minecraft.client.Minecraft.getInstance().getFps(), PROFILER.report());
                // 計測の自動化用: -Denderframe.profile.exitAfter=N なら N 回目の表を出したところでゲームを閉じる
                if (EXIT_AFTER > 0 && ++reports >= EXIT_AFTER) net.minecraft.client.Minecraft.getInstance().stop();
            }
        });
    }

    private static void registerCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("enderframe_profile")
                .then(Commands.literal("start")
                        .executes(c -> start(c.getSource(), false))
                        .then(Commands.argument("alloc", BoolArgumentType.bool())
                                .executes(c -> start(c.getSource(), BoolArgumentType.getBool(c, "alloc")))))
                .then(Commands.literal("report").executes(c -> report(c.getSource(), false)))
                .then(Commands.literal("stop").executes(c -> report(c.getSource(), true)))
                .then(Commands.literal("reset").executes(c -> {
                    PROFILER.reset();
                    c.getSource().sendSuccess(() -> Component.literal("EnderFrame profile: reset"), false);
                    return 1;
                })));
    }

    private static int start(net.minecraft.commands.CommandSourceStack src, boolean alloc) {
        PROFILER.reset();
        PROFILER.trackAllocations(alloc);
        PROFILER.enable(true);
        ticks = 0;
        src.sendSuccess(() -> Component.literal("EnderFrame profile: started" + (alloc ? " (with allocations)" : "")), false);
        return 1;
    }

    private static int report(net.minecraft.commands.CommandSourceStack src, boolean stop) {
        if (stop) PROFILER.enable(false);
        String table = PROFILER.report();
        EnderFrameLib.LOGGER.info("[EnderFrameLib] in-game profile\n{}", table);
        for (String line : table.split("\\R")) {
            if (!line.isBlank()) src.sendSuccess(() -> Component.literal(line), false);
        }
        return 1;
    }
}
