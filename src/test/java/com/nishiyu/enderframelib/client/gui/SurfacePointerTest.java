package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.SurfaceHit;
import com.nishiyu.enderframelib.client.UiEventFixture;
import com.nishiyu.enderframelib.client.gui.SurfacePointer.Key;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ワールドの面のポインター（EF5-1）: 1 tick ごとの照準の点とキーの押下から、ページに何が届くか。 */
public class SurfacePointerTest {
    private static final String PAGE = "surface_pointer", OTHER = "surface_pointer_other";
    private static final String HTML = "<style>*{box-sizing:border-box}</style>"
            + "<button id=b style='position:absolute;left:0;top:0;width:100px;height:50px'>b</button>"
            + "<input id=t style='position:absolute;left:0;top:60px;width:100px;height:30px'>"
            + "<input id=r type=range min=0 max=100 value=10 style='position:absolute;left:150px;top:0;width:100px;height:20px'>"
            + "<div id=list style='position:absolute;left:150px;top:60px;width:100px;height:100px;overflow:auto'><div style='height:300px'></div></div>"
            + "<div id=cut style='position:absolute;left:260px;top:60px;width:100px;height:100px;overflow:hidden'><div style='height:300px'></div></div>"
            + "<div id=strip style='position:absolute;left:0;top:180px;width:100px;height:50px;overflow-x:auto;overflow-y:hidden'><div style='width:300px;height:200px'></div></div>"
            + "<div id=zoom onwheel=zoomed style='position:absolute;left:260px;top:180px;width:100px;height:50px'><i>z</i></div>";
    private static final Key UP = new Key(0, false, false), TAP = new Key(1, false, false), PRESS = new Key(1, true, false), HELD = new Key(0, true, false);
    /** キーボードのキー: 押し続けると、繰り返しも押した回数に入る。 */
    private static final Key KEYBOARD = new Key(1, true, true), KEYBOARD_UP = new Key(0, false, true);

    private final UiEventFixture page = new UiEventFixture(PAGE);
    private final List<SurfaceHit> edited = new ArrayList<>();
    private final SurfacePointer pointer = new SurfacePointer(edited::add);

    @BeforeEach
    void load() {
        page.load(HTML);
        page.record(page.node("b"), "b", "mousedown", "click", "mouseleave");
        page.record(page.node("r"), "r", "change");
    }

    @AfterEach
    void close() {
        page.close();
        ClientWebManager.clearSession(OTHER);
    }

    private static SurfaceHit at(double x, double y) { return new SurfaceHit(PAGE, x, y, null, 3); }

    private SurfaceHit on(String id) {
        double[] c = page.center(id);
        return at(c[0], c[1]);
    }

    private long count(String event) { return page.log().stream().filter(event::equals).count(); }

    @Test
    void aTapPressesOnce() {
        assertTrue(pointer.tick(on("b"), null, TAP, UP));
        assertFalse(pointer.holding(), "離している");
        assertEquals(1, count("b:click"));
        assertTrue(pointer.tick(on("b"), null, UP, TAP), "使用のキーでも押せる");
        assertEquals(2, count("b:click"));
    }

    @Test
    void tapsFasterThanATickAllArrive() {
        pointer.tick(on("b"), null, new Key(3, false, false), UP);
        assertEquals(3, count("b:click"));
        pointer.tick(on("b"), null, PRESS, UP);
        pointer.tick(on("b"), on("b"), PRESS, UP); // 前の tick から押していて、間に離してまた押した
        assertTrue(pointer.holding());
        assertEquals(4, count("b:click"), "前の押下は離したことになる");
        pointer.tick(on("b"), on("b"), UP, UP);
        assertEquals(5, count("b:click"));
    }

    @Test
    void aHeldKeyboardKeyPressesOnce() {
        for (int i = 0; i < 5; i++) pointer.tick(on("b"), pointer.held(), KEYBOARD, UP);
        pointer.tick(on("b"), pointer.held(), KEYBOARD_UP, UP);
        assertEquals(1, count("b:mousedown"));
        assertEquals(1, count("b:click"));
    }

    @Test
    void aKeyHeldFromTheWorldDoesNotPressThePageItReaches() {
        pointer.tick(null, null, new Key(0, true, true), UP); // 掘っている
        assertFalse(pointer.tick(on("b"), null, KEYBOARD, UP));
        assertFalse(pointer.tick(on("b"), null, HELD, UP));
        assertEquals(0, count("b:mousedown"));

        pointer.interrupt(); // 画面が開いて閉じた。キーは押したまま
        assertFalse(pointer.tick(on("b"), null, KEYBOARD, UP));
        assertEquals(0, count("b:mousedown"));
    }

    @Test
    void lettingGoOutsideThePageIsNotAClick() {
        pointer.tick(on("b"), null, PRESS, UP);
        pointer.tick(null, at(-40, 20), HELD, UP);
        assertTrue(pointer.holding(), "外へ出ても、離すまではワールドに効かない");
        pointer.tick(null, at(-40, 20), UP, UP);
        assertFalse(pointer.holding());
        assertEquals(1, count("b:mouseleave"));
        assertEquals(0, count("b:click"));

        pointer.tick(on("b"), null, PRESS, UP);
        pointer.tick(null, null, UP, UP); // 面を向いていない
        assertEquals(0, count("b:click"));
        pointer.tick(on("b"), null, TAP, UP);
        assertEquals(1, count("b:click"), "次の押下は普通に届く");
    }

