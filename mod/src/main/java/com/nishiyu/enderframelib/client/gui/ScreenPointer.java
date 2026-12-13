package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.core.dom.node.ElementTraits;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import com.nishiyu.enderframelib.core.paint.scene.SceneLocation;
import com.nishiyu.enderframelib.core.text.font.OutlineFontFace;
import com.nishiyu.enderframelib.client.WebFontManager;
import com.nishiyu.enderframelib.client.McFontResolver;
import com.nishiyu.enderframelib.core.text.model.FontFace;
import com.nishiyu.enderframelib.core.text.model.FontStyle;
import com.nishiyu.enderframelib.client.ClientDomEventDispatcher;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionInput;
import com.nishiyu.enderframelib.client.WebSceneContext;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.scene3d.Scene3DTags;
import com.nishiyu.enderframelib.core.text.model.TextSelection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import java.util.function.BiConsumer;

/**
 * Minecraft の画面のポインタ（M4-6b で {@link EnderScreenDelegate} から分けた）: 押下（一覧・捕捉・押下を画面が使うかの境界）・押下の後の
 * 画面の既定動作（{@code SessionInput.Host}: 3D の回転とズーム・textarea と文字の欄の編集の開始・範囲選択・一覧を開く・range・ドラッグ）・
 * ドラッグ・解放（クリックの合成）・ホイール。ヒットテストとクリックの合成は :core の {@code UiInput}、一覧とフォーカスは :core の部品。
 */
final class ScreenPointer implements SessionInput.Host {
    private final EnderScreenDelegate d;
    private String activeSceneId = "";
    private int activeSceneMouseButton = 0;
    /** 押下から解放まで有効な、GUI のコールバックをまとめたクリックの受け皿。 */
    private SessionInput.ClickSink lastClickSink = SessionInput.ClickSink.NONE;
    private boolean suppressNextRelease = false;
    private boolean suppressNextClick = false;
    private Screen gestureScreen;
    private BiConsumer<String, String> gestureInputChanged;

    ScreenPointer(EnderScreenDelegate d) {
        this.d = d;
    }

    /** 画面を閉じた: 3D の操作の途中経過を捨てる。 */
    void reset() {
        activeSceneId = "";
    }

    boolean handleMouseClicked(
            Screen screen, Font font, double webX, double webY, int button,
            BiConsumer<String, String> onInputChanged,
            ClientDomEventDispatcher.TriActionCallback onWebAction
    ) {
        if (d.inputFocus().pointerButton(button, true)) return true; // 捕捉している受け手へ（P6c の口）
        if (d.select().isOpen() && button == 0) {
            // 一覧が開いている間の押下は、選ぶか閉じるかだけ。閉じる押下が select 自身なら開き直さない（スタンドアロンと同じ部品）
            if (d.select().press(webX, webY, (owner, value) -> d.notifyChosen(owner.key(), value, onInputChanged))) {
                this.suppressNextRelease = true;
                return true;
            }
        }

        this.gestureScreen = screen;
        this.gestureInputChanged = onInputChanged;
        this.lastClickSink = new GuiClickSink(onInputChanged, onWebAction);

        SessionContext session = ClientWebManager.getOrCreateSession(d.sessionId());
        SessionInput.PressResult result = session.input().press(webX, webY, button, this);
        if (result == null) {
            d.unfocusWebInput();
            d.setFocusedDomElement("", false);
            return false;
        }
        return shouldConsumePress(result);
    }

    /**
     * 押下を GUI 画面が消費するか。以前の {@code handleMouseClicked} は「操作を起こしたときだけ true」を
     * 返していたため、コンテナ画面では DOM の背景をクリックしたときにバニラのスロット操作へ抜けられた。
     * クリック合成を解放時に移した後もこの境界を保つ。
     */
    private static boolean shouldConsumePress(SessionInput.PressResult result) {
        if (result == null || result.hit() == null) return false;
        if (result.consumed()) return true;
        return capturesPress(result.hit()) || hasActionFor(result.pressedNode(), result.hostButton());
    }

    private static boolean capturesPress(SceneHit hit) {
        HtmlNode n = hit != null ? hit.node() : null;
        if (n == null) return false;
        String tag = n.tag;
        if (Scene3DTags.isScene(tag) || ElementTraits.isTextarea(tag) || ElementTraits.isSelect(tag)) return true;
        if ("input".equalsIgnoreCase(tag)) {
            String type = hit.layer().values().attr("type", "text").trim();
            return !"checkbox".equalsIgnoreCase(type) && !"radio".equalsIgnoreCase(type);
        }
        return false;
    }

