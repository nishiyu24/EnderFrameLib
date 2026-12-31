package com.nishiyu.enderframelib.devtools.time;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.client.WorkPart;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 重なり合う仕事を、隙間も重なりも無い段に分ける（EF13-5）。時刻の単位はミリ秒。 */
class PageSplitTest {
    private static final long MS = 1_000_000;

    private static PageSplit.Work work(WorkPart part, String what, long from, long until, PageSplit.Work... inside) {
        return new PageSplit.Work(part, what, from * MS, until * MS, List.of(inside), EngineStages.NONE);
    }

    private static PageSplit.Work frame(long from, long until, double boxes, double layout, double picture, PageSplit.Work... inside) {
        return new PageSplit.Work(WorkPart.FRAME, "", from * MS, until * MS, List.of(inside), new EngineStages(boxes, layout, picture));
    }

    private static String split(long until, PageSplit.Work... works) {
        List<PageSplit.Segment> split = PageSplit.of(0, until * MS, List.of(works));
        long at = 0;
        for (PageSplit.Segment each : split) {
            assertEquals(at, each.from(), "隙間も重なりも無い");
            at = each.until();
        }
        assertEquals(until * MS, at, "合計は、全体と同じ");
        return split.stream().map(each -> each.stage() + (each.what().isEmpty() ? "" : "(" + each.what() + ")") + " " + Math.round(each.ms())).collect(Collectors.joining(", "));
    }

    @Test
    @DisplayName("時刻の順に並べ、隙間は「ほか」で埋める。中の仕事は、外の仕事から引く")
    void ordersTheWork() {
        assertEquals("REST 5, FILE(a.html) 20, REST 5, JOB 2, VALUES 6, JOB 2, REST 10",
                split(50, work(WorkPart.JOB, "", 30, 40, work(WorkPart.VALUES, "", 32, 38)), work(WorkPart.FILE, "a.html", 5, 25)));
        assertEquals("REST 50", split(50));
    }

    @Test
    @DisplayName("サーバーを待つ間は、前のページが何をしていても、サーバーの時間。論理の番を待つ間に自分の仕事をしていれば、その仕事の時間")
    void waitsAreOnlyWhatNothingElseExplains() {
        assertEquals("SERVER 100, TURN 10, JOB 5", split(115, work(WorkPart.SERVER, "", 0, 100), work(WorkPart.JOB, "", 20, 30), work(WorkPart.TURN, "", 100, 110), work(WorkPart.JOB, "", 110, 115)));
        assertEquals("JOB 20, TURN 10", split(30, work(WorkPart.TURN, "", 0, 30), work(WorkPart.JOB, "", 0, 20)));
        assertEquals("FILE(a) 10", split(10, work(WorkPart.IMAGE, "x.png", 0, 10), work(WorkPart.FILE, "a", 0, 10)), "画像を待つ間も、ほかは進む");
    }

    @Test
    @DisplayName("前後にはみ出した仕事は、中の分だけ数える")
    void cutsWhatIsOutside() { assertEquals("FILE(a) 10", split(10, work(WorkPart.FILE, "a", -20, 300))); }

    @Test
    @DisplayName("論理のフレームは、エンジンの段に分ける。残りは HTML と CSS を読む時間で、初めに置く")
    void sharesAFrameAmongTheStagesOfTheEngine() {
        assertEquals("HTML 10, STYLE 20, LAYOUT 5, PICTURE 15", split(50, frame(0, 50, 20, 5, 15)));
        assertEquals("HTML 5, SCRIPT(a.js) 10, HTML 5, STYLE 20, LAYOUT 5, PICTURE 5", split(50, frame(0, 50, 20, 5, 5, work(WorkPart.SCRIPT, "a.js", 5, 15))));
    }

    @Test
    @DisplayName("段の中で読んだ画像と、スクリプトが組ませた分を、二重に数えない")
    void neverCountsTwice() {
        // 画像を読む 30 ms は、スタイルの段の 40 ms の中にある
        assertEquals("STYLE 10, FILE(big.png) 30, LAYOUT 5, PICTURE 5", split(50, frame(0, 50, 40, 5, 5, work(WorkPart.PICTURE, "big.png", 10, 40))));
        // スクリプトの 40 ms の中で、置き場所を 35 ms 決めた。残りの 10 ms より長い段は、スクリプトの中の分
        assertEquals("SCRIPT(a.js) 40, STYLE 2, LAYOUT 5, PICTURE 3", split(50, frame(0, 50, 2, 38, 3, work(WorkPart.SCRIPT, "a.js", 0, 40))));
    }

    @Test
    @DisplayName("段ごとの合計。平均も、名前ごとの時間も、合計と合う")
    void addsUp() {
        PageTimes.Sums sums = new PageTimes.Sums();
        for (int i = 0; i < 2; i++) sums.add(PageSplit.of(0, 40 * MS, List.of(work(WorkPart.FILE, "a", 0, 10), work(WorkPart.FILE, "b", 20, 40))));
        assertEquals(List.of(new PageTimes.Stage(PageStage.FILE, 30, Map.of("a", 10.0, "b", 20.0)), new PageTimes.Stage(PageStage.REST, 10, Map.of())), sums.stages(2));
        assertEquals(PageStage.FILE, PageTimes.longest(sums.stages(2)).stage());
    }
}
