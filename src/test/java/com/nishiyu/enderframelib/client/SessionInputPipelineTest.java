package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * STRUCTURE_PLAN T3（S4）: GUI 画面とワールド内で、同じ入力が同じ順序で DOM に届くことを確かめる。
 *
 * <p>ホスト側の仕事は座標変換と GUI 固有のポリシーだけ。押下・解放・クリック合成・ホイール・
 * テキスト編集は {@link SessionInput} の 1 本の経路を通るため、どちらのホストでも結果が一致する。</p>
 */
public class SessionInputPipelineTest {

    private static final String HTML = "<div id=\"stage\" style=\"width:300px;height:300px\">"
            + "<button id=\"btn\" onclick=\"go\" style=\"width:100px;height:40px\">Go</button>"
            + "<input id=\"box\" type=\"checkbox\" onchange=\"toggled\" style=\"width:40px;height:40px\">"
            + "<input id=\"vol\" type=\"range\" min=\"0\" max=\"100\" value=\"10\" style=\"width:200px;height:20px\">"
            + "<div id=\"pane\" onwheel=\"wheel\" style=\"width:100px;height:50px\"></div>"
            + "<input id=\"name\" type=\"text\" oninput=\"typed\" onchange=\"done\" style=\"width:120px;height:30px\">"
            + "</div>";

    @Test
    @DisplayName("GUI とワールド内で同じポインタ・ホイール・テキスト編集が同じ順序で DOM に届く")
    void guiAndWorldShareTheSameInputPipeline() {
        List<String> worldLog;
        boolean worldChecked;
        String worldRangeValue;
        String worldNameValue;

        try (UiEventFixture world = new UiEventFixture("pipeline-world")) {
            world.load(HTML);
            recordEvents(world);
            runSequence(new HostDriver(world, null));

            worldLog = new ArrayList<>(world.log());
            worldChecked = world.node("box").hasAttribute("checked");
            worldRangeValue = world.node("vol").getAttribute("value");
            worldNameValue = world.node("name").getAttribute("value");
        }

        EnderScreenDelegate guiDelegate = new EnderScreenDelegate("pipeline-gui");
        List<String> guiLog;
        boolean guiChecked;
        String guiRangeValue;
        String guiNameValue;

        try (UiEventFixture gui = new UiEventFixture("pipeline-gui")) {
            // デリゲートのコンストラクタがグローバルなコールバックを差し替えるため、記録役を戻す。
            gui.attachActionRecorder();
            gui.load(HTML);
            recordEvents(gui);
            runSequence(new HostDriver(gui, guiDelegate));

            guiLog = new ArrayList<>(gui.log());
            guiChecked = gui.node("box").hasAttribute("checked");
            guiRangeValue = gui.node("vol").getAttribute("value");
            guiNameValue = gui.node("name").getAttribute("value");
        } finally {
            guiDelegate.onClose();
        }

        assertEquals(worldLog, guiLog, "GUI とワールド内で DOM イベントの順序が違う");
        assertTrue(worldChecked, "ワールド内でチェックボックスが切り替わっていない");
        assertEquals(worldChecked, guiChecked, "GUI とワールド内でチェックボックスの結果が違う");
        assertNotNull(worldRangeValue, "ワールド内でレンジの値が入っていない");
        assertEquals(worldRangeValue, guiRangeValue, "GUI とワールド内でレンジの値が違う");
        assertEquals("a", worldNameValue);
        assertEquals(worldNameValue, guiNameValue, "GUI とワールド内でテキスト入力の結果が違う");
    }

    @Test
    @DisplayName("変換の途中の文字は欄に出るだけで、確定した文字だけが値に入る（終わりの知らせが、確定した文字の前でも後でも）")
    void theTextBeingConvertedDoesNotStay() {
        try (UiEventFixture page = new UiEventFixture("composing")) {
            page.load("<input id=\"name\" type=\"text\" style=\"width:120px;height:30px\">");
            page.click("name", UiEventFixture.MC_LEFT);
            SessionContext session = ClientWebManager.getOrCreateSession(page.sessionId());
            SessionInput input = session.input();
            page.record(page.node("name"), "name", "compositionstart", "compositionend");

            input.composing("に", 1);
            input.composing("にほん", 3);
            page.step();
            assertEquals("にほん", session.view().input().edit().orElseThrow().composition());
            input.composing(null, 0); // SDL: 終わりの知らせが先に来る
            input.text("日本");
            input.composing("ご", 1);
            input.text("語"); // GLFW: 確定した文字が先に来る
            input.composing(null, 0);
            input.composing(null, 0);
            page.step();

            assertEquals("日本語", page.node("name").getAttribute("value"));
            assertEquals(List.of("name:compositionstart", "name:compositionend", "name:compositionstart", "name:compositionend"), page.log());
        }
    }

