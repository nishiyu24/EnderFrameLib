package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.resource.PageOrigin;
import io.github.bulixengine.host.ResourceUsage;
import io.github.bulixengine.inspect.Inspector;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * {@code /ef debug}: 開いている頁ごとの大きさ・仕事の回数・画素の量・最後の失敗を、1 秒数えて出す（EF0-2）。不具合の報告に貼れるように、全文を
 * 写す口を付け、URL と入力の値は出さない。サーバーの側は {@code /ef debug server}（クライアントが知らない続きはサーバーへ渡る）。
 */
public final class ClientDebug {
    private static final int SAMPLE_TICKS = 20, CHAT_ROWS = 12;

    /** 1 つの頁の 1 行。回数は 1 秒あたり。 */
    record Row(String id, SessionKind kind, PageOrigin origin, int width, int height, float density, boolean shown, long logicPerSec, long repaintsPerSec, long pixelBytes,
               int elements, boolean elementsFull, long imageBytes, boolean imagesFull, String error) {
        String text() {
            return String.format(Locale.ROOT, "%s  %s%s  %dx%d @%.1f  %s  logic %d/s  repaint %d/s  %s  %d elements%s%s%s", id, kind.name().toLowerCase(Locale.ROOT),
                    origin == PageOrigin.OWN ? " (own files)" : "", width, height, density,
                    shown ? "shown" : "hidden", logicPerSec, repaintsPerSec, mega(pixelBytes),
                    elements, limit(elementsFull), imageBytes == 0 && !imagesFull ? "" : "  web images " + mega(imageBytes) + limit(imagesFull), error.isEmpty() ? "" : "  last error: " + error);
        }

        private static String limit(boolean reached) { return reached ? " (limit reached)" : ""; }
    }

    private record Count(long logic, long repaints) {
        static Count of(SessionContext s) { return new Count(s.stats().logicFrames(), s.stats().repaints()); }
    }

    private ClientDebug() {}

    public static void register(ClientEvents events) { events.command("ef debug", reply -> start(events, reply)); }

    private static void start(ClientEvents events, Consumer<Component> reply) {
        Map<String, Count> before = new HashMap<>();
        for (SessionContext s : ClientWebManager.sessions()) before.put(s.sessionId(), Count.of(s));
        long from = System.nanoTime();
        int[] ticks = {0};
        events.tickEndUntil(() -> {
            if (++ticks[0] < SAMPLE_TICKS) return false;
            if (Minecraft.getInstance().player != null) show(reply, report(before, (System.nanoTime() - from) / 1e9));
            return true;
        });
    }

    private static List<String> report(Map<String, Count> before, double seconds) {
        double now = ClientFrameClock.now();
        List<Row> rows = new ArrayList<>();
        for (SessionContext s : ClientWebManager.sessions()) {
            if (s.ofTool()) continue;
            Count then = before.getOrDefault(s.sessionId(), new Count(0, 0)), count = Count.of(s);
            ResourceUsage use = s.view().isClosed() ? null : Inspector.of(s.view()).resources();
            var images = ClientViews.images(s.view());
            int elements = s.answer(s.elements()::recount, s.elements()::count);
            rows.add(new Row(s.sessionId(), s.kind(), s.origin(), s.width(), s.height(), s.stats().density(), s.stats().shown(now),
                    Math.round((count.logic - then.logic) / seconds), Math.round((count.repaints - then.repaints) / seconds),
                    use == null ? 0 : use.cpuBytes() + use.gpuBytes(), elements, s.elements().full(),
                    images == null ? 0 : images.bytes(), images != null && images.full(), s.problems().lastFailure()));
        }
        ResourceUsage all = ClientViews.usage();
        return lines(rows, WebHudRenderer.trackerBoards(), all == null ? 0 : all.cpuBytes(), all == null ? 0 : all.gpuBytes(), Minecraft.getInstance().getFps());
    }

    /** 初めの 1 行がまとめ、残りは重い頁から順に 1 行ずつ。 */
    static List<String> lines(List<Row> rows, int boards, long cpuBytes, long gpuBytes, int fps) {
        List<String> out = new ArrayList<>();
        out.add(String.format(Locale.ROOT, "EnderFrameLib client: %d fps, %d page(s), %d shown, %d tracker board(s), pixels %s CPU + %s GPU", fps, rows.size(),
                rows.stream().filter(Row::shown).count(), boards, mega(cpuBytes), mega(gpuBytes)));
        rows.stream().sorted(Comparator.comparingLong(Row::pixelBytes).reversed().thenComparing(Row::id)).forEach(r -> out.add(r.text()));
        return out;
    }

    private static String mega(long bytes) { return String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0); }

    private static void show(Consumer<Component> reply, List<String> lines) {
        String all = String.join("\n", lines);
        EnderFrameLib.LOGGER.info("[EnderFrameLib] {}", all);
        lines.stream().limit(CHAT_ROWS + 1).forEach(l -> reply.accept(Component.literal(l)));
        int more = lines.size() - 1 - CHAT_ROWS;
        MutableComponent label = more > 0 ? Component.translatable("enderframelib.debug.copy_all", more) : Component.translatable("enderframelib.debug.copy");
        reply.accept(label.withStyle(s -> s.withColor(ChatFormatting.GREEN)
                .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, all))));
    }
}
