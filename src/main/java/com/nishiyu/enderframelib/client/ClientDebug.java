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
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * {@code /ef debug}: 開いているページごとの大きさ・仕事の回数・画素の量・最後の失敗を、1 秒数えて出す（EF0-2）。不具合の報告に貼れるように、全文を
 * コピーする口を付け、URL と入力の値は出さない。サーバーの側は {@code /ef debug server}（クライアントが知らない続きはサーバーへ渡る）。
 */
public final class ClientDebug {
    private static final int SAMPLE_TICKS = 20, CHAT_ROWS = 12;

    /** 1 秒の間の、1 つの種類の仕事の時間（書くのは、いつも 1 つのスレッド）。 */
    private static final class Spent {
        volatile int count;
        volatile double ms, most;

        void add(double each) {
            count++;
            ms += each;
            most = Math.max(most, each);
        }

        String text() { return count == 0 ? "" : String.format(Locale.ROOT, " (%.1f ms each, up to %.1f)", ms / count, most); }
    }

    /** 重いページが分かるように、数える間だけ聞く（EF13-5。内訳は DevTools の計測のタブ）。 */
    static final class Heard implements WorkListener {
        private final Spent logic = new Spent(), draw = new Spent();

        @Override
        public void ended(WorkPart part, String what, long from, long until) {
            if (part == WorkPart.FRAME) logic.add((until - from) / 1e6);
            if (part == WorkPart.DRAW) draw.add((until - from) / 1e6);
        }
    }

    /**
     * 1 つのページの 1 行。回数は 1 秒あたり。
     *
     * @param logicTime   論理の 1 フレームの時間（していなければ空）
     * @param repaintTime 描き直し 1 回の時間
     */
    record Row(String id, SessionKind kind, PageOrigin origin, int width, int height, float density, boolean shown, long logicPerSec, String logicTime, long repaintsPerSec, String repaintTime, long pixelBytes,
               int elements, boolean elementsFull, long imageBytes, boolean imagesFull, String error) {
        String text() {
            return String.format(Locale.ROOT, "%s  %s%s  %dx%d @%.1f  %s  logic %d/s%s  repaint %d/s%s  %s  %d elements%s%s%s", id, kind.name().toLowerCase(Locale.ROOT),
                    origin == PageOrigin.OWN ? " (own files)" : "", width, height, density,
                    shown ? "shown" : "hidden", logicPerSec, logicTime, repaintsPerSec, repaintTime, mega(pixelBytes),
                    elements, limit(elementsFull), imageBytes == 0 && !imagesFull ? "" : "  web images " + mega(imageBytes) + limit(imagesFull), error.isEmpty() ? "" : "  last error: " + error);
        }

        private static String limit(boolean reached) { return reached ? " (limit reached)" : ""; }
    }

    record Count(long logic, long repaints, Heard heard) {
        static Count of(SessionContext s, Heard heard) { return new Count(s.stats().logicFrames(), s.stats().repaints(), heard); }
    }

    private ClientDebug() {}

    public static void register(ClientEvents events) { events.command("ef debug", reply -> start(events, reply)); }

    private static void start(ClientEvents events, Consumer<Component> reply) {
        count(events::tickEndUntil, (before, seconds) -> { if (Minecraft.getInstance().player != null) show(reply, report(before, seconds)); });
    }

    /**
     * 1 秒数える。
     *
     * @param everyTick true を返すまで、tick ごとに呼ぶ口
     * @param done      数え始めたときの数（ページの ID ごと）と、数えた時間（秒）
     */
    static void count(Consumer<BooleanSupplier> everyTick, BiConsumer<Map<String, Count>, Double> done) {
        Map<String, Count> before = new HashMap<>();
        for (SessionContext s : ClientWebManager.sessions()) {
            Heard heard = new Heard();
            s.work().listen(heard);
            before.put(s.sessionId(), Count.of(s, heard));
        }
        long from = System.nanoTime();
        int[] ticks = {0};
        everyTick.accept(() -> {
            if (++ticks[0] < SAMPLE_TICKS) return false;
            for (SessionContext s : ClientWebManager.sessions()) if (before.containsKey(s.sessionId())) s.work().stop(before.get(s.sessionId()).heard);
            done.accept(before, (System.nanoTime() - from) / 1e9);
            return true;
        });
    }

    private static List<String> report(Map<String, Count> before, double seconds) {
        double now = ClientFrameClock.now();
        List<Row> rows = new ArrayList<>();
        for (SessionContext s : ClientWebManager.sessions()) {
            if (s.ofTool()) continue;
            Count then = before.getOrDefault(s.sessionId(), new Count(0, 0, new Heard())), count = Count.of(s, then.heard);
            ResourceUsage use = s.view().isClosed() ? null : Inspector.of(s.view()).resources();
            var images = ClientViews.images(s.view());
            int elements = s.answer(s.elements()::recount, s.elements()::count);
            rows.add(new Row(s.sessionId(), s.kind(), s.origin(), s.width(), s.height(), s.stats().density(), s.stats().shown(now),
                    Math.round((count.logic - then.logic) / seconds), then.heard.logic.text(), Math.round((count.repaints - then.repaints) / seconds), then.heard.draw.text(),
                    use == null ? 0 : use.cpuBytes() + use.gpuBytes(), elements, s.elements().full(),
                    images == null ? 0 : images.bytes(), images != null && images.full(), s.problems().lastFailure()));
        }
        ResourceUsage all = ClientViews.usage();
        return lines(rows, WebHudRenderer.trackerBoards(), all == null ? 0 : all.cpuBytes(), all == null ? 0 : all.gpuBytes(), Minecraft.getInstance().getFps());
    }

    /** 初めの 1 行がまとめ、残りは重いページから順に 1 行ずつ。 */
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