    @Test
    void aSliderFollowsBeyondTheEdgeOfThePage() {
        pointer.tick(on("r"), null, PRESS, UP);
        pointer.tick(null, at(900, 10), HELD, UP);
        assertEquals("100", SessionTesting.read(ClientWebManager.getSession(PAGE), () -> ((HTMLInputElement) page.node("r")).getValue()), "離す前から付いてくる");
        pointer.tick(null, at(900, 10), UP, UP);
        assertEquals("100", page.node("r").getAttribute("value"));
        assertEquals(1, count("r:change"));
    }

    @Test
    void theOtherKeyDoesNotInterruptAPress() {
        pointer.tick(on("b"), null, PRESS, UP);
        pointer.tick(on("b"), on("b"), HELD, PRESS);
        pointer.tick(on("b"), on("b"), HELD, UP);
        assertEquals(1, count("b:mousedown"));
        assertEquals(0, count("b:click"));
        pointer.tick(on("b"), on("b"), UP, UP);
        assertEquals(1, count("b:click"));
    }

    @Test
    void movingStraightToAnotherPageLeavesTheFirst() {
        ClientWebManager.getOrCreateSession(OTHER).loadLocalHtml("<p>x</p>", 100, 100);
        pointer.tick(on("b"), null, UP, UP);
        pointer.tick(new SurfaceHit(OTHER, 5, 5, null, 3), null, UP, UP);
        assertEquals(1, count("b:mouseleave"));
    }

    @Test
    void aScreenThatOpensEndsThePress() {
        pointer.tick(on("b"), null, PRESS, UP);
        pointer.interrupt();
        assertFalse(pointer.holding());
        assertEquals(0, count("b:click"));
        pointer.tick(on("b"), null, UP, UP);
        pointer.tick(on("b"), null, TAP, UP);
        assertEquals(1, count("b:click"));
    }

    @Test
    void theKeyStaysWithThePageEvenIfThePageCloses() {
        pointer.tick(on("b"), null, PRESS, UP);
        ClientWebManager.clearSession(PAGE);
        pointer.tick(null, null, HELD, UP);
        assertTrue(pointer.holding(), "閉じたページの後ろのブロックを、続けて掘らない");
        pointer.tick(null, null, UP, UP);
        assertFalse(pointer.holding());
    }

    @Test
    void aTextFieldOpensForTypingAfterTheKeyIsLetGo() {
        SurfaceHit field = on("t");
        pointer.tick(field, null, UP, PRESS);
        page.step();
        pointer.tick(field, field, UP, HELD);
        assertEquals(List.of(), edited, "押している間は、なぞって選べる");
        pointer.tick(field, field, UP, UP);
        page.step();
        pointer.tick(field, null, UP, UP);
        assertEquals(List.of(field), edited);
        pointer.tick(field, null, UP, UP);
        assertEquals(1, edited.size(), "1 回だけ開く");

        page.node("t").blur();
        page.step();
        pointer.tick(on("b"), null, TAP, UP);
        for (int i = 0; i < 8; i++) {
            page.step();
            pointer.tick(on("b"), null, UP, UP);
        }
        assertEquals(1, edited.size(), "ボタンを押しても開かない");
    }

    @Test
    void theWheelStaysWithAListEvenAtItsEnd() {
        SurfaceHit list = on("list");
        SessionContext s = ClientWebManager.getSession(PAGE);
        assertTrue(SurfacePointer.wheel(list, 0, -1));
        double now = s.nowMs();
        for (int i = 0; i < 40; i++) {
            assertTrue(SurfacePointer.wheel(list, 0, -1), "端でもページの物: " + i);
            SessionTesting.step(s, now += 100);
        }
        assertEquals(200, SessionTesting.read(s, () -> page.node("list").getScrollTop()), 0.5);
    }

    @Test
    void theWheelGoesBackToTheHotbarWhereNothingScrolls() {
        assertFalse(SurfacePointer.wheel(on("b"), 0, -1), "ボタンの上");
        assertFalse(SurfacePointer.wheel(on("cut"), 0, -1), "切り取るだけの箱の上");
        assertFalse(SurfacePointer.wheel(on("list"), -1, 0), "縦の一覧の上で横へ");
        assertFalse(SurfacePointer.wheel(on("strip"), 0, 1), "横の帯の上で縦へ");
        assertTrue(SurfacePointer.wheel(on("strip"), 1, 0), "横の帯の上で横へ（端）");
        assertTrue(SurfacePointer.wheel(on("zoom"), 0, -1), "onwheel の動作のある所");
    }

    @Test
    void aPageThatOverflowsScrollsUnlessItsBodyForbidsIt() {
        page.load("<div style='height:2000px'></div>");
        for (int i = 0; i < 2; i++) assertTrue(SurfacePointer.wheel(at(50, 50), 0, 1), "上の端でも、長いページの物");
        page.load("<style>body{overflow:hidden}</style><div style='height:2000px'></div>");
        assertFalse(SurfacePointer.wheel(at(50, 50), 0, 1), "スクロールさせないページ");
    }

    /** タッチパッド: Minecraft は 1 目盛り溜まるごとに、最後の細かい量だけを知らせる。 */
    @Test
    void aFineWheelMovesAWholeNotchPerNotice() {
        SessionContext s = ClientWebManager.getSession(PAGE);
        SurfaceHit list = on("list");
        SurfacePointer.wheel(list, 0, -1);
        double now = s.nowMs();
        for (int i = 0; i < 20; i++) SessionTesting.step(s, now += 100);
        double notch = SessionTesting.read(s, () -> page.node("list").getScrollTop());
        SurfacePointer.wheel(list, 0, -0.1);
        for (int i = 0; i < 20; i++) SessionTesting.step(s, now += 100);
        assertEquals(2 * notch, SessionTesting.read(s, () -> page.node("list").getScrollTop()), 0.5);
        assertTrue(notch > 10);
    }
}
