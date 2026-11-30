package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Minecraft 側の画面のフォーカスの移動・textarea の編集・選択の一覧が、スタンドアロンと同じ core の部品と規則で動くこと（M4-3）。 */
public class CoreDelegationTest {

    @Test
    @DisplayName("Tab 順は core の UiFocus に従う（tabindex の正の値が先・負と disabled は飛ばす）")
    void tabOrderFollowsCore() {
        String sessionId = "delegation-tab";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:400px\">"
                    + "<button id=\"a\" style=\"width:80px;height:20px\">a</button>"
                    + "<button id=\"b\" tabindex=\"2\" style=\"width:80px;height:20px\">b</button>"
                    + "<button id=\"c\" tabindex=\"1\" style=\"width:80px;height:20px\">c</button>"
                    + "<button id=\"skip\" tabindex=\"-1\" style=\"width:80px;height:20px\">s</button>"
                    + "<button id=\"off\" disabled style=\"width:80px;height:20px\">o</button>"
                    + "</div>");
            var focus = ClientWebManager.getSession(sessionId).input().focus(); // スタンドアロンと同じ部品（M4-3b）
            List<String> visited = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                var to = focus.next(1);
                assertNotNull(to);
                visited.add(to.getId());
            }
            assertEquals(List.of("c", "b", "a", "c"), visited, "1 → 2 → 0（文書順）→ 回り込み");
            assertEquals("c", focus.focused().getId());
            assertNotNull(focus.next(-1));
            assertEquals("a", focus.focused().getId(), "Shift+Tab は逆順");
        }
    }

    @Test
    @DisplayName("select: 無効な選択肢は選べず、optgroup の中も開ける")
    void selectPopupSkipsDisabledOptions() {
        String sessionId = "delegation-select";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<select id=\"s\" style=\"width:120px;height:25px\">"
                    + "<option value=\"a\">A</option>"
                    + "<option value=\"b\" disabled>B</option>"
                    + "<optgroup label=\"g\"><option value=\"c\">C</option></optgroup>"
                    + "</select></div>");
            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                double[] center = fixture.center("s");
                delegate.handleMouseClicked(null, null, center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0, null);
                var widget = ClientWebManager.getSession(sessionId).input().select().popup();
                assertTrue(widget.isOpen());
                assertEquals(0, widget.highlightedIndex());
                widget.moveHighlight(1);
                assertEquals(2, widget.highlightedIndex(), "無効な B は飛ばして、optgroup の C へ");
                widget.setHighlightedIndex(1);
                assertEquals(2, widget.highlightedIndex(), "無効な項目は直接指定もできない");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("textarea: Ctrl+Backspace は単語単位・Enter は自動インデント・Esc で編集を抜ける（編集はスタンドアロンと同じ部品）")
    void textareaEditingFollowsCoreRules() {
        String sessionId = "delegation-textarea";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<textarea id=\"ta\" style=\"width:200px;height:100px\">foo bar</textarea></div>");
            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                var session = ClientWebManager.getSession(sessionId);
                var hit = session.view().hitTest(50, 50);
                assertNotNull(hit);
                assertEquals("ta", hit.baseId());
                delegate.focusWebTextarea(null, hit, -1, -1); // 末尾にキャレット
                var edit = session.input().textEdit();
                var node = fixture.node("ta");
                List<String> changes = new ArrayList<>();

                assertTrue(delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_BACKSPACE, 0, GLFW.GLFW_MOD_CONTROL, false,
                        (id, v) -> changes.add(v), null, null));
                assertEquals("foo ", delegate.getTextareaValue("ta"), "Ctrl+Backspace で単語ごと消える");
                assertEquals(List.of("foo "), changes, "変わった値を画面へ知らせる");

                delegate.setTextareaValue("ta", "  ab");
                edit.placeCaret(node, 4, false);
                assertTrue(delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_ENTER, 0, 0, false, (id, v) -> changes.add(v), null, null));
                assertEquals("  ab\n  ", delegate.getTextareaValue("ta"), "直前の行のインデントを引き継ぐ");

                assertTrue(delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_LEFT, 0, 0, false, null, null, null));
                assertEquals(6, edit.state(node).caret);
                assertFalse(edit.key(node, GLFW.GLFW_KEY_F5, 0), "扱わないキーは使わない");

                assertTrue(delegate.handleKeyPressed(null, null, GLFW.GLFW_KEY_ESCAPE, 0, 0, false, null, null, null));
                assertTrue(session.input().activeInputId().isEmpty(), "Esc で編集を抜ける");
            } finally {
                delegate.onClose();
            }
        }
    }
}
