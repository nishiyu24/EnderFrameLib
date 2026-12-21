package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLSelectElement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Web フォーム部品の操作テスト（M6f-7T で公開 API のみを使用するように書き換え。
 * {@code SelectPopup} の単体検査は :core の {@code InteractionPipelineTest} へ移設）。
 */
public class WebControlInteractionTest {

    private static int[] renderPixels(String sessionId) {
        SessionContext s = ClientWebManager.getSession(sessionId);
        SessionTesting.step(s);
        s.view().render(s.frame().committed(), s.nowMs());
        return s.view().pixels().clone();
    }

    private static String selectValue(String sessionId, String id) {
        SessionContext s = ClientWebManager.getSession(sessionId);
        return SessionTesting.read(s, () -> ((HTMLSelectElement) s.element(id)).getValue());
    }

    @Test
    @DisplayName("Inputタグ: 文字タイピング時にDOM inputイベントが発火し、テキストが更新される")
    void testInputTypingDispatchesDomInputEvent() {
        String sessionId = "test-input-typing";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<input id=\"test_txt\" type=\"text\" value=\"\" oninput=\"on_typed\" style=\"width:150px;height:30px\">"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                fixture.attachActionRecorder();

                double[] center = fixture.center("test_txt");
                boolean clicked = delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                assertTrue(clicked, "Input要素をクリックでフォーカスできること");
                delegate.handleMouseReleased(center[0], center[1], 0);

                SessionContext session = ClientWebManager.getSession(sessionId);
                assertNotNull(session);
                assertEquals("test_txt", fixture.focusedId());

                List<String> eventLog = new ArrayList<>();
                Element inputNode = fixture.node("test_txt");
                inputNode.addEventListener("beforeinput", ev -> eventLog.add("beforeinput"));
                inputNode.addEventListener("input", ev -> eventLog.add("input"));

                boolean typed = delegate.handleCharTyped('h', 0, null);
                assertTrue(typed, "charTyped が消費されること");
                assertEquals("h", delegate.getInputValue("test_txt"));
                assertTrue(eventLog.contains("beforeinput"), "beforeinput が発火すること");
                assertTrue(eventLog.contains("input"), "DOM input イベントが発火すること");
                assertTrue(fixture.log().stream().anyMatch(l -> l.contains("on_typed")), "oninput アクションが届くこと");

                eventLog.clear();
                delegate.handleCharTyped('i', 0, null);
                assertEquals("hi", delegate.getInputValue("test_txt"));
                assertTrue(eventLog.contains("input"), "2文字目でも DOM input イベントが発火すること");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Inputタグ: Spaceキー押下時にアクティベート（クリック）されず、空白文字が正常に入力される")
    void testInputSpaceTypingDoesNotActivate() {
        String sessionId = "test-input-space";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<input id=\"space_txt\" type=\"text\" value=\"\" onclick=\"clicked_input\" style=\"width:150px;height:30px\">"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                fixture.attachActionRecorder();

                double[] center = fixture.center("space_txt");
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);

                fixture.log().clear();

                boolean keyHandled = delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_SPACE, 0, 0, false, null, null, null);
                assertTrue(keyHandled, "Spaceキーが消費されること（フォールスルーしない）");

                assertFalse(fixture.log().stream().anyMatch(l -> l.contains("clicked_input")),
                        "Spaceキー押下でクリックが誤発火しないこと");

                delegate.handleCharTyped(' ', 0, null);
                assertEquals(" ", delegate.getInputValue("space_txt"));
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Inputタグ: フォーカス中にEscapeキーを押すと入力欄がアンフォーカスされ消費される")
    void testInputEscapeUnfocusesInput() {
        String sessionId = "test-input-escape";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<input id=\"esc_txt\" type=\"text\" value=\"abc\" style=\"width:150px;height:30px\">"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                double[] center = fixture.center("esc_txt");
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);

                assertFalse(fixture.focusedId().isEmpty(), "フォーカスされていること");

