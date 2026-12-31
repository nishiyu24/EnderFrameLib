package com.nishiyu.enderframelib.devtools.time;

import com.nishiyu.enderframelib.client.WorkPart;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 重なり合う仕事の記録を、時刻の順の、重ならない段に分ける（EF13-5）。隙間は {@link PageStage#REST} で埋めるので、段の合計は、いつも全体と同じ。
 */
final class PageSplit {
    /**
     * 仕事か、待った時間 1 つ（時刻はナノ秒）。
     *
     * @param inside 同じスレッドで、この中でした仕事
     * @param engine この間のエンジンの段（論理の仕事だけ。ほかは {@link EngineStages#NONE}）
     */
    record Work(WorkPart part, String what, long from, long until, List<Work> inside, EngineStages engine) {
        static Work of(WorkPart part, String what, long from, long until) { return new Work(part, what, from, until, List.of(), EngineStages.NONE); }

        long length() { return until - from; }
    }

    /** 段 1 つ。{@code what} は何の仕事か（無ければ空）。 */
    record Segment(PageStage stage, String what, long from, long until) {
        double ms() { return (until - from) / 1e6; }
    }

    /** 時刻の区切り 1 つと、そこで始まるか終わる仕事。 */
    private record Edge(long at, Work work, boolean starts) {}

    private PageSplit() {}

    static List<Segment> of(long from, long until, List<Work> works) {
        List<Edge> edges = new ArrayList<>();
        for (Work each : works) add(edges, each, from, until);
        edges.sort(Comparator.comparingLong(Edge::at).thenComparing(Edge::starts)); // 同じ時刻なら、終わる方が先
        List<Segment> split = new ArrayList<>();
        List<Edge> now = new ArrayList<>();
        long at = from;
        for (Edge edge : edges) {
            if (edge.at > at) {
                add(split, now, at, edge.at);
                at = edge.at;
            }
            if (edge.starts) now.add(edge);
            else now.removeIf(each -> each.work == edge.work);
        }
        if (until > at) add(split, List.of(), at, until);
        return joined(engineParts(split, works));
    }

    private static void add(List<Edge> to, Work work, long from, long until) {
        long starts = Math.max(from, work.from), ends = Math.min(until, work.until);
        if (starts >= ends) return;
        to.add(new Edge(starts, work, true));
        to.add(new Edge(ends, work, false));
        for (Work each : work.inside) add(to, each, starts, ends);
    }

    private static void add(List<Segment> to, List<Edge> now, long from, long until) {
        Work best = null;
        for (Edge each : now) if (best == null || rank(each.work) > rank(best) || rank(each.work) == rank(best) && each.work.from >= best.from) best = each.work;
        to.add(new Segment(best == null ? PageStage.REST : stage(best.part), best == null ? "" : best.what, from, until));
    }

    /** サーバーの答えを待つ間は、ほかに何をしていても、ページは進まない。論理の番を待つ間に自分の仕事をしていれば、その仕事の時間。 */
    private static int rank(Work work) {
        return switch (work.part) {
            case SERVER -> 2;
            case TURN, IMAGE -> 0;
            default -> 1;
        };
    }

    private static PageStage stage(WorkPart part) {
        return switch (part) {
            case SERVER -> PageStage.SERVER;
            case TURN -> PageStage.TURN;
            case FILE, PICTURE -> PageStage.FILE;
            case VIEW -> PageStage.VIEW;
            case JOB -> PageStage.JOB;
            case FRAME -> PageStage.HTML;
            case SCRIPT -> PageStage.SCRIPT;
            case VALUES -> PageStage.VALUES;
            case DRAW -> PageStage.DRAW;
            case IMAGE -> PageStage.REST;
        };
    }

    // ------------------------------------------------------------------ エンジンの段

    /** 論理の仕事の、名前の付いていない時間を、エンジンの段に分ける。段は長さだけが分かるので、エンジンが進む順（スタイル・置き場所・絵）に、終わりへ寄せて並べる。 */
    private static List<Segment> engineParts(List<Segment> split, List<Work> works) {
        List<Segment> all = split;
        for (Work each : works) if (each.engine != EngineStages.NONE) all = engineParts(all, each);
        return all;
    }

    private static List<Segment> engineParts(List<Segment> split, Work work) {
        PageStage own = stage(work.part);
        long free = 0;
        for (Segment each : split) if (each.stage == own && each.from >= work.from && each.until <= work.until) free += each.until - each.from;
        long[] lengths = lengths(work, free);
        PageStage[] order = {own, PageStage.STYLE, PageStage.LAYOUT, PageStage.PICTURE};
        List<Segment> all = new ArrayList<>();
        int next = 0;
        for (Segment each : split) {
            if (each.stage != own || each.from < work.from || each.until > work.until) {
                all.add(each);
                continue;
            }
            for (long at = each.from; at < each.until; ) {
                while (next < order.length - 1 && lengths[next] <= 0) next++;
                long to = next == order.length - 1 ? each.until : Math.min(each.until, at + lengths[next]);
                all.add(new Segment(order[next], next == 0 ? each.what : "", at, to));
                lengths[next] -= to - at;
                at = to;
            }
        }
        return all;
    }

    /**
     * 残り・スタイル・置き場所・絵の長さ。合計は {@code free}。エンジンの段の時間には、その中で読んだ画像と、スクリプトが大きさを聞いて組ませた分も
     * 入っているので、二重に数えないように引く: 画像は、それが入るだけ長い段から。まだ合計を超えていれば、超えた分は仕事の中の別の物の時間なので、
     * 長い段から。
     */
    private static long[] lengths(Work work, long free) {
        long[] of = {0, nanos(work.engine.boxes()), nanos(work.engine.layout()), nanos(work.engine.picture())};
        for (Work each : work.inside) {
            int longest = longest(of);
            if (each.part == WorkPart.PICTURE && of[longest] >= each.length()) of[longest] -= each.length();
        }
        for (long over = of[1] + of[2] + of[3] - free; over > 0; ) {
            int longest = longest(of);
            long less = Math.min(over, of[longest]);
            of[longest] -= less;
            over -= less;
        }
        of[0] = free - of[1] - of[2] - of[3];
        return of;
    }

    private static int longest(long[] of) { return of[1] >= of[2] && of[1] >= of[3] ? 1 : of[2] >= of[3] ? 2 : 3; }

    private static long nanos(double ms) { return Math.round(ms * 1e6); }

    private static List<Segment> joined(List<Segment> split) {
        List<Segment> all = new ArrayList<>();
        for (Segment each : split) {
            Segment last = all.isEmpty() ? null : all.getLast();
            if (last != null && last.stage == each.stage && last.what.equals(each.what)) all.set(all.size() - 1, new Segment(last.stage, last.what, last.from, each.until));
            else all.add(each);
        }
        return List.copyOf(all);
    }
}
