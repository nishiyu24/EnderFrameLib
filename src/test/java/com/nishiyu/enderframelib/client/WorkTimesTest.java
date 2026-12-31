package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.media.ImageNames;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ページのための仕事の時間を知らせる口（EF13-5）。 */
class WorkTimesTest {
    private static final String ID = "work_times:page";
    private static final Map<String, String> FILES = Map.of("worktimes:enderframe_ui/page.html", "<link rel=stylesheet href='worktimes:page.css'><p data-bind=gold>0</p><script src='worktimes:page.js'></script>",
            "worktimes:page.css", "p{color:red}", "worktimes:page.js", "setTimeout(function() {}, 0)");

    /** 届いた知らせの順。 */
    private final List<String> heard = new ArrayList<>();
    private final WorkListener listener = new WorkListener() {
        @Override public void asked(long at) { heard.add("asked"); }

        @Override public void loaded(long at) { heard.add("loaded"); }

        @Override public void starts(WorkPart part) { heard.add("+" + part); }

        @Override
        public void ended(WorkPart part, String what, long from, long until) {
            assertTrue(from > 0 && from <= until, part + " " + what);
            heard.add(part + (what.isEmpty() ? "" : " " + what));
        }
    };
    private SessionContext session;

    @BeforeEach
    void start(@TempDir Path folder) {
        SessionTesting.scripts(folder);
        McResourceText.client(name -> FILES.containsKey(name) ? SourcedText.own(FILES.get(name), name) : null);
        session = ClientWebManager.getOrCreateSession(ID);
    }

    @AfterEach
    void stop() {
        ClientWebManager.clearSession(ID);
        ClientTemplateManager.clearCache();
        McResourceText.client(null);
        SessionTesting.scripts(null);
    }

    private void open() { session.post(() -> session.loadTemplate(session.readTemplate("worktimes:page"), 200, 100)); }

    @Test
    @DisplayName("聞く物が無ければ、時計を読まず（始まりの時刻が 0）、頼まれた仕事も包まない")
    void costsNothingWhileNothingListens() {
        WorkTimes work = session.work();
        assertFalse(work.on());
        assertEquals(0, work.now());
        assertEquals(0, work.start(WorkPart.FRAME));
        Runnable job = () -> { };
        assertSame(job, work.timed(WorkPart.JOB, job));
        work.listen(listener);
        work.stop(listener);
        open();
        SessionTesting.step(session);
        assertEquals(List.of(), heard);
        work.listen(listener);
        work.end(WorkPart.DRAW, "", 0);
        assertEquals(List.of(), heard, "始まりを測っていない仕事は、知らせない");
    }

    @Test
    @DisplayName("ページを開く仕事が、ファイルとスクリプトの名前つきで、始まりと終わりの対で届く")
    void tellsTheWorkOfOpeningAPage() {
        session.work().listen(listener);
        open();
        session.stateStore().set("gold", 5);
        SessionTesting.step(session);
        List<String> done = heard.stream().filter(each -> !each.startsWith("+")).toList();
        assertEquals(List.of("TURN", "FILE worktimes:page", "loaded"), done.subList(0, 3));
        assertTrue(done.indexOf("loaded") < done.indexOf("FILE worktimes:page.css") && done.indexOf("FILE worktimes:page.css") < done.indexOf("SCRIPT worktimes:page.js"), done::toString);
        assertEquals(List.of(done.indexOf("SCRIPT worktimes:page.js") - 1), IntStream.range(0, done.size()).filter(at -> done.get(at).equals("SCRIPT Rhino")).boxed().toList(), () -> "初めのスクリプトの前に、JavaScript を動かす用意を 1 度だけ: " + done);
        assertTrue(done.contains("VALUES") && done.contains("JOB") && done.contains("SCRIPT a timer"), done::toString);
        assertEquals("FRAME", done.getLast());
        for (WorkPart part : List.of(WorkPart.FILE, WorkPart.JOB, WorkPart.FRAME, WorkPart.SCRIPT, WorkPart.VALUES)) {
            assertEquals(heard.stream().filter(("+" + part)::equals).count(), done.stream().filter(each -> each.split(" ")[0].equals(part.name())).count(), part.name());
        }
    }

    @Test
    @DisplayName("サーバーに頼んでから届くまでを、1 度だけ知らせる。頼み直しても、初めに頼んだ時刻から。頼まずに届いたページでは知らせない")
    void tellsTheWaitForTheServer() {
        session.sync().received(1, null, 100, 100);
        session.work().listen(listener);
        session.sync().received(2, "mymod:page", 100, 200);
        assertEquals(List.of("asked", "FILE mymod:page"), heard);
        heard.clear();
        session.sync().request();
        session.sync().request();
        long now = System.nanoTime();
        session.sync().received(3, null, now, now);
        session.sync().received(4, null, now, now);
        assertEquals(List.of("+SERVER", "SERVER", "asked", "asked"), heard);
    }

    @Test
    @DisplayName("待っている画像は、届いたものだけを 1 度ずつ知らせる。描くたびに待っていると言われても、初めの時刻から")
    void tellsWhenAnImageArrives() {
        ImageNames names = session.files().images(ID);
        names.waits("early.png");
        session.work().listen(listener);
        names.waits("a.png");
        names.waits("b.png");
        names.waits("a.png");
        names.arrived("b.png"::equals);
        names.arrived(src -> true);
        assertEquals(List.of("IMAGE a.png"), heard);
        assertEquals("pixels", names.reading("pack.png", () -> "pixels"));
        assertEquals(List.of("IMAGE a.png", "+PICTURE", "PICTURE pack.png"), heard);
    }

    @Test
    @DisplayName("聞く物は何度足しても 1 つで、やめた物のほかは続く")
    void listenersComeAndGo() {
        List<String> other = new ArrayList<>();
        WorkListener second = (part, what, from, until) -> other.add(part.name());
        WorkTimes work = session.work();
        work.listen(listener);
        work.listen(listener);
        work.listen(second);
        work.end(WorkPart.DRAW, "", work.start(WorkPart.DRAW));
        assertEquals(List.of("+DRAW", "DRAW"), heard);
        work.stop(listener);
        work.end(WorkPart.DRAW, "", work.start(WorkPart.DRAW));
        assertEquals(List.of("+DRAW", "DRAW"), heard);
        assertEquals(List.of("DRAW", "DRAW"), other);
    }
}
