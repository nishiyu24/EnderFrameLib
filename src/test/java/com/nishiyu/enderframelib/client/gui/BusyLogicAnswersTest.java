package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executor;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 論理の側が塞がっている間の、画面の問い合わせの答え（EF1-13）。以前は {@code getInputValue} が空文字を、{@code elementBounds} が null を返し、
 * 呼び手は「空の欄」「無い要素」と区別できなかった。
 */
class BusyLogicAnswersTest {

    private static final String SESSION = "busy_logic_answers";
    private static final String PAGE = "<body style='margin:0'><input id='name' value='hello' style='width:150px;height:30px'>"
            + "<textarea id='note'>line</textarea><select id='pick'><option>a</option><option selected>b</option></select><input id='blank'>"
            + "<div id='gem' data-item='minecraft:diamond' style='width:40px;height:40px'>shown</div></body>";

    /** 手で回す論理のスレッドの仕事。 */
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
        load(PAGE);
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(SESSION);
        ClientLogicThreads.use(was);
    }

    private void load(String html) {
        session.post(() -> session.loadLocalHtml(html, 200, 200));
        frame();
    }

    /** 論理の 1 フレームを最後まで進める。 */
    private void frame() {
        ClientWebManager.beginFrame();
        drain();
    }

    private void drain() {
        while (!pending.isEmpty()) pending.poll().run();
    }

    /** 毎フレームの頼みを 1 つ入れたまま、まだ動かさない。 */
    private void busy() {
        ClientWebManager.beginFrame();
        assertTrue(!pending.isEmpty());
    }

    @Test
    @DisplayName("欄の値は、塞がっていても最後の値を返す")
    void fieldValuesAreKept() {
        busy();
        assertEquals("hello", screen.getInputValue("name"));
        assertEquals("line", screen.getTextareaValue("note"));
        assertEquals("b", screen.getInputValue("pick"));
    }

    @Test
    @DisplayName("打った文字は、次のフレームを待たずに最後の値になる")
    void typedTextIsKept() {
        screen.focusWebInput("name", "hi");
        drain();
        screen.charTyped('!', 0);
        busy();
        assertEquals("hi!", screen.getInputValue("name"));
    }

    @Test
    @DisplayName("Java やスクリプトが入れた値も、最後の値になる")
    void assignedValuesAreKept() {
        screen.setInputValue("name", "set");
        drain();
        busy();
        assertEquals("set", screen.getInputValue("name"));
    }

    @Test
    @DisplayName("後から足した欄も、塞がっていても読める")
    void addedFieldsAreKept() {
        session.post(() -> session.dom().querySelector("body").setInnerHTML("<p><input id='late' value='added'></p>"));
        frame();
        busy();
        assertEquals("added", screen.getInputValue("late"));
    }

    @Test
    @DisplayName("空の欄は空文字、読める値が無ければ null で、塞がっていても答えが変わらない")
    void emptyAndMissingAreDifferent() {
        for (int i = 0; i < 2; i++) {
            assertEquals("", screen.getInputValue("blank"));
            assertNull(screen.getInputValue("nothing"));
            busy();
        }
    }

    @Test
    @DisplayName("ホイールは、塞がっていても、下に一覧があればページの物（ページの全体がスクロールしなくても）")
    void theWheelBelongsToTheListUnderIt() {
        for (String body : List.of("margin:0;overflow:hidden", "margin:0")) {
            load("<body style='" + body + "'><div style='height:100px;overflow:auto'><div style='height:900px'></div></div><p>x</p></body>");
            busy();
            assertTrue(session.input().wheel(50, 50, 0, -1), body);
            assertFalse(session.input().wheel(50, 150, 0, -1), body + ": 一覧の外");
            drain();
        }
    }

    @Test
    @DisplayName("欄でない要素は、塞がっている間、前に読めた文字を返す")
    void otherElementsAnswerWhatWasReadBefore() {
        assertEquals("shown", screen.getInputValue("gem"));
        busy();
        assertEquals("shown", screen.getInputValue("gem"));
    }

    @Test
    @DisplayName("ページを替えたら、前のページの値を返さない")
    void anotherPageForgetsTheValues() {
        assertEquals("shown", screen.getInputValue("gem"));
        load("<input id='other' value='x'>");
        busy();
        assertNull(screen.getInputValue("name"));
        assertNull(screen.getInputValue("gem"));
        assertEquals("x", screen.getInputValue("other"));
    }

    @Test
    @DisplayName("受け手つきの口は、待っている変更を済ませた後の値を 1 度だけ渡す")
    void theReceiverGetsTheValueAfterQueuedChanges() {
        List<String> got = new ArrayList<>();
        screen.setInputValue("name", "queued"); // まだ動いていない
        screen.readInputValue("name", got::add);
        screen.readInputValue("nothing", got::add);
        screen.setInputValue("name", "later");
        assertEquals("hello", screen.getInputValue("name"));
        assertEquals(List.of(), got);
        drain();
        assertEquals(Arrays.asList("queued", null), got);
        drain();
        assertEquals(2, got.size());
    }

    @Test
    @DisplayName("読む前に画面を閉じたら、受け手には null を渡す（黙って捨てない）")
    void theReceiverIsToldWhenTheScreenClosesFirst() {
        List<String> got = new ArrayList<>();
        screen.readInputValue("name", got::add);
        ClientWebManager.clearSession(SESSION);
        drain();
        screen.readInputValue("name", got::add);
        assertEquals(Arrays.asList(null, null), got);
    }

    @Test
    @DisplayName("閉じた画面の値を読んでも、セッションを作り直さない")
    void readingAClosedScreenDoesNotReviveIt() {
        ClientWebManager.clearSession(SESSION);
        assertNull(screen.getInputValue("name"));
        assertNull(ClientWebManager.getSession(SESSION));
    }

    @Test
    @DisplayName("要素の外形と、レシピのアイテムも、塞がっている間は前の答えを返す")
    void boundsAndIngredientsAreKept() {
        var box = screen.elementBounds("gem");
        assertNotNull(box);
        double x = box.getX() + 5, y = box.getY() + 5;
        List<String> specs = WebRecipeViewerBridge.ingredientSpecsAt(SESSION, x, y);
        assertEquals(List.of("item:minecraft:diamond"), specs);
        busy();
        var kept = screen.elementBounds("gem");
        assertNotNull(kept, "無い要素と区別できない");
        assertEquals(box.getY(), kept.getY());
        assertEquals(specs, WebRecipeViewerBridge.ingredientSpecsAt(SESSION, x, y));
        assertNull(screen.elementBounds("nothing"));
    }
}
