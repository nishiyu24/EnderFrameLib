package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.HostInput;
import io.github.bulixengine.host.MouseButton;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 入力・イベント・スクロール・フォーカス・showcase 描画の公開 API パイプライン検証テスト。
 * （M6f-7T で純エンジン単体は :core の {@code InteractionPipelineTest} へ移設し、ここは公開 API のみを使用）
 */
public class InteractionPipelineTest {

    @Test
    @DisplayName("F5-2: 不透明な前面要素がヒットテストで背後要素を遮蔽し貫通しない")
    void testOpaqueElementOccludesUnderlyingButton() {
        String html = "<html><body style=\"margin:0\">"
                + "<button id=\"btn\" style=\"position:absolute;left:10px;top:10px;width:100px;height:50px\"></button>"
                + "<div id=\"modal\" style=\"position:absolute;left:0;top:0;width:200px;height:100px;background:#ffffff\"></div>"
                + "</body></html>";
        try (View view = BulixEngine.html(html).size(200, 100).manualTime().build()) {
            view.frame(0, true);
            var hit = view.frames().committed().orElseThrow().hitTest(50, 25).orElseThrow();
            Element el = view.elements().resolve(hit.element()).orElseThrow();
            assertEquals("modal", el.getId(), "前面の不透明要素が背後ボタンを遮蔽すること");
        }
    }

    @Test
    @DisplayName("F5-2: pointer-events: none が指定された前面要素はヒットテストを透過して背後要素に届く")
    void testPointerEventsNoneAllowsPassThrough() {
        String html = "<html><body style=\"margin:0\">"
                + "<button id=\"btn\" style=\"position:absolute;left:10px;top:10px;width:100px;height:50px\"></button>"
                + "<div id=\"overlay\" style=\"position:absolute;left:0;top:0;width:200px;height:100px;background:#ffffff;pointer-events:none\"></div>"
                + "</body></html>";
        try (View view = BulixEngine.html(html).size(200, 100).manualTime().build()) {
            view.frame(0, true);
            var hit = view.frames().committed().orElseThrow().hitTest(50, 25).orElseThrow();
            Element el = view.elements().resolve(hit.element()).orElseThrow();
            assertEquals("btn", el.getId(), "pointer-events: none により前面を透過してボタンにヒットすること");
        }
    }

    @Test
    @DisplayName("F5-4: フォーカス状態の1系統化（SessionContext の activeElement と ViewInput#focus の整合）")
    void testFocusUnification() {
        String sessionId = "testFocusSession";
        try {
            SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
            session.loadLocalHtml("<html><body style=\"margin:0\"><div id=\"root\"><button id=\"targetBtn\">Go</button></div></body></html>", 200, 100);
            SessionTesting.step(session);

            session.input().key(org.lwjgl.glfw.GLFW.GLFW_KEY_TAB, 0, 0, true, false);
            session.input().key(org.lwjgl.glfw.GLFW.GLFW_KEY_TAB, 0, 0, false, false);
            SessionTesting.step(session);

            assertEquals("targetBtn", SessionTesting.read(session, () -> session.dom().getActiveElement().getId()));
            assertTrue(session.view().input().focus().isPresent());
            assertTrue(SessionTesting.read(session, () -> session.element("targetBtn").matches(":focus")));
            assertTrue(SessionTesting.read(session, () -> session.element("targetBtn").matches(":focus-visible")));

            session.onLogic(() -> session.element("targetBtn").blur());
            SessionTesting.step(session);
            assertTrue(session.view().input().focus().isEmpty());
            assertFalse(SessionTesting.read(session, () -> session.element("targetBtn").matches(":focus")));
        } finally {
            ClientWebManager.clearSession(sessionId);
        }
    }

