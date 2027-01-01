package com.nishiyu.enderframelib.devtools.time;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.WorkPart;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.devtools.page.PageReload;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.inspect.Inspector;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ページの時間を集める（EF13-5）。わざと遅くしたページで、遅い段が一番長く出る。 */
class PageWorkTest {
    private static final String ID = "devtools_page_work", PAGE = "worktest:page";

    private final Map<String, String> files = new HashMap<>();
    /** 読むのに時間の掛かるファイル。 */
    private String slowFile = "";
    private SessionContext session;
    private @Nullable PageWork work;

    @BeforeEach
    void start(@TempDir Path folder) {
        SessionTesting.scripts(folder);
        McResourceText.client(name -> {
            String text = files.get(name);
            if (name.equals(slowFile)) pause(80);
            return text == null ? null : SourcedText.own(text, name);
        });
        session = ClientWebManager.getOrCreateSession(ID);
        page("<p>warm up</p><script>1</script>"); // 1 度目は、クラスを読む時間が混ざる
        reload();
    }

    @AfterEach
    void stop() {
        if (work != null) work.stop();
        ClientWebManager.clearSession(ID);
        ClientTemplateManager.clearCache();
        McResourceText.client(null);
        McResourceText.folder(null);
        SessionTesting.scripts(null);
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    private void page(String html) { files.put("worktest:enderframe_ui/page.html", html); }

    /** ページを初めから読み、組む。 */
    private void reload() {
        ClientTemplateManager.clearCache();
        session.work().asked();
        session.post(() -> {
            ClientTemplate template = session.readTemplate(PAGE);
            session.loadTemplate(template, 400, 300);
        });
        SessionTesting.step(session);
    }

    /** 描いたことにする（試験には、描く窓が無い）。 */
    private void draw(long ms) {
        long from = session.work().start(WorkPart.DRAW);
        pause(ms);
        session.work().end(WorkPart.DRAW, "", from);
    }

    private PageTimes.Opening opened() {
        work = new PageWork(session);
        reload();
        draw(1);
        PageTimes.Opening opening = work.take().opening();
        assertNotNull(opening);
        assertTrue(opening.shown());
        assertEquals(opening.ms(), opening.stages().stream().mapToDouble(PageTimes.Stage::ms).sum(), 0.001, "段の合計は、全体と同じ");
        assertEquals(opening.ms(), opening.spans().stream().mapToDouble(PageTimes.Span::ms).sum(), 0.001);
        return opening;
    }

    private static PageTimes.Stage stage(List<PageTimes.Stage> stages, PageStage stage) {
        return stages.stream().filter(each -> each.stage() == stage).findFirst().orElse(new PageTimes.Stage(stage, 0, Map.of()));
    }

    @Test
    @DisplayName("読むのが遅いファイルは、名前つきで一番長く出る（ページの HTML も、ページの中の CSS も）")
    void tellsTheSlowFile() {
        page("<link rel=stylesheet href='worktest:slow.css'><p>text</p>");
        files.put("worktest:slow.css", "p{color:red}");
        slowFile = "worktest:enderframe_ui/page.html";
        PageTimes.Stage longest = PageTimes.longest(opened().stages());
        assertEquals(PageStage.FILE, longest.stage());
        assertEquals(PAGE, longest.names().keySet().iterator().next());
        slowFile = "worktest:slow.css";
        work.stop();
        longest = PageTimes.longest(opened().stages());
        assertEquals(PageStage.FILE, longest.stage());
        assertEquals("worktest:slow.css", longest.names().keySet().iterator().next());
        assertTrue(longest.ms() >= 80 && longest.ms() < 400, longest::toString);
    }

    @Test
    @DisplayName("遅いスクリプトは、ファイルの名前つきで一番長く出る")
    void tellsTheSlowScript() {
        page("<p id=p>text</p><script src='worktest:slow.js'></script>");
        files.put("worktest:slow.js", "var end = Date.now() + 100; while (Date.now() < end) {}");
        PageTimes.Stage longest = PageTimes.longest(opened().stages());
        assertEquals(PageStage.SCRIPT, longest.stage());
        assertTrue(longest.names().get("worktest:slow.js") >= 80, longest::toString); // スクリプトが待つ時計（Date.now）は粗く、測る時計より数 ms 早く進むことがある
    }

    @Test
    @DisplayName("要素の多いページは、エンジンが答えた段の長さのとおりに出る。スクリプトもファイルも、長く出ない")
    void tellsTheManyElements() {
        page("<style>" + ".a .b:nth-child(3n+1) > span{color:red}".repeat(100) + "</style>" + "<div class=a><p class=b><span>some text to lay out</span></p></div>".repeat(1500));
        Inspector.of(session.view()).resetStages();
        PageTimes.Opening opening = opened();
        EngineStages engine = EngineStages.of(session.view());
        PageTimes.Stage longest = PageTimes.longest(opening.stages());
        assertTrue(List.of(PageStage.HTML, PageStage.STYLE, PageStage.LAYOUT, PageStage.PICTURE).contains(longest.stage()), opening::toString);
        assertEquals(engine.boxes(), stage(opening.stages(), PageStage.STYLE).ms(), 0.01);
        assertEquals(engine.layout(), stage(opening.stages(), PageStage.LAYOUT).ms(), 0.01);
        assertEquals(engine.picture(), stage(opening.stages(), PageStage.PICTURE).ms(), 0.01);
    }

    @Test
    @DisplayName("大きい画像を読む時間は、画像の名前つきで一番長く出て、それを含むエンジンの段には数えない")
    void tellsTheLargeImage(@TempDir Path game) throws IOException {
        BufferedImage image = new BufferedImage(1600, 1600, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 1600; y++) for (int x = 0; x < 1600; x++) image.setRGB(x, y, 0xFF000000 | x * 31 ^ y * 17);
        ImageIO.write(image, "png", Files.createDirectories(game.resolve("enderframelib/pages")).resolve("big.png").toFile());
        McResourceText.folder(PageFolder.in(game));
        page("<img src='pages:big.png' width=50 height=50>");
        PageTimes.Opening opening = opened();
        PageTimes.Stage longest = PageTimes.longest(opening.stages());
        assertEquals(PageStage.FILE, longest.stage(), opening::toString);
        assertEquals("pages:big.png", longest.names().keySet().iterator().next());
        assertTrue(stage(opening.stages(), PageStage.STYLE).ms() < longest.ms(), opening::toString);
        PageReload.again(session);
        SessionTesting.step(session);
        draw(1);
        longest = PageTimes.longest(work.take().opening().stages());
        assertEquals("FILE [pages:big.png, worktest:page]", longest.stage() + " " + longest.names().keySet(), "ツールで読み直すと、覚えている画像も読み直す");
    }

    @Test
    @DisplayName("画面がその場でページを結ぶとき（論理の側が空いていれば、Minecraft のスレッドで組む）も、組む時間が段に入る")
    void tellsTheWorkOfAPageThatIsBuiltOnTheSpot() {
        String html = "<style>" + ".a .b:nth-child(3n+1) > span{color:red}".repeat(100) + "</style>" + "<div class=a><p class=b><span>some text to lay out</span></p></div>".repeat(1500);
        work = new PageWork(session);
        Inspector.of(session.view()).resetStages();
        session.work().asked();
        ClientWebManager.initOrBindSession(ID, html, null, 500, 300, true);
        SessionTesting.step(session);
        draw(1);
        PageTimes.Opening opening = work.take().opening();
        EngineStages engine = EngineStages.of(session.view());
        assertEquals(engine.boxes(), stage(opening.stages(), PageStage.STYLE).ms(), 0.05, opening::toString);
        assertEquals(engine.layout(), stage(opening.stages(), PageStage.LAYOUT).ms(), 0.05);
        assertTrue(stage(opening.stages(), PageStage.REST).ms() < opening.ms() * 0.2, opening::toString);
    }

    @Test
    @DisplayName("絵が出るまでの隙間は「ほか」になる。出ないページは、組み終わるまでの時間だけを言う")
    void endsWithTheFirstPicture() {
        work = new PageWork(session);
        reload();
        PageTimes.Opening ready = work.take().opening();
        assertFalse(ready.shown());
        assertTrue(ready.stages().stream().noneMatch(each -> each.stage() == PageStage.DRAW));
        pause(40);
        draw(20);
        PageTimes.Opening shown = work.take().opening();
        assertTrue(shown.shown());
        assertTrue(stage(shown.stages(), PageStage.REST).ms() >= 38, shown::toString);
        assertTrue(stage(shown.stages(), PageStage.DRAW).ms() >= 18, shown::toString);
        draw(1);
        SessionTesting.step(session);
        assertEquals(shown, work.take().opening(), "開いた後の仕事では、変わらない");
    }

    @Test
    @DisplayName("取り寄せた画像は、絵が出た後に届いても、頼んでからの時刻で並べる。前のページの画像は入れない")
    void tellsWhenImagesArrive() {
        work = new PageWork(session);
        long old = session.work().now();
        reload();
        long from = session.work().now();
        draw(1);
        pause(30);
        session.work().end(WorkPart.IMAGE, "https://example.com/late.png", from);
        session.work().end(WorkPart.IMAGE, "https://example.com/old.png", old);
        PageTimes.Opening opening = work.take().opening();
        assertEquals(1, opening.images().size());
        assertEquals("https://example.com/late.png", opening.images().getFirst().image());
        assertTrue(opening.images().getFirst().at() >= opening.ms() + 25, opening::toString);
    }

    @Test
    @DisplayName("出ている間は、種類ごとの平均と数。線を越えた仕事は、内訳つきで残る。開いた分は混ぜない")
    void tellsTheWorkOfAPageThatIsShown() {
        page("<p id=p>text</p><script>var slow = false; function step() { if (slow) { slow = false; var end = Date.now() + 40; while (Date.now() < end) {} } requestAnimationFrame(step); } requestAnimationFrame(step);</script>"
                + "<button id=b onclick=''>b</button><script>document.getElementById('b').addEventListener('click', function() { slow = true; });</script>");
        work = new PageWork(session);
        reload();
        draw(1);
        work.take();
        for (int i = 0; i < 10; i++) SessionTesting.step(session);
        draw(1);
        draw(1);
        PageTimes quiet = work.take();
        assertEquals(List.of(WorkPart.FRAME, WorkPart.DRAW), quiet.lanes().stream().map(PageTimes.Lane::part).toList());
        assertEquals(10, quiet.lanes().getFirst().count());
        assertEquals(2, quiet.lanes().getLast().count());
        for (PageTimes.Lane lane : quiet.lanes()) assertEquals(lane.ms(), lane.stages().stream().mapToDouble(PageTimes.Stage::ms).sum(), 0.001);
        int before = quiet.slowAll();
        session.post(() -> SessionTesting.clickEvent(session.dom()));
        session.post(() -> session.element("b").dispatchEvent(SessionTesting.clickEvent(session.dom())));
        SessionTesting.step(session);
        PageTimes slow = work.take();
        assertEquals(before + 1, slow.slowAll());
        assertEquals(WorkPart.FRAME, slow.slow().getFirst().part());
        assertEquals(PageStage.SCRIPT, slow.slow().getFirst().stages().getFirst().stage());
        assertTrue(slow.slow().getFirst().ms() >= 30, slow::toString);
    }

    @Test
    @DisplayName("やめた後と、初めからは、ページの仕事もエンジンの段も測らない")
    void measuresOnlyWhileAsked() {
        assertFalse(session.work().on());
        work = new PageWork(session);
        reload();
        assertTrue(session.work().on());
        work.stop();
        assertFalse(session.work().on());
        assertEquals(0, session.work().start(WorkPart.FRAME));
        Inspector.of(session.view()).resetStages();
        reload();
        assertEquals(List.of(), Inspector.of(session.view()).stages());
    }

    @Test
    @DisplayName("読み直すものが無くてページが替わらなければ、前に開いた時間のまま")
    void keepsTheLastOpeningWhenNothingWasRead() {
        PageTimes.Opening first = opened();
        pause(20);
        session.work().asked();
        SessionTesting.step(session);
        assertEquals(first, work.take().opening());
        session.post(() -> session.loadLocalHtml("<p>made by Java</p>", 400, 300));
        SessionTesting.step(session);
        PageTimes.Opening made = work.take().opening();
        assertTrue(made.ms() < first.ms() + 20, () -> "頼まれずに替えたページは、替えた仕事の初めから数える: " + made);
        assertNull(PageTimes.longest(List.of()));
    }
}
