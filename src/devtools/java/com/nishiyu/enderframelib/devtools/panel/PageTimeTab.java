package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.WorkPart;
import com.nishiyu.enderframelib.devtools.time.PageTimes;
import com.nishiyu.enderframelib.devtools.time.PageWork;
import com.nishiyu.enderframelib.devtools.tree.Branches;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import org.jetbrains.annotations.Nullable;

/** 「計測」のタブの、見ているページ 1 枚の分（EF13-5）: 開くまでと、出ている間。出している間だけ測る。{@link #opens} のほかは、Minecraft のスレッドだけ。 */
final class PageTimeTab {
    /** 出ている間の数をまとめ直す間隔（秒）。 */
    private static final double EVERY = 1;

    private final Branches<String> tree = new Branches<>();
    /** 測っているページ: 見ているページと、このタブを出している間に開いたページ（開くところから測れるように）。 */
    private final Map<SessionContext, PageWork> works = new ConcurrentHashMap<>();
    private volatile boolean on;
    private boolean held;
    private @Nullable SessionContext at;
    private @Nullable PageTimes times;
    private boolean fresh = true;

    Branches<String> tree() { return tree; }

    /** ページが開き始めた（どのスレッドからでも）。 */
    void opens(SessionContext session) {
        if (!on || session.sessionId().equals(DevPanel.ID)) return;
        PageWork work = new PageWork(session);
        works.put(session, work);
        if (!on && works.remove(session, work)) work.stop(); // 付ける間に、タブを離れた
    }

    /** このタブを出している 1 フレーム。 */
    void frame(SessionContext target, BiConsumer<String, Object> put) {
        on = true;
        works.entrySet().removeIf(each -> {
            boolean closed = each.getKey().view() != null && each.getKey().view().isClosed(); // 開き始めたばかりのページには、まだビューが無い
            if (closed) each.getValue().stop();
            return closed;
        });
        if (target != at) {
            at = target;
            times = null;
            fresh = true;
            tree.forget();
        }
        PageWork work = works.computeIfAbsent(target, PageWork::new);
        if (!held && work.seconds() >= EVERY) {
            times = work.take();
            fresh = true;
        }
        put.accept("time_held", held);
        if (!tree.takeChange() && !fresh) return;
        List<PageTimeRows.Row> rows = times == null ? List.of() : PageTimeRows.of(times);
        tree.read(Outline.of(rows, PageTimeRows.SHAPE, tree.open(), (row, depth) -> depth == 0, null), tree.folds(), null);
        if (rows.isEmpty()) tree.forgetOpen();
        if (fresh) numbers(times, put);
        fresh = false;
    }

    /** 見ているページが無い。 */
    void none(BiConsumer<String, Object> put) {
        leave();
        if (!fresh && tree.outline().rows().isEmpty()) return;
        tree.forget();
        numbers(null, put);
        put.accept("opening_none", false);
        fresh = false;
    }

    private static void numbers(@Nullable PageTimes times, BiConsumer<String, Object> put) {
        PageTimes.Opening opening = times == null ? null : times.opening();
        PageTimes.Stage longest = opening == null ? null : PageTimes.longest(opening.stages());
        put.accept("opening_none", opening == null);
        put.accept("opening", opening != null);
        put.accept("strip_ms", opening == null ? "" : TimeTab.ms(PageTimeRows.whole(opening)));
        put.accept("strip", opening == null ? List.of() : PageTimeRows.strip(opening));
        put.accept("open_ms", opening == null ? "–" : TimeTab.ms(opening.ms()));
        put.accept("longest", longest == null ? "–" : PageTimeRows.stage(longest.stage()));
        put.accept("logic_ms", each(times, WorkPart.FRAME));
        put.accept("draw_ms", each(times, WorkPart.DRAW));
        PageTimes.Lane draws = times == null ? null : lane(times, WorkPart.DRAW);
        put.accept("draws", times == null ? "–" : String.valueOf(draws == null ? 0 : Math.round(draws.count() / times.seconds())));
        put.accept("page_gpu_ms", times == null || times.gpu().count() == 0 ? "–" : TimeTab.ms(times.gpu().ms()));
    }

    private static String each(@Nullable PageTimes times, WorkPart part) {
        PageTimes.Lane lane = times == null ? null : lane(times, part);
        return lane == null ? "–" : TimeTab.ms(lane.ms());
    }

    private static PageTimes.@Nullable Lane lane(PageTimes times, WorkPart part) { return times.lanes().stream().filter(each -> each.part() == part).findFirst().orElse(null); }

    void hold() { held = !held; }

    /** これから読み直すページを見せるので、止めていれば、また動かす。 */
    void follow() { held = false; }

    /** 集めた分を捨てて、初めから。 */
    void clear() {
        works.values().forEach(PageWork::stop);
        works.clear();
        held = false;
        at = null;
    }

    /** このタブを離れた。ページに何も残さない。 */
    void leave() {
        if (!on) return;
        on = false;
        clear();
    }
}