    @Test
    @DisplayName("文字の欄の change は、打ってから欄を離れたときに、1 回だけ届く。打っていない・元に戻した・もう届いたときは届かない（EF5-9）")
    void aTextFieldTellsItsChangeWhenItIsLeft() {
        try (UiEventFixture page = new UiEventFixture("field-change")) {
            page.load("<input id=name value=x data-forward=change data-forward-action=rename style='width:120px;height:30px'><textarea id=note style='width:120px;height:30px'></textarea>"
                    + "<button id=btn style='width:100px;height:40px'>Go</button>");
            SessionInput input = ClientWebManager.getOrCreateSession(page.sessionId()).input();
            page.record(page.node("name"), "name", "change", "blur", "focusout");
            page.record(page.node("note"), "note", "change");

            page.click("name", UiEventFixture.MC_LEFT);
            page.click("btn", UiEventFixture.MC_LEFT);
            page.step();
            assertEquals(List.of("name:focusout", "name:blur"), changes(page), "打っていない");

            page.click("name", UiEventFixture.MC_LEFT);
            input.text("a");
            page.step();
            page.click("note", UiEventFixture.MC_LEFT);
            page.step();
            assertEquals(List.of("name:change", "name:focusout", "name:blur"), changes(page), "打って離れた");

            input.text("b");
            page.click("name", UiEventFixture.MC_LEFT);
            input.text("c");
            press(input, org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER);
            page.click("btn", UiEventFixture.MC_LEFT);
            page.step();
            assertEquals(List.of("note:change", "name:change", "name:focusout", "name:blur"), changes(page), "Enter で届いたら、離れても届かない");

            page.click("name", UiEventFixture.MC_LEFT);
            press(input, org.lwjgl.glfw.GLFW.GLFW_KEY_END); // 続けて押すと、語が選ばれる
            input.text("d");
            press(input, org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE);
            page.click("btn", UiEventFixture.MC_LEFT);
            page.step();
            assertEquals(List.of("name:focusout", "name:blur"), changes(page), "元に戻した");
        }
    }

    @Test
    @DisplayName("id の無い欄でも、打った値・選んだ値が data-model の鍵に入る（EF5-9）")
    void aFieldNeedsNoIdForItsModel() {
        try (UiEventFixture page = new UiEventFixture("field-model")) {
            page.load("<label id=a><input data-model=name style='width:120px;height:30px'></label><label id=b><input type=checkbox data-model=shared> x</label>");
            SessionContext session = ClientWebManager.getOrCreateSession(page.sessionId());
            page.click("b", UiEventFixture.MC_LEFT);
            page.click("a", UiEventFixture.MC_LEFT);
            session.input().text("home");
            page.step();
            assertEquals("home true", session.stateStore().get("name") + " " + session.stateStore().get("shared"));
        }
    }

    private static void press(SessionInput input, int key) {
        input.key(key, 0, 0, true, false);
        input.key(key, 0, 0, false, false);
    }

    private static List<String> changes(UiEventFixture page) {
        List<String> out = page.log().stream().filter(line -> line.matches("n\\w+:.*")).toList();
        page.log().clear();
        return out;
    }

    @Test
    @DisplayName("label のクリックは GUI とワールド内で同じ既定動作（for 先のコントロール）になる")
    void labelClicksDelegateTheSameWay() {
        String html = "<div id=\"stage\" style=\"width:300px;height:300px\">"
                + "<label id=\"lbl\" for=\"box2\" style=\"width:100px;height:30px;display:block\">Toggle</label>"
                + "<input id=\"box2\" type=\"checkbox\" onchange=\"toggled2\" style=\"width:40px;height:40px\">"
                + "</div>";

        List<String> worldLog;
        boolean worldChecked;

        try (UiEventFixture world = new UiEventFixture("label-world")) {
            world.load(html);
            world.record(world.node("lbl"), "lbl", "click");
            world.record(world.node("box2"), "box2", "click", "input", "change");
            new HostDriver(world, null).clickAllowingFallthrough("lbl", UiEventFixture.MC_LEFT);

            worldLog = new ArrayList<>(world.log());
            worldChecked = world.node("box2").hasAttribute("checked");
        }

        EnderScreenDelegate guiDelegate = new EnderScreenDelegate("label-gui");
        List<String> guiLog;
        boolean guiChecked;

        try (UiEventFixture gui = new UiEventFixture("label-gui")) {
            gui.attachActionRecorder();
            gui.load(html);
            gui.record(gui.node("lbl"), "lbl", "click");
            gui.record(gui.node("box2"), "box2", "click", "input", "change");
            new HostDriver(gui, guiDelegate).clickAllowingFallthrough("lbl", UiEventFixture.MC_LEFT);

            guiLog = new ArrayList<>(gui.log());
            guiChecked = gui.node("box2").hasAttribute("checked");
        } finally {
            guiDelegate.onClose();
        }

        assertTrue(worldChecked, "ワールド内で label の for 先が切り替わっていない");
        assertEquals(worldChecked, guiChecked, "GUI とワールド内で label の既定動作が違う");
        assertEquals(worldLog, guiLog, "GUI とワールド内で label のクリックイベントが違う");
    }

