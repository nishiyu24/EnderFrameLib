package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.TestItems;
import com.nishiyu.enderframelib.common.UiPubSub;
import com.nishiyu.enderframelib.common.UiTimers;
import com.nishiyu.enderframelib.client.renderer.Canvas2DContext;
import com.nishiyu.enderframelib.core.paint.CssAnimator;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.renderer.WebSceneContext;
import com.nishiyu.enderframelib.core.css.model.ElementState;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.css.model.AnimationSpec;
import com.nishiyu.enderframelib.common.TestItem;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.nishiyu.enderframelib.common.Document;
import com.nishiyu.enderframelib.core.paint.*;
import com.nishiyu.enderframelib.core.paint.model.*;
import com.nishiyu.enderframelib.core.text.*;
import com.nishiyu.enderframelib.core.text.model.*;
import com.nishiyu.enderframelib.core.layout.model.ScrollState;
import com.nishiyu.enderframelib.core.layout.model.Viewport;
import com.nishiyu.enderframelib.core.layout.model.LayoutMetrics;
import com.nishiyu.enderframelib.core.css.model.Overflow;
import com.nishiyu.enderframelib.core.css.model.TextAlign;
import com.nishiyu.enderframelib.core.css.model.BorderStyle;

/**
 * S1: セッションごとの状態は {@link SessionContext} が所有し、{@link SessionContext#close()} で
 * すべて片付くことを守る。片付け漏れはそのままセッションのリークになる。
 */
public class SessionContextCleanupTest {

    @Test
    public void testCloseClearsAllSessionOwnedState() {
        String sessionId = "test_session_context_close";
        SessionContext session = new SessionContext(sessionId);

        HtmlNode target = new HtmlNode("button");
        target.attrs.put("id", "target");
        session.view().interactionState().setHoveredNode(target);
        session.view().interactionState().setActiveNode(target);
        session.view().interactionState().setFocusedNode(target, true);

        session.view().inputState().draggingId = "target";
        session.view().inputState().lastRatio = 0.5f;
        session.view().inputState().lastRangeText = "range";
        session.view().inputState().lastSentX = 1.0;
        session.view().inputState().lastSentY = 2.0;
        session.view().inputState().lastEventTime = 3L;
        session.view().inputState().hoverX = 4.0;
        session.view().inputState().hoverY = 5.0;
        session.view().inputState().pressedButton = 1;
        session.view().inputState().lastSubmittedId = "target";
        session.view().inputState().lastSubmittedText = "submitted";
        session.view().inputState().lastSubmitTime = 6L;
        session.view().inputState().localInputCache.put("target", "cached");
        session.view().inputState().lastClickNode = target;
        session.view().inputState().lastClickTime = 7L;

        TestItem item = TestItem.builder("target", ElementType.NODE).bounds(0, 0, 10, 10).meta().build();
        session.loadLocalHtml("<div id='target' style='width:10px;height:10px'></div>", 64, 64);
        assertTrue(session.view().hasFrame() && !TestItems.of(session.view()).isEmpty(), "文書を組んだシーンと列がある");
        session.input().activateInput("target_input", "target"); // 編集中の入力欄（MOD だけの状態。閉じたらビューのフックで捨てる。M4-4a）
        session.input().textSelection().startSelection("target", 1);
        assertEquals("target", session.input().activeInputBaseId());
        CssAnimator.stateFor(session.view().cssAnimations(), item, 0L);
        session.canvases().put("target", new Canvas2DContext());
        session.scenes().put("target", new WebSceneContext());

        int editVersion = session.input().textEdit().version();

        session.view().env().put("key", "value");
        session.setEnvLastUpdate(42L);
        session.setEnvUsedKeys(Set.of("key"));
        session.setEnvApplied(Map.of("key", "value"));

        session.view().subscriptions().add("channel");
        session.view().dataBindings().add(new UiPubSub.DataBinding("target", "channel", "path", "textContent"));
        session.view().virtualListBindings().add(
                new UiPubSub.VirtualListBinding("target", "channel", null, 10, 20));

        session.setHudConfig(new WebHudRenderer.HudTemplateConfig());
        session.setLastHudData(Map.of("key", "value"));
        session.setTrackerEntry(new WebHudRenderer.TrackerEntry(new WebHudRenderer.TrackerTemplateConfig(), null));

        session.view().timers().rafCallbacks().put(1, new UiTimers.RafCallback(1, sessionId, timestamp -> {}));
        session.view().timers().timers().put(2, new UiTimers.TimerTask(2, sessionId, () -> {}, 0, 0, false));

        session.view().markInvalidation(com.nishiyu.enderframelib.common.EngineView.InvalidationLevel.RELAYOUT);

        session.view().close();

        assertNull(session.view().interactionState().hoveredNode(), "ホバー中のノードが残っている");
        assertNull(session.view().interactionState().activeNode(), "押下中のノードが残っている");
        assertNull(session.view().interactionState().focusedNode(), "フォーカス中のノードが残っている");
        assertEquals(ElementState.NONE, session.view().interactionState().stateOf(target), "対話状態フラグが残っている");
        assertEquals("", session.view().focusedId());
        assertEquals("", session.view().activePressedId());
        assertEquals("", session.input().activeInputId());
        assertEquals("", session.input().activeInputBaseId());
        assertEquals("", session.input().textSelection().anchorNodeId(), "範囲選択が残っている");

        assertEquals("", session.view().inputState().draggingId);
        assertEquals(-1.0f, session.view().inputState().lastRatio);
        assertEquals("", session.view().inputState().lastRangeText);
        assertEquals(-1.0, session.view().inputState().lastSentX);
        assertEquals(-1.0, session.view().inputState().lastSentY);
        assertEquals(0L, session.view().inputState().lastEventTime);
        assertEquals(-1.0, session.view().inputState().hoverX);
        assertEquals(-1.0, session.view().inputState().hoverY);
        assertEquals(0, session.view().inputState().pressedButton);
        assertEquals("", session.view().inputState().lastSubmittedId);
        assertEquals("", session.view().inputState().lastSubmittedText);
        assertEquals(0L, session.view().inputState().lastSubmitTime);
        assertTrue(session.view().inputState().localInputCache.isEmpty());
        assertNull(session.view().inputState().lastClickNode);
        assertEquals(0L, session.view().inputState().lastClickTime);

        assertTrue(TestItems.of(session.view()).isEmpty());
        assertTrue(!session.view().hasFrame(), "閉じたセッションには描くフレームが無い");
        assertEquals(com.nishiyu.enderframelib.common.EngineView.InvalidationLevel.NONE, session.view().invalidationLevel());
        assertTrue(session.view().cssAnimations().isEmpty());
        assertTrue(session.canvases().isEmpty());
        assertTrue(session.scenes().isEmpty());
        assertTrue(session.input().textEdit().version() > editVersion, "テキスト欄の編集の状態を捨てる");

        assertTrue(session.view().env().isEmpty());
        assertEquals(0L, session.envLastUpdate());
        assertNull(session.envUsedKeys());
        assertNull(session.envApplied());

        assertTrue(session.view().subscriptions().isEmpty());
        assertTrue(session.view().dataBindings().isEmpty());
        assertTrue(session.view().virtualListBindings().isEmpty());

        assertNull(session.hudConfig());
        assertNull(session.lastHudData());
        assertNull(session.trackerEntry());

        assertTrue(session.view().timers().rafCallbacks().isEmpty());
        assertTrue(session.view().timers().timers().isEmpty());
    }
}