                boolean escHandled = delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_ESCAPE, 0, 0, false, null, null, null);
                assertTrue(escHandled, "Escapeが消費されること（画面を閉じずにアンフォーカス）");
                assertTrue(fixture.focusedId().isEmpty(), "フォーカスが外れること");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Inputタグ: Backspaceキーで文字削除と input イベントが発火する")
    void testInputBackspaceDeletesAndFiresInputEvent() {
        String sessionId = "test-input-backspace";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<input id=\"bs_txt\" type=\"text\" value=\"ab\" oninput=\"on_bs\" style=\"width:150px;height:30px\">"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                fixture.attachActionRecorder();

                double[] center = fixture.center("bs_txt");
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);

                assertEquals("ab", delegate.getInputValue("bs_txt"));
                fixture.log().clear();

                boolean bsHandled = delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_BACKSPACE, 0, 0, false, null, null, null);
                assertTrue(bsHandled, "Backspaceが消費されること");
                assertEquals("a", delegate.getInputValue("bs_txt"));
                assertTrue(fixture.log().stream().anyMatch(l -> l.contains("on_bs")), "Backspaceでinputイベントが発火すること");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Inputタグ: Enterキーで入力値が submit され change イベントが発火する")
    void testInputEnterSubmits() {
        String sessionId = "test-input-enter";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<input id=\"ent_txt\" type=\"text\" value=\"hello\" onchange=\"on_done\" style=\"width:150px;height:30px\">"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                fixture.attachActionRecorder();

                double[] center = fixture.center("ent_txt");
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);

                AtomicReference<String> submittedValue = new AtomicReference<>();
                boolean enterHandled = delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_ENTER, 0, 0, false,
                        null, (id, val) -> submittedValue.set(val), null);
                assertTrue(enterHandled, "Enterが消費されること");
                assertEquals("hello", submittedValue.get(), "Enterで入力値が送信されること");
                assertTrue(fixture.log().stream().anyMatch(l -> l.contains("on_done")), "changeイベントが発火すること");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Selectタグ: クリックで開き、選択肢クリックで値が更新されドロップダウンが閉じる")
    void testSelectOpenAndClickOption() {
        String sessionId = "test-select-click";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<select id=\"mode_sel\" onchange=\"mode_changed\" style=\"width:120px;height:25px\">"
                    + "<option value=\"first\">First</option>"
                    + "<option value=\"second\">Second</option>"
                    + "</select>"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                fixture.attachActionRecorder();
                int[] closedPixels = renderPixels(sessionId);

                double[] center = fixture.center("mode_sel");
                boolean opened = delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                assertTrue(opened, "Select押下が消費されること");
                delegate.handleMouseReleased(center[0], center[1], 0);

                int[] openPixels = renderPixels(sessionId);
                assertFalse(Arrays.equals(closedPixels, openPixels), "ドロップダウンが開くと描画画素が変わること");

                double optX = center[0];
                double optY = center[1] + 25 / 2.0 + 2 + 18 + 9;
                AtomicBoolean changedCalled = new AtomicBoolean(false);
                boolean optionClicked = delegate.handleMouseClicked(null, null, optX, optY, 0,
                        (id, val) -> changedCalled.set(true), null);
                assertTrue(optionClicked, "オプションクリックが消費されること");
                delegate.handleMouseReleased(optX, optY, 0);

                assertEquals("second", selectValue(sessionId, "mode_sel"), "値が second に更新されること");
                assertTrue(fixture.log().stream().anyMatch(l -> l.contains("mode_changed")), "onchange アクションが届くこと");
                // 閉じた後に再度同じ場所をクリックしても選択は変わらない
                delegate.handleMouseClicked(null, null, optX, optY, 0, null, null);
                delegate.handleMouseReleased(optX, optY, 0);
                assertEquals("second", selectValue(sessionId, "mode_sel"));
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Selectタグ: 開いた状態でSelect本体を再度クリックすると閉じる（トグルクローズ）")
    void testSelectToggleCloseOnClick() {
        String sessionId = "test-select-toggle";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<select id=\"toggle_sel\" style=\"width:120px;height:25px\">"
                    + "<option value=\"a\">A</option>"
                    + "<option value=\"b\">B</option>"
                    + "</select>"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                int[] initial = renderPixels(sessionId);
                double[] center = fixture.center("toggle_sel");

                // 1回目クリック: 開く
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);
                assertFalse(Arrays.equals(initial, renderPixels(sessionId)), "1回目クリックで開くこと");

                // 2回目クリック: 本体を再クリックして閉じる
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);
                // 閉じた状態なので矢印下+Enterで変更が起きない（開いていれば b に変わる）
                delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_DOWN, 0, 0, false, null, null, null);
                delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_ENTER, 0, 0, false, null, null, null);
                assertEquals("a", selectValue(sessionId, "toggle_sel"), "閉じた後はポップアップ操作が効かない");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Selectタグ: 開いた状態でキーボード操作（矢印キーで移動、Enterで確定、Escで閉じる）")
    void testSelectKeyboardNavigation() {
        String sessionId = "test-select-kbd";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<select id=\"kbd_sel\" onchange=\"kbd_changed\" style=\"width:120px;height:25px\">"
                    + "<option value=\"v1\">V1</option>"
                    + "<option value=\"v2\">V2</option>"
                    + "<option value=\"v3\">V3</option>"
                    + "</select>"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                double[] center = fixture.center("kbd_sel");
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);

                // ArrowDown → Escape で閉じれば確定されない
                assertTrue(delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_DOWN, 0, 0, false, null, null, null));
                assertTrue(delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_ESCAPE, 0, 0, false, null, null, null));
                assertEquals("v1", selectValue(sessionId, "kbd_sel"), "Esc で閉じると値は変わらない");

                // 再び開いて ArrowDown × 2 → Enter で v3 確定
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);

                delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_DOWN, 0, 0, false, null, null, null);
                delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_DOWN, 0, 0, false, null, null, null);
                assertTrue(delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_ENTER, 0, 0, false, null, null, null));
                assertEquals("v3", selectValue(sessionId, "kbd_sel"), "v3 が確定コミットされること");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Selectタグ: オプションクリック時のマウスリリースが下の背景ボタンに漏洩しない")
    void testSelectOptionClickDoesNotLeakMouseReleaseToUnderlyingElement() {
        String sessionId = "test-select-leak";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"position:relative;width:300px;height:200px\">"
                    + "<select id=\"top_sel\" style=\"position:absolute;left:20px;top:20px;width:120px;height:25px\">"
                    + "<option value=\"o1\">Option 1</option>"
                    + "<option value=\"o2\">Option 2</option>"
                    + "</select>"
                    + "<button id=\"under_btn\" onclick=\"leak_clicked\" style=\"position:absolute;left:20px;top:45px;width:120px;height:50px\">Under</button>"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                double[] selCenter = fixture.center("top_sel");
                delegate.handleMouseClicked(null, null, selCenter[0], selCenter[1], 0, null, null);
                delegate.handleMouseReleased(selCenter[0], selCenter[1], 0);

                double optX = selCenter[0];
                double optY = selCenter[1] + 25 / 2.0 + 2 + 18 + 9;

                fixture.log().clear();
                delegate.handleMouseClicked(null, null, optX, optY, 0, null, null);
                delegate.handleMouseReleased(optX, optY, 0);

                assertEquals("o2", selectValue(sessionId, "top_sel"), "Option 2 が選択されたこと");
                assertFalse(fixture.log().stream().anyMatch(l -> l.contains("leak_clicked")),
                        "マウスリリースが下のボタンに漏洩してクリックが誤発火しないこと");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("Selectタグ: ドロップダウン展開中はポップアップ領域の下の要素へクリックが漏洩せず選択できる")
    void testSelectDropdownHoverProtection() {
        String sessionId = "test-select-hover";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"position:relative;width:300px;height:200px\">"
                    + "<select id=\"hov_sel\" style=\"position:absolute;left:20px;top:20px;width:120px;height:25px\">"
                    + "<option value=\"h1\">H1</option>"
                    + "<option value=\"h2\">H2</option>"
                    + "</select>"
                    + "<button id=\"below\" onclick=\"below_hit\" style=\"position:absolute;left:20px;top:45px;width:120px;height:50px\">Below</button>"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                double[] center = fixture.center("hov_sel");
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);
                fixture.log().clear();

                double popupOptY = center[1] + 25 / 2.0 + 2 + 10;
                fixture.hoverAt(new double[]{center[0], popupOptY});
                assertTrue(delegate.handleMouseClicked(null, null, center[0], popupOptY, 0, null, null),
                        "ポップアップ内の押下は消費されること");
                delegate.handleMouseReleased(center[0], popupOptY, 0);
                assertFalse(fixture.log().stream().anyMatch(l -> l.contains("below_hit")),
                        "ポップアップが背面のボタンを覆うこと");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("非フォーカス要素（div等）のクリックではフォーカスが付かず、既存のフォーカスは解除される")
    void testClickingNonFocusableElementDoesNotFocusAndBlursPrevious() {
        String sessionId = "test-non-focusable-click";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<div id=\"plain_box\" style=\"width:120px;height:40px\">Plain Text</div>"
                    + "<button id=\"act_btn\" style=\"width:100px;height:30px\"><span id=\"btn_label\">Click</span></button>"
                    + "</div>");

            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                SessionContext session = ClientWebManager.getSession(sessionId);
                assertNotNull(session);

                double[] plainCenter = fixture.center("plain_box");
                delegate.handleMouseClicked(null, null, plainCenter[0], plainCenter[1], 0, null, null);
                delegate.handleMouseReleased(plainCenter[0], plainCenter[1], 0);
                assertEquals("", fixture.focusedId(), "非フォーカス要素をクリックしてもフォーカスされないこと");

                double[] btnCenter = fixture.center("btn_label");
                delegate.handleMouseClicked(null, null, btnCenter[0], btnCenter[1], 0, null, null);
                delegate.handleMouseReleased(btnCenter[0], btnCenter[1], 0);
                assertEquals("act_btn", fixture.focusedId(), "button 内の子要素クリックで button にフォーカスが当たること");
                assertFalse(SessionTesting.read(session, () -> session.element("act_btn").matches(":focus-visible")),
                        "マウスクリックでは :focus-visible にならないこと");

                delegate.handleMouseClicked(null, null, plainCenter[0], plainCenter[1], 0, null, null);
                delegate.handleMouseReleased(plainCenter[0], plainCenter[1], 0);
                assertEquals("", fixture.focusedId(), "非フォーカス要素をクリックするとフォーカスが解除されること");
            } finally {
                delegate.onClose();
            }
        }
    }
}
