package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import io.github.bulixengine.web.HTMLSelectElement;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Minecraft 側の画面のフォーカスの移動・textarea の編集・選択の一覧が、スタンドアロンと同じコアの部品と規則で動くこと（M4-3）。
 * （M6f-7T で公開 API のみを使用するように書き換え。{@code SelectPopup} 単体は :core の {@code InteractionPipelineTest} へ移設）
 */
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
            var input = ClientWebManager.getSession(sessionId).input();
            List<String> visited = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                input.key(GLFW.GLFW_KEY_TAB, 0, 0, true, false);
                input.key(GLFW.GLFW_KEY_TAB, 0, 0, false, false);
                visited.add(fixture.focusedId());
            }
            assertEquals(List.of("c", "b", "a", "c"), visited, "1 → 2 → 0（文書順）→ 回り込み");
            input.key(GLFW.GLFW_KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT, true, false);
            input.key(GLFW.GLFW_KEY_TAB, 0, GLFW.GLFW_MOD_SHIFT, false, false);
            assertEquals("a", fixture.focusedId(), "Shift+Tab は逆順");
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
                delegate.handleMouseClicked(center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);
                // 矢印下で 1 回進むと無効な B を飛ばして optgroup の C が選ばれ、Enter で確定する
                delegate.handleKeyPressed(GLFW.GLFW_KEY_DOWN, 0, 0, null, null, null);
                delegate.handleKeyPressed(GLFW.GLFW_KEY_ENTER, 0, 0, null, null, null);
                String selected = SessionTesting.read(ClientWebManager.getSession(sessionId),
                        () -> ((HTMLSelectElement) fixture.node("s")).getValue());
                assertEquals("c", selected, "無効な B は飛ばして optgroup の C を選択");

                // ポップアップから無効な B（2 行目）をクリックしても値は変わらない
                delegate.handleMouseClicked(center[0], center[1], 0, null, null);
                delegate.handleMouseReleased(center[0], center[1], 0);
                double optBX = center[0];
                double optBY = center[1] + 25 / 2.0 + 2 + 18 + 9;
                delegate.handleMouseClicked(optBX, optBY, 0, null, null);
                delegate.handleMouseReleased(optBX, optBY, 0);
                String afterClickB = SessionTesting.read(ClientWebManager.getSession(sessionId),
                        () -> ((HTMLSelectElement) fixture.node("s")).getValue());
                assertEquals("c", afterClickB, "無効な項目はクリックでも選べない");
            } finally {
                delegate.onClose();
            }
        }
    }

    @Test
    @DisplayName("textarea: Ctrl+Backspace は単語単位・Enter は改行・Esc で編集を抜ける（編集はスタンドアロンと同じ部品）")
    void textareaEditingFollowsCoreRules() {
        String sessionId = "delegation-textarea";
        try (UiEventFixture fixture = new UiEventFixture(sessionId)) {
            fixture.load("<div style=\"width:300px;height:200px\">"
                    + "<textarea id=\"ta\" style=\"width:200px;height:100px\">foo bar</textarea></div>");
            EnderScreenDelegate delegate = new EnderScreenDelegate(sessionId, new ReactiveStateStore(sessionId));
            try {
                var session = ClientWebManager.getSession(sessionId);
                var hit = session.input().hitAt(50, 50).orElse(null);
                assertNotNull(hit);
                assertEquals("ta", SessionTesting.read(session, () -> session.view().elements().resolve(hit.element()).map(e -> e.getId()).orElse("")));
                AbstractEnderScreen page = new AbstractEnderScreen(Component.literal("t"), sessionId);
                page.focusWebInput("ta", "foo bar");
                List<String> changes = new ArrayList<>();

                assertTrue(delegate.handleKeyPressed(GLFW.GLFW_KEY_BACKSPACE, 0, GLFW.GLFW_MOD_CONTROL,
                        (id, v) -> changes.add(v), null, null));
                assertEquals("foo ", page.getTextareaValue("ta"), "Ctrl+Backspace で単語ごと消える");
                assertEquals(List.of("foo "), changes, "変わった値を画面へ知らせる");

                page.setTextareaValue("ta", "  ab");
                assertTrue(delegate.handleKeyPressed(GLFW.GLFW_KEY_ENTER, 0, 0, (id, v) -> changes.add(v), null, null));
                assertEquals("  ab\n", page.getTextareaValue("ta"), "Enter は改行を入れる");

                assertTrue(delegate.handleKeyPressed(GLFW.GLFW_KEY_LEFT, 0, 0, null, null, null));
                assertEquals(4, session.view().input().edit().orElseThrow().selectionStart());
                assertTrue(delegate.handleKeyPressed(GLFW.GLFW_KEY_F5, 0, 0, null, null, null),
                        "編集中の欄はキーを全て受ける");

                assertTrue(delegate.handleKeyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0, null, null, null));
                assertTrue(fixture.focusedId().isEmpty(), "Esc で編集を抜ける");
            } finally {
                delegate.onClose();
            }
        }
    }
}