    @Test
    @DisplayName("range 要素のドラッグは GUI とワールド内で同じ値更新とイベント順になる")
    void rangeDragDelegatesTheSameWay() {
        String html = "<div id=\"stage\" style=\"width:300px;height:300px\">"
                + "<input id=\"slider\" type=\"range\" min=\"0\" max=\"100\" value=\"0\" style=\"width:100px;height:20px\">"
                + "</div>";

        String worldValue;
        List<String> worldLog;

        try (UiEventFixture world = new UiEventFixture("drag-world")) {
            world.load(html);
            world.record(world.node("slider"), "slider", "pointerdown", "mousedown", "input", "change", "pointerup", "mouseup", "click");
            double[] start = world.center("slider");
            double dragX = start[0] + 50.0; // 50% 右へドラッグ
            double dragY = start[1];

            world.hoverAt(start);
            ClientScreenInteractionManager.handleClick("drag-world", start[0], start[1], UiEventFixture.MC_LEFT);
            ClientScreenInteractionManager.handleDrag("drag-world", dragX, dragY);
            ClientScreenInteractionManager.handleRelease("drag-world", dragX, dragY, UiEventFixture.MC_LEFT);

            worldValue = world.node("slider").getAttribute("value");
            worldLog = new ArrayList<>(world.log());
        }

        EnderScreenDelegate guiDelegate = new EnderScreenDelegate("drag-gui");
        String guiValue;
        List<String> guiLog;

        try (UiEventFixture gui = new UiEventFixture("drag-gui")) {
            gui.attachActionRecorder();
            gui.load(html);
            gui.record(gui.node("slider"), "slider", "pointerdown", "mousedown", "input", "change", "pointerup", "mouseup", "click");
            double[] start = gui.center("slider");
            double dragX = start[0] + 50.0;
            double dragY = start[1];

            gui.hoverAt(start);
            guiDelegate.handleMouseClicked(start[0], start[1], UiEventFixture.MC_LEFT, null, null);
            guiDelegate.handleMouseDragged(dragX, dragY, null);
            guiDelegate.handleMouseReleased(dragX, dragY, UiEventFixture.MC_LEFT);

            guiValue = gui.node("slider").getAttribute("value");
            guiLog = new ArrayList<>(gui.log());
        } finally {
            guiDelegate.onClose();
        }

        assertNotNull(worldValue);
        assertEquals(worldValue, guiValue, "GUI とワールド内でドラッグ後のレンジ値が違う");
        assertEquals(worldLog, guiLog, "GUI とワールド内でドラッグ時のイベント順が違う");
    }

    @Test
    @DisplayName("ワールドの面と HUD の欄に打った値も、data-model の鍵に入る（画面の受け皿が無くても）")
    void typingWithoutAScreenReachesTheStore() {
        String id = "typed-world";
        try (UiEventFixture world = new UiEventFixture(id)) {
            world.load("<input id=\"name\" data-model=\"name\" style=\"width:100px;height:20px\"><p id=\"copy\">{{name}}</p>");
            SessionContext session = ClientWebManager.getSession(id);
            session.stateStore().setServerValue("name", "steve");
            world.click("name", UiEventFixture.MC_LEFT);
            session.input().text("x");
            world.step();
            String typed = world.node("name") instanceof io.github.bulixengine.web.HTMLInputElement in ? in.getValue() : null;
            assertNotEquals("steve", typed);
            assertEquals(typed, session.stateStore().get("name"));
            assertEquals(typed, world.node("copy").getTextContent());

            session.stateStore().setServerValue("name", "steve"); // サーバーが、前と同じ値に戻した
            world.step();
            assertEquals("steve", world.node("copy").getTextContent());
        }
    }

    @Test
    @DisplayName("画面の公開の口（EnderScreen）が DOM に届く")
    void screenMethodsReachTheDom() {
        String sessionId = "host-test";
        AbstractEnderScreen host = new AbstractEnderScreen(Component.literal("t"), sessionId);
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div id=\"box\" class=\"initial\" style=\"color:red\">text</div>");