    private static boolean hasActionFor(HtmlNode node, int hostButton) {
        int domButton = SessionInput.domButton(hostButton);
        String attribute = domButton == 0 ? "onclick" : (domButton == 2 ? "oncontextmenu" : "onauxclick");
        String eventType = domButton == 0 ? "click" : (domButton == 2 ? "contextmenu" : "auxclick");
        for (HtmlNode current = node; current != null; current = current.parent()) {
            String inlineAction = current.getAttribute(attribute);
            if (inlineAction != null && !inlineAction.isEmpty()) return true;
            if (current.getEventListenersSnapshot().stream().anyMatch(entry -> eventType.equalsIgnoreCase(entry.type()))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void pressed(SessionInput.PressResult result) {
        if (result == null || result.consumed() || result.hit() == null) return;

        SessionContext session = ClientWebManager.getSession(d.sessionId());
        SceneHit hit = result.hit();
        if (session == null) return;

        int button = result.hostButton();
        String baseId = hit.baseId();
        HtmlNode hitNode = hit.node();
        String tag = hitNode != null ? hitNode.tag : "";

        if (Scene3DTags.isScene(tag)) {
            d.unfocusWebInput();
            if (button == 2) {
                WebSceneContext.getOrCreate(d.sessionId(), baseId).resetCamera();
            } else {
                activeSceneId = baseId;
                activeSceneMouseButton = button;
            }
            return;
        }

        if (ElementTraits.isTextarea(tag) && button == 0) {
            d.unfocusWebInput();
            session.view().edits().focus(baseId, false);
            d.focusWebTextarea(hit, hit.localX(), hit.localY());
            return;
        }

        boolean isTextInput = "input".equalsIgnoreCase(tag) && ElementTraits.isTextControl(hitNode);
        if (isTextInput && button == 0) {
            session.view().edits().focus(baseId, false);
            String curVal = d.getInputValue(baseId);
            if (curVal.isEmpty()) curVal = hit.layer().values().attr("value", "");
            d.focusWebInput(gestureScreen, baseId, curVal);
            if (hitNode != null) d.placeCaret(hitNode, hit, hit.localX(), hit.localY());
            return;
        }

        d.unfocusWebInput();

        if (hit.layer().isText() && hit.text() != null && button == 0) {
            TextSelection sel = session.input().textSelection();
            if (sel != null) {
                int charOffset = estimateCharOffset(hit, hit.localX());
                sel.startSelection(baseId, charOffset);
            }
        }

        HtmlNode domNode = session.view().findInteractiveNode(baseId);
        d.inputFocus().press(domNode);
        boolean isSelectElement = ElementTraits.isSelect(tag) || (domNode != null && ElementTraits.isSelect(domNode.tag));
        if (isSelectElement && button == 0) {
            HtmlNode selectNode = domNode != null && ElementTraits.isSelect(domNode.tag) ? domNode : session.view().findNode(baseId);
            d.select().open(selectNode);
            return;
        }

        if ("input".equalsIgnoreCase(tag) && "range".equalsIgnoreCase(hit.layer().values().attr("type", "")) && button == 0) {
            HtmlNode updated = session.view().findNode(baseId);
            if (updated != null && updated.hasAttribute("value")) {
                String val = updated.getAttribute("value");
                if (d.state() != null) d.state().notifyElementModelChanged(baseId, val);
                if (gestureInputChanged != null) gestureInputChanged.accept(baseId, val);
            }
            return;
        }

        if (button == 0 && "true".equalsIgnoreCase(hit.layer().values().attr("draggable"))) {
            String label = (domNode != null && !domNode.getTextContent().isEmpty()) ? domNode.getTextContent().trim() : baseId;
            d.dragDropControllerInternal().startDrag(baseId, label);
        }
    }

    @Override
    public boolean scrollHandled(SceneHit hit, double scrollY) {
        if (hit == null || hit.node() == null) return false;
        String tag = hit.node().tag;
        if (Scene3DTags.isScene(tag)) {
            WebSceneContext.getOrCreate(d.sessionId(), hit.baseId()).addZoom((float) (scrollY * 0.12));
            return true;
        }
        if (ElementTraits.isTextarea(tag)) {
            return true; // textarea の上のホイールは画面へ流さない（以前の行のスクロールの欄は描画が読んでいなかったので消した。M4-3a）
        }
        return false;
    }

    /** 押下から解放まで GUI のコールバックを運ぶ。 */
    final class GuiClickSink implements SessionInput.ClickSink {
        private final BiConsumer<String, String> onInputChanged;
        private final ClientDomEventDispatcher.TriActionCallback onWebAction;
        private boolean invoked;

        GuiClickSink(BiConsumer<String, String> onInputChanged,
                             ClientDomEventDispatcher.TriActionCallback onWebAction) {
            this.onInputChanged = onInputChanged;
            this.onWebAction = onWebAction;
        }

        @Override
        public void action(String action, SceneHit clicked, int button) {
            invoked = true;
            if (onWebAction != null) onWebAction.onAction(action, clicked, button);
        }

        @Override
        public void inputChanged(String elementId, String value) {
            if (onInputChanged != null) onInputChanged.accept(elementId, value);
        }

        @Override
        public void clickDelegate(com.nishiyu.enderframelib.common.UiInput input, HtmlNode target, double x, double y, int hostButton) {
            SessionContext session = ClientWebManager.getSession(d.sessionId());
            SceneLocation loc = session != null && target != null ? session.view().locate(target) : null;
            SceneHit targetHit = loc != null ? new SceneHit(loc.layer(), 0, 0, null, loc.x(), loc.y(), null) : null;
            input.dispatchClick(target, x, y, hostButton, targetHit, this);
        }

        boolean invoked() {
            return invoked;
        }
    }

    /**
     * 要素の書体で測った、{@code localX}（要素の左端からの CSS px）に最も近い字の境目。レイアウトと同じ書体（{@link McFontResolver}）で測る
     * （論理のスレッド。M3f-9b で画面の Minecraft の書体で測るのをやめた）。システムの書体なら描画と同じ字の位置（詰めを含む）で決める。
     */
    public static int estimateCharOffset(SceneHit hit, double localX) {
        String text = hit != null ? hit.text() : null;
        if (text == null || text.isEmpty() || localX <= 0) return 0;
        var layer = hit.layer();
        String family = layer != null && layer.style != null ? layer.style.typed().inherited.fontFamily : null;
        FontStyle style = WebFontManager.fontStyleFor(layer);
        FontFace face = McFontResolver.INSTANCE.resolve(family);
        if (face instanceof OutlineFontFace outline) return OutlineFontFace.nearestBoundary(text, outline.positions(text, style), localX);
        float[] positions = new float[text.length() + 1];
        for (int i = 1; i <= text.length(); i++) positions[i] = face.advance(text.substring(0, i), style);
        return OutlineFontFace.nearestBoundary(text, positions, localX);
    }

    boolean handleMouseDragged(double webX, double webY, double dragX, double dragY, float guiScaleFactor, BiConsumer<String, String> onInputChanged) {
        if (!activeSceneId.isEmpty()) {
            WebSceneContext scene = WebSceneContext.getOrCreate(d.sessionId(), activeSceneId);
            if (activeSceneMouseButton == 0) {
                scene.addRotation((float) (dragY * 0.8), (float) (dragX * 0.8));
            } else if (activeSceneMouseButton == 1) {
                scene.addPan((float) (dragX / guiScaleFactor), (float) (dragY / guiScaleFactor));
            }
            return true;
        }

        SessionContext inputSession = ClientWebManager.getOrCreateSession(d.sessionId());
        if (inputSession.input().drag(webX, webY)) {
            SessionContext session = ClientWebManager.getSession(d.sessionId());
            if (session != null && !session.view().activePressedId().isEmpty()) {
                String baseId = session.view().activePressedId();
                HtmlNode updated = session.view().findNode(baseId);
                if (updated != null && "input".equalsIgnoreCase(updated.tag)
                        && "range".equalsIgnoreCase(updated.getAttributeOr("type", ""))
                        && updated.hasAttribute("value")) {
                    String val = updated.getAttribute("value");
                    if (d.state() != null) d.state().notifyElementModelChanged(baseId, val);
                    if (onInputChanged != null) onInputChanged.accept(baseId, val);
                }
            }
            return true;
        }

        SessionContext session = ClientWebManager.getSession(d.sessionId());
        TextSelection sel = session != null ? session.input().textSelection() : null;
        if (sel != null && !sel.anchorNodeId().isEmpty()) {
            SceneHit dragHit = session.view().hitTest(webX, webY);
            if (dragHit != null && dragHit.text() != null) {
                if (sel.anchorNodeId().equals(dragHit.baseId())) {
                    int offset = estimateCharOffset(dragHit, dragHit.localX());
                    sel.updateWithinNode(sel.anchorNodeId(), offset, dragHit.text());
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 次の解放でクリックを合成しない（押下状態の解除は通常どおり行う）。
     * 画面側が押下をドラッグ操作として扱った場合、解放位置の要素へクリックが届かないようにする。
     */
    void suppressNextClick() {
        this.suppressNextClick = true;
    }

    void handleMouseReleased(double webX, double webY, int button, WebDragDropController.DropCallback onWebDrop) {
        if (d.inputFocus().pointerButton(button, false)) return; // 捕捉している受け手へ（P6c の口）
        boolean synthesizeClick = !suppressNextClick;
        suppressNextClick = false;
        if (suppressNextRelease) {
            suppressNextRelease = false;
            activeSceneId = "";
            lastClickSink = SessionInput.ClickSink.NONE;
            return;
        }
        activeSceneId = "";
        SessionContext session = ClientWebManager.getOrCreateSession(d.sessionId());
        session.input().release(webX, webY, button, synthesizeClick, lastClickSink);
        lastClickSink = SessionInput.ClickSink.NONE;
        d.dragDropControllerInternal().handleRelease(d.sessionId(), webX, webY, onWebDrop);
    }

    /** {@code modifiers}: Minecraft のスレッドで読んだ修飾キー（{@link ScreenKeyboard#hostModifiers}）。 */
    boolean handleMouseScrolled(double webX, double webY, double scrollX, double scrollY, int modifiers) {
        SessionContext session = ClientWebManager.getSession(d.sessionId());
        if (session == null) return false;
        // ホイールの 1 目盛りの量は利用者の設定（Scroll Speed Multiplier）。:core は設定を読まない（M6a-3）
        session.input().scrolling().wheelStep(com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig.scrollSensitivity);
        return session.input().scroll(webX, webY, scrollX, scrollY, (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL) != 0,
                (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0, (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_ALT) != 0, this);
    }
}
