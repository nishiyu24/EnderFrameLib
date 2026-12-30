package com.nishiyu.enderframelib.devtools.client;

import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.HostStageTimes;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import io.github.bulixengine.host.View;
import io.github.bulixengine.inspect.Inspector;
import io.github.bulixengine.inspect.StageTime;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/**
 * ゲームの中でフレームの時間を取る {@code /ef dev profile}。Minecraft の側の段は本体の {@link HostStageTimes} が数え、エンジンの段は開いている
 * 全てのビューの公開の {@link Inspector} から読んで、段の名前で足し、1 つの表にする（M6f-7F）。
 *
 * <ul>
 *   <li>{@code start}: 集計を消して計測を始める。</li>
 *   <li>{@code report}: 今の表をチャットとログに出す。</li>
 *   <li>{@code stop}: 計測を止めて表を出す。</li>
 *   <li>{@code reset}: 集計を消す。</li>
 * </ul>
 * 計測の間は、約 30 秒ごとに表をログへ出す。{@code -Denderframe.profile=true} で、起動のときから始められる。
 */
final class FrameProfile {
    private static final int LOG_INTERVAL_TICKS = 20 * 30;

    /** 計測の自動化用: {@code -Denderframe.profile.exitAfter=N} なら、N 回目の表を出したところでゲームを閉じる。 */
    private final int exitAfter = Integer.getInteger("enderframe.profile.exitAfter", 0);
    private int ticks, reports;

    void listen(ClientEvents events) {
        if (Boolean.getBoolean("enderframe.profile")) enable(true);
        events.tickEnd(() -> {
            if (!HostStageTimes.GAME.enabled() || ++ticks < LOG_INTERVAL_TICKS) return;
            ticks = 0;
            DevTools.LOGGER.info("in-game profile (fps={})\n{}", Minecraft.getInstance().getFps(), table());
            if (exitAfter > 0 && ++reports >= exitAfter) Minecraft.getInstance().stop();
        });
    }

    ArgumentBuilder<CommandSourceStack, ?> command() {
        return literal("profile")
                .then(literal("start").executes(run -> {
                    reset();
                    enable(true);
                    ticks = 0;
                    return say(run.getSource(), "EnderFrame profile: started");
                }))
                .then(literal("report").executes(run -> report(run.getSource())))
                .then(literal("stop").executes(run -> {
                    enable(false);
                    return report(run.getSource());
                }))
                .then(literal("reset").executes(run -> {
                    reset();
                    return say(run.getSource(), "EnderFrame profile: reset");
                }));
    }

    private static int say(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
        return 1;
    }

    private static int report(CommandSourceStack source) {
        String table = table();
        DevTools.LOGGER.info("in-game profile\n{}", table);
        table.lines().filter(line -> !line.isBlank()).forEach(line -> say(source, line));
        return 1;
    }

    /** 計測を始める・止める（今ある全てのビューの、エンジンの段も。後から作るビューは、本体が合わせる）。 */
    private static void enable(boolean on) {
        HostStageTimes.GAME.enable(on);
        for (View v : ClientViews.live()) Inspector.of(v).profile(on);
    }

    private static void reset() {
        HostStageTimes.GAME.reset();
        for (View v : ClientViews.live()) Inspector.of(v).resetStages();
    }

    /** Minecraft の側の段と、全てのビューのエンジンの段を段の名前で足したもの。 */
    private static String table() {
        StringBuilder sb = new StringBuilder(HostStageTimes.header()).append(HostStageTimes.GAME.report());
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
}