            host.setAttribute("box", "data-test", "val");
            assertEquals("val", fixture.node("box").getAttribute("data-test"));

            host.setStyle("box", "color", "blue");
            assertTrue(fixture.node("box").getAttribute("style").contains("color: blue"));

            host.setElementText("box", "updated");
            assertEquals("updated", fixture.node("box").getTextContent());

            host.addClass("box", "extra");
            assertTrue(fixture.node("box").getClassList().contains("extra"));

            host.removeClass("box", "initial");
            assertFalse(fixture.node("box").getClassList().contains("initial"));

            host.toggleClass("box", "toggled", true);
            assertTrue(fixture.node("box").getClassList().contains("toggled"));

            assertNotNull(host.getCanvas("c1"));
            assertNotNull(host.getScene("s1"));
        } finally {
            host.support().close();
        }
    }

    private static void recordEvents(UiEventFixture fixture) {
        fixture.record(fixture.node("btn"), "btn",
                "pointerover", "pointerenter", "pointerdown", "mousedown", "pointerup", "mouseup", "click");
        fixture.record(fixture.node("box"), "box",
                "pointerover", "pointerenter", "pointerdown", "mousedown", "pointerup", "mouseup", "click", "input", "change");
        fixture.record(fixture.node("vol"), "vol",
                "pointerover", "pointerenter", "pointerdown", "mousedown", "pointerup", "mouseup", "click", "input", "change");
        fixture.record(fixture.node("pane"), "pane", "pointerover", "pointerenter", "wheel");
        fixture.record(fixture.node("name"), "name", "beforeinput", "input", "change");
    }

    private static void runSequence(HostDriver driver) {
        driver.hover("btn");
        driver.click("btn", UiEventFixture.MC_LEFT);

        driver.hover("box");
        driver.click("box", UiEventFixture.MC_LEFT);

        driver.hover("vol");
        driver.click("vol", UiEventFixture.MC_LEFT);

        driver.hover("pane");
        driver.scroll("pane", -1);

        driver.type("name", "a");
    }

    /** ホスト差だけを吸収する。押下以降はどちらも SessionInput に届く。 */
    private static final class HostDriver {
        private final UiEventFixture fixture;
        private final EnderScreenDelegate guiDelegate;
        private final String sessionId;

        private HostDriver(UiEventFixture fixture, EnderScreenDelegate guiDelegate) {
            this.fixture = fixture;
            this.guiDelegate = guiDelegate;
            this.sessionId = fixture.sessionId();
        }

        private void hover(String id) {
            // GUI の基底クラスも描画時に同じホバー経路を呼ぶ。
            fixture.hover(id);
        }

        private void click(String id, int button) {
            double[] point = fixture.center(id);
            fixture.hoverAt(point);
            if (guiDelegate == null) {
                ClientScreenInteractionManager.handleClick(sessionId, point[0], point[1], button);
                ClientScreenInteractionManager.handleRelease(sessionId, point[0], point[1], button);
            } else {
                assertTrue(guiDelegate.handleMouseClicked(point[0], point[1], button, null, null),
                        "#" + id + " の押下が GUI に届いていない");
                guiDelegate.handleMouseReleased(point[0], point[1], button);
            }
        }

        /** 既定動作だけを持ち、押下自体は画面に消費されない要素（label など）向け。 */
        private void clickAllowingFallthrough(String id, int button) {
            double[] point = fixture.center(id);
            fixture.hoverAt(point);
            if (guiDelegate == null) {
                ClientScreenInteractionManager.handleClick(sessionId, point[0], point[1], button);
                ClientScreenInteractionManager.handleRelease(sessionId, point[0], point[1], button);
            } else {
                guiDelegate.handleMouseClicked(point[0], point[1], button, null, null);
                guiDelegate.handleMouseReleased(point[0], point[1], button);
            }
        }

        private void scroll(String id, double deltaY) {
            double[] point = fixture.center(id);
            fixture.hoverAt(point);
            if (guiDelegate == null) {
                ClientScreenInteractionManager.handleScroll(sessionId, point[0], point[1], 0, deltaY);
            } else {
                guiDelegate.handleMouseScrolled(point[0], point[1], 0, deltaY); // 画面の口（修飾キーを足して画面のポインタを Host に渡す）
            }
        }

        private void type(String id, String value) {
            // 欄にフォーカスして打ち、Enter で確定する（GUI もワールドも同じビューの入力。M6f-7C）
            SessionContext s = ClientWebManager.getOrCreateSession(sessionId);
            s.onLogic(() -> s.element(id).focus());
            assertTrue(s.input().text(value), "#" + id + " の文字が欄に入らない");
            s.input().key(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0, true, false);
        }
    }
}