    @Test
    @DisplayName("F5-3: スクロールバートラックのクリックおよびサムドラッグでスクロール位置が更新される")
    void testScrollbarInteraction() {
        String sessionId = "testScrollSession";
        try {
            SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
            session.loadLocalHtml("<html><body style=\"margin:0\"><div id=\"scrollBox\" style=\"width:100px;height:100px;overflow:auto;\">"
                    + "<div style=\"height:300px;\"></div></div></body></html>", 100, 100);
            SessionTesting.step(session);

            DOMRect box = SessionTesting.read(session, () -> session.element("scrollBox").getBoundingClientRect());
            assertEquals(100, box.getWidth(), 0.01);
            assertEquals(100, box.getHeight(), 0.01);
            assertEquals(300, SessionTesting.read(session, () -> session.element("scrollBox").getScrollHeight()), 0.01);

            // トラックの中央 (95, 50) をクリック -> 約 50% のスクロール位置 (約 100px) にジャンプ
            session.view().input().dispatch(HostInput.pointerMove(95, 50));
            session.view().input().dispatch(HostInput.pointerButton(MouseButton.LEFT, true));
            SessionTesting.step(session);
            session.view().input().dispatch(HostInput.pointerButton(MouseButton.LEFT, false));
            SessionTesting.step(session);

            double scrollY = SessionTesting.read(session, () -> session.element("scrollBox").getScrollTop());
            assertTrue(scrollY >= 80 && scrollY <= 120, "スクロール位置が中央付近にジャンプすること: " + scrollY);

            // サムを掴んで最下部 (y = 100) へドラッグ
            session.view().input().dispatch(HostInput.pointerMove(95, 50));
            session.view().input().dispatch(HostInput.pointerButton(MouseButton.LEFT, true));
            session.view().input().dispatch(HostInput.pointerMove(94, 100));
            SessionTesting.step(session);
            session.view().input().dispatch(HostInput.pointerButton(MouseButton.LEFT, false));
            SessionTesting.step(session);

            double scrollYMax = SessionTesting.read(session, () -> session.element("scrollBox").getScrollTop());
            assertEquals(200.0, scrollYMax, 1.0, "最下部ドラッグで最大スクロール量 (200px) になること");
        } finally {
            ClientWebManager.clearSession(sessionId);
        }
    }

    @Test
    @DisplayName("showcase.html のパース・レイアウト・描画を検証する")
    void testShowcaseRendering() throws Exception {
        Path showcasePath = Path.of("src/devtools/resources/data/enderframelib_devtools/enderframe_ui/showcase.html");
        String html = Files.readString(showcasePath, StandardCharsets.UTF_8);

        try (View view = BulixEngine.html(html).size(854, 480).manualTime().build()) {
            view.frame(0, true);
            Document doc = view.window().getDocument();
            assertNotNull(doc);
            assertNotNull(doc.getElementById("header_panel"), "ヘッダーパネルが存在すること");
            assertTrue(doc.getBody().getTextContent().contains("EnderFrameLib"), "タイトルテキストが存在すること");
            assertNotNull(doc.getElementById("test_input"), "入力フィールドが存在すること");
            DOMRect inputRect = doc.getElementById("test_input").getBoundingClientRect();
            assertTrue(inputRect.getWidth() > 0 && inputRect.getHeight() > 0, "入力フィールドが配置されていること");

            int[] pixels = view.pixels();
            boolean anyDrawn = false;
            for (int p : pixels) if (p != 0) { anyDrawn = true; break; }
            assertTrue(anyDrawn, "showcase.html が描画されていること");

            assertNotNull(doc.querySelector(".web-grid"), "CSS Gridコンテナ要素が存在すること");
            assertNotNull(doc.querySelector("details"), "W3C Semantic <details> 要素が存在すること");
            assertNotNull(doc.querySelector("summary"), "W3C Semantic <summary> 要素が存在すること");
            assertNotNull(doc.querySelector("input[type=radio]"), "W3C <input type=radio> 要素が存在すること");
            assertFalse(html.contains("<mc-"), "Web と 1:1 比較できるように独自の <mc-> タグを含まないこと");
        }
    }
}
