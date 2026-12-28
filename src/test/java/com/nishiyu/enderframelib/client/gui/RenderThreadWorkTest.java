package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 描画のスレッドで動く論理の仕事の数（EF3-11）。論理のスレッドは手で回すので、{@code pending} を通らずに動いた仕事が、描画のスレッドで動いた仕事
 * （{@code SessionStats#answered}）。
 */
class RenderThreadWorkTest {

    private static final String SESSION = "render_thread_work";
    /** 押せる物、押せない物、当たらない物。どれも 40×20 で、10 px 空けて横に並ぶ。 */
    private static final List<String> THINGS = List.of("<div id='plain' style='background:#333'></div>", "<div id='text'>text</div>", "<div id='action' onclick='go'></div>",
            "<button id='button'>b</button>", "<button id='off' disabled>d</button>", "<input id='input' value='x'>",
            "<div id='scroll' style='overflow:auto'><p style='height:200px'>s</p></div>", "<div id='through' style='pointer-events:none'></div>");
    private static final String PAGE = "<style>body{margin:0}body>*{position:absolute;top:0;width:40px;height:20px;box-sizing:border-box;margin:0}</style>"
            + "<aside id='side' style='top:50px'></aside>" + String.join("", THINGS);

    private final ArrayDeque<Runnable> pending = new ArrayDeque<>();
    private Executor was;
    private SessionContext session;
    private AbstractEnderScreen screen;

    @BeforeEach
    void open() {
        was = ClientLogicThreads.executor();
        ClientLogicThreads.use(pending::add);
        screen = new AbstractEnderScreen(Component.literal("probe"), SESSION);
        session = ClientWebManager.getSession(SESSION);
        session.post(() -> session.loadLocalHtml(PAGE, 500, 100));
        for (int i = 0; i < THINGS.size(); i++) {
            int at = i;
            session.post(() -> session.element(id(at)).getStyle().setProperty("left", at * 50 + "px"));
        }
        frame();
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(SESSION);
        ClientLogicThreads.use(was);
    }

    private static String id(int thing) {
        String html = THINGS.get(thing);
        return html.substring(html.indexOf("id='") + 4, html.indexOf('\'', html.indexOf("id='") + 4));
    }

    private void frame() {
        ClientWebManager.beginFrame();
        drain();
    }

    private void drain() {
        while (!pending.isEmpty()) pending.poll().run();
    }

    private void moveSide(int x) {
        session.post(() -> session.element("side").getStyle().setProperty("left", x + "px"));
    }

    private List<Rect2i> zones() {
        return WebRecipeViewerBridge.exclusionZones(session, new WebViewport());
    }

    @Test
    @DisplayName("動く頁に毎フレーム聞いても、描画のスレッドで作る答えは初めの 1 度だけ。答えは確定したフレームのもの")
    void questionsAskedEveryFrameAreAnsweredBeforehand() {
        long before = -1;
        for (int i = 0; i < 100; i++) {
            moveSide(i);
            frame();
            assertEquals(i, zones().get(0).getX(), "除外の範囲");
            assertEquals(i, screen.elementBounds("side").getX(), "要素の箱");
            assertEquals("x", screen.getInputValue("input"));
            assertEquals("text", screen.getInputValue("text"));
            WebRecipeViewerBridge.ingredientSpecsAt(SESSION, 5, 5);
            assertEquals("§b<div> §e#plain§a", WebDevTools.inspect(session, 5, 5).lines().get(0));
            if (i == 0) before = session.stats().answered();
        }
        assertEquals(before, session.stats().answered(), "描画のスレッドで答えを作り直した");
        assertTrue(before <= 5, "聞いた問いは 5 つ: " + before);
    }

    @Test
    @DisplayName("聞かなくなった問いは、答え直さない。また聞いたら、今の答えを返す")
    void forgottenQuestionsCostNothing() {
        int[] asked = new int[1];
        java.util.function.Supplier<Integer> question = () -> ++asked[0];
        session.answerOrLast("q", question);
        for (int i = 0; i < 50; i++) {
            moveSide(i);
            frame();
        }
        int kept = asked[0];
        assertTrue(kept < 20, "聞かれないまま " + kept + " 回答え直した");
        assertEquals(kept + 1, session.answerOrLast("q", question));
    }

    @Test
    @DisplayName("ポインターの移動・離す・離れるは、描画のスレッドで動かさない")
    void inputsWithoutAReplyAreHandedOver() {
        List<String> events = new ArrayList<>();
        session.post(() -> {
            for (String type : List.of("mouseup", "click", "mouseout")) session.element("plain").addEventListener(type, e -> events.add(type));
        });
        frame();
        session.input().press(5, 5, 0);
        events.clear();
        long before = session.stats().answered();
        session.input().hover(6, 6);
        session.input().release(7, 7, 0);
        session.input().leave();
        assertEquals(before, session.stats().answered());
        assertEquals(List.of(), events);
        drain();
        assertEquals(List.of("mouseup", "click", "mouseout"), events, "入れた順に届く");
    }

    @Test
    @DisplayName("動かしたポインターの頁は、そのフレームのうちに組み直しを頼む")
    void aMoveIsComposedInTheSameFrame() {
        frame();
        long before = session.stats().logicFrames();
        session.input().hover(6, 6);
        session.seen(); // 描く側
        drain();
        assertEquals(before + 1, session.stats().logicFrames());
    }

    @Test
    @DisplayName("押した答えは、論理の側が塞がっていても変わらない")
    void aPressIsAnsweredTheSameWhileBusy() {
        for (int i = 0; i <= THINGS.size(); i++) { // 最後は、何も無い所
            double x = i * 50 + 20;
            String what = i < THINGS.size() ? id(i) : "何も無い所";
            boolean idle = session.input().press(x, 10, 0);
            session.input().release(x, 10, 0);
            frame();
            moveSide(i); // 仕事が 1 つ列にある
            assertTrue(!pending.isEmpty());
            long before = session.stats().answered();
            assertEquals(idle, session.input().press(x, 10, 0), what);
            assertEquals(before, session.stats().answered(), "塞がっている");
            session.input().release(x, 10, 0);
            frame();
        }
    }

    @Test
    @DisplayName("ホイールの答えは、スクロールする箱の上なら、塞がっていても使ったになる")
    void aWheelIsAnsweredTheSameWhileBusy() {
        for (String id : List.of("plain", "scroll", "button")) {
            double x = THINGS.indexOf(THINGS.stream().filter(t -> t.contains("'" + id + "'")).findFirst().orElseThrow()) * 50 + 20;
            boolean idle = session.input().wheel(x, 10, 0, -1);
            frame();
            moveSide(0);
            assertEquals(idle, session.input().wheel(x, 10, 0, -1), id);
            frame();
        }
    }
}
