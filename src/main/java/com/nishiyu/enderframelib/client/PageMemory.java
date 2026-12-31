package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.renderer.surface.SurfaceDetail;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.ResourceUsage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * ページが描くために持つ画素の量を抑える（EF4-2・EF4-4。Minecraft のスレッドだけが使う）。上限を超えたら、まず止まったページに、
 * 描き直すときだけ要る層を返させ、足りなければ、見えていないページを長く見ていない順に閉じる。それでも足りなければ、小さく映る画面から溶かして消し
 * （{@link #faintest}。EF5-5）、消えたページを同じように閉じる。大きく映るページの絵は落とさないので、それだけで上限を超える分は、そのまま持つ。
 *
 * <p>エンジンの予算（{@code ResourceBudget#limits}）は使わない: GPU の上限を超えると、ぼかしなどの効果を CPU で描き始め、1 枚 1 ms のページが 40 ms になる。</p>
 */
final class PageMemory {
    /** 見る間隔と、目を離したページを閉じるまで・動かなくなったページの層を返させるまでの時間（ミリ秒）。 */
    static final double CHECK_MS = 1000, UNSEEN_MS = 5000, STILL_MS = 5000;
    /** 層を返させる間隔（ミリ秒）と、返させる値打ちのある量（バイト）。動いているページも巻き込むので、続けてはしない。 */
    static final double TRIM_EVERY_MS = 10_000;
    static final long WORTH = 16L << 20;
    /** 描かなくなる大きさを、1 度に何倍に変えるか。戻すのは、使う量が上限のこの割合を下回ってから（消したページがすぐ戻って、また溢れないように）。 */
    static final double STEP = 1.25, ROOM = 0.7;
    /** 1 度に閉じる数（閉じるのにも時間が掛かる）。 */
    static final int CLOSE_AT_ONCE = 4;

    /**
     * ページ 1 つ。
     *
     * @param bytes    持っている画素
     * @param spare    そのうち、描き直すときだけ要る分
     * @param unseenMs ワールドの面として最後に使ってからの時間（画面と HUD が使っていれば 0）
     * @param stillMs  最後に絵が変わってからの時間
     * @param closable 見えなければ閉じてよいか（また見えたら、サーバーから取り直せる）
     */
    record Page(String id, long bytes, long spare, double unseenMs, double stillMs, boolean closable) {}

    /** すること: 閉じるページと、層を返させるか。 */
    record Plan(List<String> close, boolean trim) {
        static final Plan NOTHING = new Plan(List.of(), false);
    }

    private double checkedAt = Double.NEGATIVE_INFINITY, trimmedAt = Double.NEGATIVE_INFINITY;

    static Plan plan(long used, long limit, double sinceTrimMs, List<Page> pages) {
        long over = used - limit;
        if (over <= 0) return Plan.NOTHING;
        long spare = pages.stream().filter(p -> p.stillMs >= STILL_MS).mapToLong(Page::spare).sum();
        if (spare >= WORTH && sinceTrimMs >= TRIM_EVERY_MS) return new Plan(List.of(), true); // ページの状態を失わない
        List<String> close = new ArrayList<>();
        for (Page p : pages.stream().filter(p -> p.closable && p.unseenMs >= UNSEEN_MS).sorted(Comparator.comparingDouble(Page::unseenMs).reversed()).toList()) {
            if (over <= 0 || close.size() == CLOSE_AT_ONCE) break;
            close.add(p.id);
            over -= p.bytes;
        }
        return new Plan(close, false);
    }

    /**
     * ワールドの画面を描かなくなる大きさ（窓の高さに対する割合）を、今の {@code current} からどう変えるか。見えていないページを閉じるだけでは上限に収まらない
     * 間は上げ、空きができたら戻す。
     */
    static double faintest(double current, long used, long limit, List<Page> pages) {
        long leaving = pages.stream().filter(p -> p.closable && p.unseenMs >= CHECK_MS).mapToLong(Page::bytes).sum();
        if (used - leaving > limit) return Math.min(SurfaceDetail.KEPT, current * STEP);
        return used < limit * ROOM ? Math.max(SurfaceDetail.FAINTEST, current / STEP) : current;
    }

    /** tick ごと。{@code limit} は設定の上限（バイト）。 */
    void tick(double now, long limit) {
        if (now - checkedAt < CHECK_MS) return;
        checkedAt = now;
        ResourceUsage all = ClientViews.usage();
        long used = all == null ? 0 : all.cpuBytes() + all.gpuBytes();
        double faintest = ClientViews.faintest();
        if (used <= limit && faintest <= SurfaceDetail.FAINTEST) return;
        List<Page> pages = new ArrayList<>();
        for (SessionContext s : ClientWebManager.sessions()) if (!s.view().isClosed()) pages.add(page(s, now));
        Plan plan = plan(used, limit, now - trimmedAt, pages);
        for (String id : plan.close) ClientWebManager.closeUnseen(id);
        if (!plan.trim) {
            ClientViews.faintest(faintest(faintest, used, limit, pages));
            return;
        }
        trimmedAt = now;
        trim();
    }

    private static Page page(SessionContext s, double now) {
        ResourceUsage use = s.view().resourceUsage();
        Map<String, Long> parts = use.categories();
        long spare = parts.getOrDefault("gpu.work", 0L) + parts.getOrDefault("gpu.retained", 0L) + parts.getOrDefault("cpu.retained", 0L);
        boolean closable = ClientWebManager.reopens(s) && !s.keepsRunning();
        return new Page(s.sessionId(), use.cpuBytes() + use.gpuBytes(), spare, s.use().unseenFor(now), s.stats().sinceRepaint(now), closable);
    }

    /**
     * 描き直すときだけ要る層と、使っていない書体のファイルを返させる。絵は変わらない。ビューが返すのは次に描くときなので、見えていないページには、
     * ここで今の絵をもう 1 度渡す（渡さないと、返し終わるまで論理のフレームが動き続ける）。
     */
    static void trim() {
        if (!ClientViews.trim()) return;
        double now = ClientFrameClock.now();
        for (SessionContext s : ClientWebManager.sessions()) {
            if (s.view().isClosed() || s.stats().shown(now)) continue;
            FrameSnapshot last = s.view().frames().drawn().orElse(null);
            if (last != null) s.view().render(last, now);
        }
    }
}
