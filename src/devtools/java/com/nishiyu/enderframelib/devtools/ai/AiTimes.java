package com.nishiyu.enderframelib.devtools.ai;

import com.nishiyu.enderframelib.client.WorkPart;
import com.nishiyu.enderframelib.devtools.page.OnGame;
import com.nishiyu.enderframelib.devtools.page.PageClock;
import com.nishiyu.enderframelib.devtools.page.PageHands;
import com.nishiyu.enderframelib.devtools.page.PageReload;
import com.nishiyu.enderframelib.devtools.time.PageTimes;
import com.nishiyu.enderframelib.devtools.time.PageWork;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** ツール {@code times}: ページを開くまでと、出ている間に、何に時間が掛かったか（EF13-5）。測るのは、このツールが動いている間だけ。 */
final class AiTimes {
    /** 1 つの段で並べる名前と、1 つの答えで並べる、線を越えた回の数。 */
    private static final int MOST_NAMES = 10, MOST_SLOW = 5;
    /** これより短い段は並べない（ミリ秒）。 */
    private static final double LEAST_MS = 0.01;

    private AiTimes() {}

    /**
     * 測る。
     *
     * @param reload 初めから読み直して、開くまでの時間も測るか
     * @param ms     出ている間を測る時間（ページの時刻）
     */
    static AiAnswer measure(AiPages.Target page, boolean reload, int ms) {
        AiAnswer answer = new AiAnswer();
        PageHands hands = page.hands();
        boolean unseen = hands.clock() instanceof PageClock.Steered;
        PageWork work = OnGame.call(() -> new PageWork(page.session()));
        try {
            if (reload) {
                PageReload said = OnGame.call(() -> PageReload.again(page.session()));
                if (said == PageReload.MADE) answer.line("The HTML of this page was made by Java code, so there is no file to read again.");
                if (said == PageReload.FAR) answer.line("The server is on another computer, so its HTML was not read again from the file.");
                hands.clock().frame();
                if (unseen) hands.picture(1); // ゲームは描かないページなので、開いてすぐの絵を、ここで描く
                hands.settle();
            }
            hands.clock().pass(ms);
            if (unseen) hands.picture(1);
            tell(answer, OnGame.call(work::take), reload);
        } finally {
            OnGame.run(work::stop);
        }
        if (unseen) answer.line("The page is not on the screen: the game did not draw it, and the drawing here is of single pictures. Its logic ran at 60 frames per second of the page's own clock.");
        return answer;
    }

    static void tell(AiAnswer answer, PageTimes times, boolean reload) {
        PageTimes.Opening opening = times.opening();
        if (opening != null) {
            answer.line("Opening: " + ms(opening.ms()) + (opening.shown() ? " from the request to the first picture." : " from the request until the page was built. It was not drawn within a second after that."));
            stages(answer, opening.stages(), opening.ms());
            for (PageTimes.Arrival image : opening.images()) answer.line("  image arrived at " + ms(image.at()) + ": " + AiTools.cut(image.image(), 200));
        } else if (reload) {
            answer.line("The page was not built again while this tool waited.");
        }
        for (PageTimes.Lane lane : times.lanes()) {
            answer.line(name(lane.part()) + ": " + lane.count() + " in " + ms(times.seconds() * 1000) + ", " + ms(lane.ms()) + " each, the longest " + ms(lane.most()) + ".");
            stages(answer, lane.stages(), lane.ms());
        }
        if (times.gpu().count() > 0) answer.line("GPU: " + ms(times.gpu().ms()) + " for each repaint.");
        if (times.slowAll() == 0) return;
        answer.line("Longer than " + ms(PageTimes.LINE_MS) + " (one frame at 60 fps): " + times.slowAll() + " times" + (times.slowAll() > MOST_SLOW ? ", the last " + MOST_SLOW + ":" : ":"));
        for (PageTimes.Slow slow : times.slow().stream().limit(MOST_SLOW).toList()) {
            PageTimes.Stage longest = PageTimes.longest(slow.stages());
            answer.line("  " + name(slow.part()) + " " + ms(slow.ms()) + (longest == null ? "" : ", mostly " + longest.stage().english + " " + ms(longest.ms()) + names(longest)));
        }
    }

    private static void stages(AiAnswer answer, List<PageTimes.Stage> stages, double whole) {
        PageTimes.Stage longest = PageTimes.longest(stages);
        for (PageTimes.Stage each : stages) {
            if (each.ms() < LEAST_MS) continue;
            answer.line("  " + each.stage().english + ": " + ms(each.ms()) + String.format(Locale.ROOT, ", %.0f%%", whole <= 0 ? 0 : each.ms() / whole * 100) + (each == longest ? "  <- longest" : "") + names(each));
        }
    }

    /** 何の仕事か（ファイルの名前など）。 */
    private static String names(PageTimes.Stage stage) {
        StringBuilder names = new StringBuilder();
        int count = 0;
        for (Map.Entry<String, Double> each : stage.names().entrySet()) {
            if (++count > MOST_NAMES) return names.append(", … ").append(stage.names().size() - MOST_NAMES).append(" more)").toString();
            names.append(names.isEmpty() ? " (" : ", ").append(AiTools.cut(each.getKey(), 200)).append(' ').append(ms(each.getValue()));
        }
        return names.isEmpty() ? "" : names.append(')').toString();
    }

    private static String name(WorkPart part) { return part == WorkPart.FRAME ? "Logic frames" : part == WorkPart.DRAW ? "Repaints" : "Asked work"; }

    private static String ms(double ms) { return String.format(Locale.ROOT, ms < 10 ? "%.2f ms" : "%.0f ms", ms); }
}
