package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.common.ElementInspector;
import com.nishiyu.enderframelib.common.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.core.dom.node.ElementTraits;
import com.nishiyu.enderframelib.core.layout.model.LayoutMetrics;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import com.nishiyu.enderframelib.core.paint.scene.SceneLocation;
import com.nishiyu.enderframelib.core.paint.scene.SceneQuery;
import com.nishiyu.enderframelib.core.text.font.OutlineFontFace;
import com.nishiyu.enderframelib.client.renderer.WebFontManager;

import com.nishiyu.enderframelib.api.event.UIEvents;
import com.nishiyu.enderframelib.client.ClientDomEventDispatcher;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionInput;
import com.nishiyu.enderframelib.common.InputFocus;
import com.nishiyu.enderframelib.common.SelectController;
import com.nishiyu.enderframelib.common.TextEditController;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import com.nishiyu.enderframelib.client.renderer.WebSceneContext;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.scene3d.Scene3DTags;
import com.nishiyu.enderframelib.core.text.model.TextSelection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

public class EnderScreenDelegate implements SessionInput.Host {

    private final String sessionId;
    private final ReactiveStateStore state;
    private final WebViewport viewport;
    private final WebActionRouter router;
    private final WebDragDropController dragDropController;

    private String activeSceneId = "";
    private int activeSceneMouseButton = 0;

    private final ClientScreenInteractionManager.IClientEventCallback eventCallback;

    /** 押下から解放まで有効な、GUI のコールバックをまとめたクリックの受け皿。 */
    private SessionInput.ClickSink lastClickSink = SessionInput.ClickSink.NONE;
    private boolean suppressNextRelease = false;
    private boolean suppressNextClick = false;
    private Screen gestureScreen;
    private Font gestureFont;
    private BiConsumer<String, String> gestureInputChanged;

    public EnderScreenDelegate(String sessionId, ReactiveStateStore state) {
        this.sessionId = sessionId;
        this.state = state;
        this.viewport = new WebViewport();
        this.router = new WebActionRouter(sessionId);
        this.dragDropController = new WebDragDropController();

        this.eventCallback = (sid, elementId, eventName, actionName, value) -> {
            if (!this.sessionId.equals(sid)) return false;
            return router.dispatch(actionName, elementId, eventName, value);
        };
        ClientWebManager.getOrCreateSession(sessionId).input().setLocalEventCallback(this.eventCallback);
    }

    public WebViewport viewport() { return viewport; }
    public WebActionRouter router() { return router; }
    /** {@code <select>} の一覧（M4-3b。スタンドアロンと同じ部品 {@link SelectController}。一覧は面の重ね描きで描く）。 */
    private SelectController select() {
        return ClientWebManager.getOrCreateSession(sessionId).input().select();
    }

    /** 入力の行き先（フォーカスの移動・ポインタの捕捉。M4-3b。スタンドアロンと同じ部品 {@link InputFocus}）。 */
    public InputFocus inputFocus() {
        return ClientWebManager.getOrCreateSession(sessionId).input().focus();
    }

    /** ポインタが {@code <select>} の一覧の上にあればハイライトを動かして true（文書のホバーへは渡さない）。 */
    public boolean hoverSelectDropdown(double webX, double webY) {
        if (!select().contains(webX, webY)) return false;
        select().hover(webX, webY);
        return true;
    }

    /** 開いている一覧の持ち主の id（閉じていれば空）。 */
    public String openSelectId() {
        return select().openSelectId();
    }

    /** ポインタの移動。捕捉されていれば相対の移動で受け手へ渡して true（文書のホバーへは渡さない。P6c の口）。 */
    public boolean pointerCaptured(double webX, double webY) {
        return inputFocus().pointerMoved(webX, webY);
    }
    public WebDragDropController dragDropController() { return dragDropController; }

    public int getVirtualWidth() { return viewport.virtualWidth(); }
    public int getVirtualHeight() { return viewport.virtualHeight(); }
    public float getGuiScaleFactor() { return viewport.guiScaleFactor(); }
    public float getOffsetX() { return viewport.offsetX(); }
    public float getOffsetY() { return viewport.offsetY(); }
    public double toWebX(double mouseX) { return viewport.toWebX(mouseX); }
    public double toWebY(double mouseY) { return viewport.toWebY(mouseY); }
    public Rect2i toScreenRect(int webX, int webY, int webW, int webH) { return viewport.toScreenRect(webX, webY, webW, webH); }
    public Rect2i getViewportBounds() { return viewport.getViewportBounds(); }

    public void clearHandlers() { router.clear(); }
    public void onAction(String actionName, Runnable handler) { router.onAction(actionName, handler); }
    public void onActionPrefix(String prefix, Consumer<String> payloadHandler) { router.onActionPrefix(prefix, payloadHandler); }
    public void sendServerAction(String actionName, Object value) { router.sendServerAction(actionName, value); }
    public boolean dispatchRoutedAction(String action) { return router.dispatch(action); }

    public void renderDevToolsInspector(GuiGraphics guiGraphics, Font font, int webX, int webY, int virtualWidth, int virtualHeight) {
        WebDevTools.renderInspector(guiGraphics, font, webX, webY, virtualWidth, virtualHeight, sessionId);
    }

    /** テキスト欄の編集（M4-3a。スタンドアロンのビューと同じ部品 {@link TextEditController}）。 */
    private TextEditController edit() {
        return ClientWebManager.getOrCreateSession(sessionId).input().textEdit();
    }

    /** いま編集している欄（無ければ null）。 */
    private HtmlNode activeField() {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null || session.input().activeInputId().isEmpty()) return null;
        HtmlNode node = session.view().findNode(session.input().activeInputBaseId());
        return TextEditController.isTextField(node) ? node : null;
    }

    /** 欄の上の押下の位置（層の中の座標）でキャレットを置く（続けて押すと単語・行を選ぶ）。座標が無ければ末尾。 */
    private void placeCaret(HtmlNode field, SceneHit hit, double localX, double localY) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        var loc = session != null && hit != null ? session.view().locate(field) : null;
        if (loc == null || localX < 0 || localY < 0) {
            edit().placeCaret(field, TextEditController.valueOf(field).length(), false);
        } else {
            edit().press(field, loc.x() + localX, loc.y() + localY);
            edit().release();
        }
    }

    public void focusWebTextarea(Font font, SceneHit hit, double localX, double localY) {
        if (hit == null) return;
        String baseId = hit.baseId();
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.input().activateInput(baseId + "_textarea", baseId);
        HtmlNode field = session.view().findNode(baseId);
        if (TextEditController.isTextField(field)) placeCaret(field, hit, localX, localY);
    }

    public void updateViewport(int screenW, int screenH, int currentVirtualW, int currentVirtualH, boolean fullscreenResponsive, float marginRatio) {
        viewport.update(screenW, screenH, currentVirtualW, currentVirtualH, fullscreenResponsive, marginRatio, sessionId);
    }

    public void syncInputValueToDomNodes(String baseId, String safeVal) {
        String cleanVal = safeVal != null ? safeVal : "";
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode vNode = session != null ? session.view().findNode(baseId) : null;
        if (vNode != null) vNode.setAttribute("value", cleanVal);
        ClientWebManager.getOrCreateSession(sessionId).input().updateInputLocally(baseId + "_input", cleanVal);
    }

    public void focusWebInput(Screen screen, String inputElementId, String currentText) {
        if (keyboardMode() == KeyboardMode.TEXTAREA_EDITING) {
            unfocusWebInput();
        }
        String baseId = inputElementId;
        setFocusedDomElement(baseId);
        String renderInputId = baseId + "_input";
        String safeVal = currentText != null ? currentText : "";

        ClientWebManager.getOrCreateSession(sessionId).input().activateInput(renderInputId, baseId);
        ClientWebManager.getOrCreateSession(sessionId).input().setLastCommittedValue(baseId, safeVal);
        syncInputValueToDomNodes(baseId, safeVal);
        HtmlNode field = activeField();
        if (field != null) edit().placeCaret(field, safeVal.length(), false); // キャレットは末尾（押した位置へは呼ぶ側が置く）
    }

    public void unfocusWebInput() {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null && !session.input().activeInputId().isEmpty()) {
            String baseId = session.input().activeInputBaseId();
            HtmlNode field = activeField();
            session.input().submitInput(baseId, field != null ? TextEditController.valueOf(field) : "");
            session.input().setActiveInputId("");
        }
        edit().release();
    }

    public void setFocusedDomElement(String baseId) {
        setFocusedDomElement(baseId, false);
    }

    public void setFocusedDomElement(String baseId, boolean focusVisible) {
        String safeNext = baseId != null ? baseId : "";
        SessionContext session = safeNext.isEmpty() ? ClientWebManager.getSession(sessionId) : ClientWebManager.getOrCreateSession(sessionId);
        if (session != null) session.view().edits().focus(safeNext, focusVisible);
    }

    public void renderOverlays(GuiGraphics guiGraphics, Font font,
                               int webX, int webY, int virtualWidth, int virtualHeight, boolean devToolsEnabled) {
        RenderSystem.disableDepthTest();
        try {
            dragDropController.renderGhost(guiGraphics, font, webX, webY);
            if (devToolsEnabled) {
                WebDevTools.renderInspector(guiGraphics, font, webX, webY, virtualWidth, virtualHeight, sessionId);
            }
        } finally {
            RenderSystem.enableDepthTest();
        }
    }

    public boolean handleMouseClicked(
            Screen screen, Font font, double webX, double webY, int button,
            BiConsumer<String, String> onInputChanged,
            ClientDomEventDispatcher.TriActionCallback onWebAction
    ) {
        if (inputFocus().pointerButton(button, true)) return true; // 捕捉している受け手へ（P6c の口）
        if (select().isOpen() && button == 0) {
            // 一覧が開いている間の押下は、選ぶか閉じるかだけ。閉じる押下が select 自身なら開き直さない（スタンドアロンと同じ部品）
            if (select().press(webX, webY, (owner, value) -> notifyChosen(owner.key(), value, onInputChanged))) {
                this.suppressNextRelease = true;
                return true;
            }
        }

        this.gestureScreen = screen;
        this.gestureFont = font;
        this.gestureInputChanged = onInputChanged;
        this.lastClickSink = new GuiClickSink(onInputChanged, onWebAction);

        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        SessionInput.PressResult result = session.input().press(webX, webY, button, this);
        if (result == null) {
            unfocusWebInput();
            setFocusedDomElement("", false);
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
        for (HtmlNode current = node; current != null; current = current.parent) {
            String inlineAction = current.attrs.get(attribute);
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

        SessionContext session = ClientWebManager.getSession(sessionId);
        SceneHit hit = result.hit();
        if (session == null) return;

        int button = result.hostButton();
        String baseId = hit.baseId();
        HtmlNode hitNode = hit.node();
        String tag = hitNode != null ? hitNode.tag : "";

        if (Scene3DTags.isScene(tag)) {
            unfocusWebInput();
            if (button == 2) {
                WebSceneContext.getOrCreate(sessionId, baseId).resetCamera();
            } else {
                activeSceneId = baseId;
                activeSceneMouseButton = button;
            }
            return;
        }

        if (ElementTraits.isTextarea(tag) && button == 0) {
            unfocusWebInput();
            session.view().edits().focus(baseId, false);
            focusWebTextarea(gestureFont, hit, hit.localX(), hit.localY());
            return;
        }

        boolean isTextInput = "input".equalsIgnoreCase(tag) && ElementTraits.isTextControl(hitNode);
        if (isTextInput && button == 0) {
            session.view().edits().focus(baseId, false);
            String curVal = getInputValue(baseId);
            if (curVal.isEmpty()) curVal = hit.layer().values().attr("value", "");
            focusWebInput(gestureScreen, baseId, curVal);
            if (hitNode != null) placeCaret(hitNode, hit, hit.localX(), hit.localY());
            return;
        }

        unfocusWebInput();

        if (hit.layer().isText() && hit.text() != null && button == 0) {
            TextSelection sel = session.input().textSelection();
            if (sel != null) {
                int charOffset = estimateCharOffset(hit, gestureFont, hit.localX());
                sel.startSelection(baseId, charOffset);
            }
        }

        HtmlNode domNode = session.view().findInteractiveNode(baseId);
        inputFocus().press(domNode);
        boolean isSelectElement = ElementTraits.isSelect(tag) || (domNode != null && ElementTraits.isSelect(domNode.tag));
        if (isSelectElement && button == 0) {
            HtmlNode selectNode = domNode != null && ElementTraits.isSelect(domNode.tag) ? domNode : session.view().findNode(baseId);
            select().open(selectNode);
            return;
        }

        if ("input".equalsIgnoreCase(tag) && "range".equalsIgnoreCase(hit.layer().values().attr("type", "")) && button == 0) {
            HtmlNode updated = session.view().findNode(baseId);
            if (updated != null && updated.attrs.containsKey("value")) {
                String val = updated.attrs.get("value");
                if (this.state != null) this.state.notifyElementModelChanged(baseId, val);
                if (gestureInputChanged != null) gestureInputChanged.accept(baseId, val);
            }
            return;
        }

        if (button == 0 && "true".equalsIgnoreCase(hit.layer().values().attr("draggable"))) {
            String label = (domNode != null && !domNode.getTextContent().isEmpty()) ? domNode.getTextContent().trim() : baseId;
            dragDropController.startDrag(baseId, label);
        }
    }

    @Override
    public boolean scrollHandled(SceneHit hit, double scrollY) {
        if (hit == null || hit.node() == null) return false;
        String tag = hit.node().tag;
        if (Scene3DTags.isScene(tag)) {
            WebSceneContext.getOrCreate(sessionId, hit.baseId()).addZoom((float) (scrollY * 0.12));
            return true;
        }
        if (ElementTraits.isTextarea(tag)) {
            return true; // textarea の上のホイールは画面へ流さない（以前の行のスクロールの欄は描画が読んでいなかったので消した。M4-3a）
        }
        return false;
    }

    /** 押下から解放まで GUI のコールバックを運ぶ。 */
    private final class GuiClickSink implements SessionInput.ClickSink {
        private final BiConsumer<String, String> onInputChanged;
        private final ClientDomEventDispatcher.TriActionCallback onWebAction;
        private boolean invoked;

        private GuiClickSink(BiConsumer<String, String> onInputChanged,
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
            SessionContext session = ClientWebManager.getSession(sessionId);
            SceneLocation loc = session != null && target != null ? session.view().locate(target) : null;
            SceneHit targetHit = loc != null ? new SceneHit(loc.layer(), 0, 0, null, loc.x(), loc.y(), null) : null;
            input.dispatchClick(target, x, y, hostButton, targetHit, this);
        }

        private boolean invoked() {
            return invoked;
        }
    }

    /** 値を送る（{@code input} と {@code change}）。値を変えた後で画面の状態と呼ぶ側へ知らせる。 */
    private void commitValue(String baseId, String value, BiConsumer<String, String> onInputChanged) {
        ClientWebManager.getOrCreateSession(sessionId).input().submitInput(baseId, value);
        notifyChosen(baseId, value, onInputChanged);
    }

    /** 選んだ・送った値を画面の状態と呼ぶ側へ知らせる（DOM への反映は済んでいる）。 */
    private void notifyChosen(String baseId, String value, BiConsumer<String, String> onInputChanged) {
        if (this.state != null) this.state.notifyElementModelChanged(baseId, value);
        if (onInputChanged != null) onInputChanged.accept(baseId, value);
    }

    /**
     * 要素の書体で測った、{@code localX}（要素の左端からの CSS px）に最も近い字の境目。
     * システムの書体なら描画と同じ字の位置（詰めを含む）で決める。
     */
    public static int estimateCharOffset(SceneHit hit, Font fallback, double localX) {
        if (hit == null) return 0;
        String text = hit.text();
        OutlineFontFace face = WebFontManager.outlineFaceFor(hit.layer());
        if (face == null || text == null) return estimateCharOffset(fallback, text, localX);
        return OutlineFontFace.nearestBoundary(text, face.positions(text, WebFontManager.fontStyleFor(hit.layer())), localX);
    }

    public static int estimateCharOffset(Font font, String text, double localX) {
        if (text == null || text.isEmpty() || font == null || localX <= 0) return 0;
        int len = text.length();
        int prevW = 0;
        for (int i = 1; i <= len; i++) {
            int curW = font.width(text.substring(0, i));
            if (localX < (prevW + curW) / 2.0) {
                return i - 1;
            }
            prevW = curW;
        }
        return len;
    }

    public boolean handleMouseDragged(double webX, double webY, double dragX, double dragY, float guiScaleFactor, BiConsumer<String, String> onInputChanged) {
        if (!activeSceneId.isEmpty()) {
            WebSceneContext scene = WebSceneContext.getOrCreate(sessionId, activeSceneId);
            if (activeSceneMouseButton == 0) {
                scene.addRotation((float) (dragY * 0.8), (float) (dragX * 0.8));
            } else if (activeSceneMouseButton == 1) {
                scene.addPan((float) (dragX / guiScaleFactor), (float) (dragY / guiScaleFactor));
            }
            return true;
        }

        SessionContext inputSession = ClientWebManager.getOrCreateSession(sessionId);
        if (inputSession.input().drag(webX, webY)) {
            SessionContext session = ClientWebManager.getSession(sessionId);
            if (session != null && !session.view().activePressedId().isEmpty()) {
                String baseId = session.view().activePressedId();
                HtmlNode updated = session.view().findNode(baseId);
                if (updated != null && "input".equalsIgnoreCase(updated.tag)
                        && "range".equalsIgnoreCase(updated.attrs.getOrDefault("type", ""))
                        && updated.attrs.containsKey("value")) {
                    String val = updated.attrs.get("value");
                    if (this.state != null) this.state.notifyElementModelChanged(baseId, val);
                    if (onInputChanged != null) onInputChanged.accept(baseId, val);
                }
            }
            return true;
        }

        SessionContext session = ClientWebManager.getSession(sessionId);
        TextSelection sel = session != null ? session.input().textSelection() : null;
        if (sel != null && !sel.anchorNodeId().isEmpty()) {
            SceneHit dragHit = session.view().hitTest(webX, webY);
            if (dragHit != null && dragHit.text() != null) {
                if (sel.anchorNodeId().equals(dragHit.baseId())) {
                    Font font = Minecraft.getInstance().font;
                    int offset = estimateCharOffset(dragHit, font, dragHit.localX());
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
    public void suppressNextClick() {
        this.suppressNextClick = true;
    }

    public void handleMouseReleased(double webX, double webY, int button, WebDragDropController.DropCallback onWebDrop) {
        if (inputFocus().pointerButton(button, false)) return; // 捕捉している受け手へ（P6c の口）
        boolean synthesizeClick = !suppressNextClick;
        suppressNextClick = false;
        if (suppressNextRelease) {
            suppressNextRelease = false;
            activeSceneId = "";
            lastClickSink = SessionInput.ClickSink.NONE;
            return;
        }
        activeSceneId = "";
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.input().release(webX, webY, button, synthesizeClick, lastClickSink);
        lastClickSink = SessionInput.ClickSink.NONE;
        dragDropController.handleRelease(sessionId, webX, webY, onWebDrop);
    }

    public boolean handleMouseScrolled(double webX, double webY, double scrollX, double scrollY) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return false;
        return session.input().scroll(webX, webY, scrollX, scrollY,
                safeHasControlDown(), safeHasShiftDown(), safeHasAltDown(), this);
    }

    public boolean handleCharTyped(char codePoint, int modifiers, BiConsumer<String, String> onInputChanged) {
        HtmlNode field = activeField();
        if (field == null || codePoint < 0x20 || codePoint == 0x7F) return false;
        if (edit().typeCodePoint(field, codePoint)) notifyEdited(field, onInputChanged);
        return true; // 編集中の文字は止められても画面のショートカットへ流さない
    }

    /** 欄の値が変わったことを画面の状態と呼ぶ側へ知らせる。 */
    private void notifyEdited(HtmlNode field, BiConsumer<String, String> onInputChanged) {
        String baseId = field.key();
        String value = TextEditController.valueOf(field);
        if (this.state != null) this.state.notifyElementModelChanged(baseId, value);
        if (onInputChanged != null) onInputChanged.accept(baseId, value);
    }

    /** 修飾キー（GLFW）に、Minecraft が押していると知っている修飾キーを足す。 */
    private static int currentModifiers(int modifiers) {
        int mods = modifiers;
        if (safeHasControlDown()) mods |= GLFW.GLFW_MOD_CONTROL;
        if (safeHasShiftDown()) mods |= GLFW.GLFW_MOD_SHIFT;
        if (safeHasAltDown()) mods |= GLFW.GLFW_MOD_ALT;
        return mods;
    }

    private enum KeyboardMode {
        TEXTAREA_EDITING, SINGLE_LINE_INPUT, NAVIGATION
    }

    private KeyboardMode keyboardMode() {
        SessionContext session = ClientWebManager.getSession(sessionId);
        boolean hasActiveInput = session != null && !session.input().activeInputId().isEmpty();
        if (!hasActiveInput) return KeyboardMode.NAVIGATION;
        HtmlNode field = activeField();
        return field != null && ElementTraits.isTextarea(field.tag) ? KeyboardMode.TEXTAREA_EDITING : KeyboardMode.SINGLE_LINE_INPUT;
    }


    private static boolean safeHasControlDown() {
        try {
            return Screen.hasControlDown();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean safeHasShiftDown() {
        try {
            return Screen.hasShiftDown();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean safeHasAltDown() {
        try {
            return Screen.hasAltDown();
        } catch (Throwable t) {
            return false;
        }
    }

    private HtmlNode keyboardEventTarget() {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode target = inputFocus().focused();
        return target != null ? target : (session != null ? session.view().rootNode() : null);
    }

    private UIEvents.Keyboard dispatchKeyEvent(String type, int keyCode, int modifiers) {
        HtmlNode target = keyboardEventTarget();
        if (target == null) return null;
        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0 || safeHasControlDown();
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 || safeHasShiftDown();
        boolean alt = (modifiers & GLFW.GLFW_MOD_ALT) != 0 || safeHasAltDown();
        boolean meta = (modifiers & GLFW.GLFW_MOD_SUPER) != 0;
        return ClientWebManager.getOrCreateSession(sessionId).input()
                .keyEvent(type, target, keyCode, ctrl, shift, alt, meta);
    }

    public boolean handleKeyReleased(int keyCode, int modifiers) {
        UIEvents.Keyboard keyUp = dispatchKeyEvent("keyup", keyCode, modifiers);
        return keyUp != null && keyUp.isDefaultPrevented();
    }

    public boolean handleKeyPressed(Screen screen, Font font, int keyCode, int scanCode, int modifiers,
                                    boolean blockInventoryKey,
                                    BiConsumer<String, String> onInputChanged,
                                    BiConsumer<String, String> onInputSubmitted,
                                    ClientDomEventDispatcher.TriActionCallback onWebAction) {
        if (inputFocus().key(keyCode, modifiers, true)) return true; // 捕捉している受け手が先（Esc は捕捉を放す。P6c の口）
        if (select().isOpen() && select().key(keyCode, (owner, value) -> notifyChosen(owner.key(), value, onInputChanged))) {
            return true; // Tab は一覧を閉じるだけで、続けてフォーカスを移す
        }

        SessionContext session = ClientWebManager.getSession(sessionId);
        UIEvents.Keyboard keyDown = dispatchKeyEvent("keydown", keyCode, modifiers);
        if (keyDown != null && keyDown.isDefaultPrevented()) {
            return true;
        }

        if (keyCode == GLFW.GLFW_KEY_TAB && keyboardMode() != KeyboardMode.TEXTAREA_EDITING) {
            boolean reverse = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 || safeHasShiftDown();
            HtmlNode to = inputFocus().next(reverse ? -1 : 1);
            if (to != null) applyFocus(screen, to);
            return to != null;
        }

        switch (keyboardMode()) {
            case TEXTAREA_EDITING -> {
                HtmlNode field = activeField();
                int mods = currentModifiers(modifiers);
                boolean plain = (mods & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_ALT | GLFW.GLFW_MOD_SUPER)) == 0;
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) { // Minecraft の作法: Esc で編集を抜ける（値は打つたびに入っている）
                    if (session != null) session.input().setActiveInputId("");
                    edit().release();
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_SPACE) return true; // 空白は文字の入力で入る
                boolean changed;
                if (plain && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) { // 改行と字下げを引き継ぐ
                    String text = TextEditController.valueOf(field);
                    int caret = edit().state(field).caret;
                    int lineStart = text.lastIndexOf('\n', Math.max(0, caret - 1)) + 1;
                    int indent = 0;
                    while (lineStart + indent < caret && text.charAt(lineStart + indent) == ' ') indent++;
                    changed = edit().type(field, "\n" + " ".repeat(indent));
                } else if (plain && keyCode == GLFW.GLFW_KEY_TAB) {
                    changed = edit().type(field, "  ");
                } else if (edit().key(field, keyCode, mods)) {
                    changed = true;
                } else {
                    if (isInventoryKey(keyCode, scanCode)) return true;
                    break;
                }
                if (changed) notifyEdited(field, onInputChanged);
                return true;
            }
            case SINGLE_LINE_INPUT -> {
                HtmlNode field = activeField();
                String baseId = session != null ? session.input().activeInputBaseId() : "";
                if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                    unfocusWebInput();
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    String val = field != null ? TextEditController.valueOf(field) : "";
                    ClientWebManager.getOrCreateSession(sessionId).input().submitInput(baseId, val);
                    if (onInputSubmitted != null) onInputSubmitted.accept(baseId, val);
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_SPACE) return true; // 空白は文字の入力で入る
                if (field != null && edit().key(field, keyCode, currentModifiers(modifiers))) {
                    notifyEdited(field, onInputChanged);
                    return true;
                }
                if (isInventoryKey(keyCode, scanCode)) return true;
            }
            case NAVIGATION -> { }
        }

        if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT) {
            HtmlNode node = inputFocus().focused();
            if (node != null && "input".equalsIgnoreCase(node.tag) && "range".equalsIgnoreCase(node.attrs.getOrDefault("type", ""))) {
                int dir = (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_RIGHT) ? 1 : -1;
                return adjustFocusedRangeSlider(node.key(), dir, onInputChanged);
            }
            HtmlNode to = inputFocus().spatial(keyCode);
            if (to != null) applyFocus(screen, to);
            return to != null;
        }

        if (keyCode == GLFW.GLFW_KEY_C && (modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            TextSelection sel = session != null ? session.input().textSelection() : null;
            if (sel != null && !sel.isEmpty()) {
                Minecraft.getInstance().keyboardHandler.setClipboard(sel.selectedText());
                return true;
            }
        }

        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER || keyCode == GLFW.GLFW_KEY_SPACE) {
            HtmlNode node = inputFocus().focused();
            if (node != null) return dispatchActivateToNode(node, onInputChanged, onWebAction);
        }

        return false;
    }

    private static boolean isInventoryKey(int keyCode, int scanCode) {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.options != null && mc.options.keyInventory != null && mc.options.keyInventory.matches(keyCode, scanCode);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean dispatchActivateToNode(HtmlNode node,
                                           BiConsumer<String, String> onInputChanged,
                                           ClientDomEventDispatcher.TriActionCallback onWebAction) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        SceneLocation loc = session != null && node != null ? session.view().locate(node) : null;
        SceneHit hit = loc != null ? new SceneHit(loc.layer(), 0, 0, null, loc.x(), loc.y(), null) : null;
        if (hit != null) {
            ClientScreenInteractionManager.playElementSound(hit);
        }
        GuiClickSink sink = new GuiClickSink(onInputChanged, onWebAction);
        ClientWebManager.getOrCreateSession(sessionId).input().dispatchClick(node, 0, 0, 0, hit, sink);
        return sink.invoked();
    }

    /** キーボードでフォーカスを移した先が文字の欄なら編集を始める（それ以外はフォーカスだけ）。 */
    private void applyFocus(Screen screen, HtmlNode node) {
        unfocusWebInput();
        String baseId = node.key();
        setFocusedDomElement(baseId, true);

        if ("input".equalsIgnoreCase(node.tag)) {
            String inputType = node.attrs.getOrDefault("type", "text").toLowerCase(Locale.ROOT);
            if (!"checkbox".equals(inputType) && !"radio".equals(inputType) && !"range".equals(inputType) && !"color".equals(inputType)) {
                if (screen != null) {
                    SessionContext session = ClientWebManager.getSession(sessionId);
                    HtmlNode vNode = session != null ? session.view().findNode(baseId) : null;
                    String val = (vNode != null) ? vNode.attrs.getOrDefault("value", "") : "";
                    focusWebInput(screen, baseId, val);
                    ClientWebManager.getOrCreateSession(sessionId).view().edits().focus(baseId, true);
                }
            }
        }
    }

    private boolean adjustFocusedRangeSlider(String focusedId, int dir, BiConsumer<String, String> onInputChanged) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode node = session != null ? session.view().findNode(focusedId) : null;
        if (node == null || !"input".equalsIgnoreCase(node.tag)) return false;

        double min = 0, max = 100, step = 1, cur = 50;
        try { min = Double.parseDouble(node.attrs.getOrDefault("min", "0")); } catch (Exception ignored) {}
        try { max = Double.parseDouble(node.attrs.getOrDefault("max", "100")); } catch (Exception ignored) {}
        try { step = Double.parseDouble(node.attrs.getOrDefault("step", String.valueOf((max - min) / 20.0))); } catch (Exception ignored) {}
        try { cur = Double.parseDouble(node.attrs.getOrDefault("value", String.valueOf(min))); } catch (Exception ignored) {}
        if (step <= 0) step = 1;

        double next = Math.clamp(cur + dir * step, min, max);
        String formatted = (step == Math.floor(step) && min == Math.floor(min))
                ? String.valueOf(Math.round(next))
                : String.format(Locale.ROOT, "%.2f", next);

        session.view().edits().attribute(focusedId, "value", formatted, false);
        if (this.state != null) this.state.notifyElementModelChanged(focusedId, formatted);
        if (onInputChanged != null) onInputChanged.accept(focusedId, formatted);
        return true;
    }

    public void setElementText(String id, String text) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode target = session != null ? session.view().findNode(id) : null;
        if (target != null) {
            target.setTextContent(text);
            session.view().requestRender();
        }
    }

    public void setInputValue(String id, String value) {
        String baseId = id;
        String safeVal = value != null ? value : "";
        syncInputValueToDomNodes(baseId, safeVal); // 値は DOM だけにある（キャレットは TextEditController が値の長さへ寄せる）
    }

    public void setTextareaValue(String id, String value) {
        String safeVal = value != null ? value.replace("\r\n", "\n") : "";
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode node = session != null ? session.view().findNode(id) : null;
        if (node != null) node.setAttribute("value", safeVal);
        ClientScreenInteractionManager.updateInputLocally(sessionId, id + "_textarea", safeVal);
    }

    public String getTextareaValue(String id) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode node = session != null ? session.view().findNode(id) : null;
        return node == null ? "" : node.attrs.getOrDefault("value", node.getTextContent());
    }

    public String getInputValue(String id) {
        String baseId = id;
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode node = session != null ? session.view().findNode(baseId) : null;
        return node != null ? node.attrs.getOrDefault("value", "") : "";
    }

    public void addClass(String id, String cls) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode target = session != null ? session.view().findNode(id) : null;
        if (target != null && !target.hasClass(cls)) {
            target.addClass(cls);
            session.view().requestRender();
        }
    }

    public void removeClass(String id, String cls) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode target = session != null ? session.view().findNode(id) : null;
        if (target != null && target.hasClass(cls)) {
            target.removeClass(cls);
            session.view().requestRender();
        }
    }

    public void toggleClass(String id, String cls, boolean enable) {
        if (enable) addClass(id, cls);
        else removeClass(id, cls);
    }

    public void onClose() {
        ClientScreenInteractionManager.clearSessionEventCallback(sessionId, this.eventCallback);
        unfocusWebInput();
        setFocusedDomElement("");
        activeSceneId = "";
        select().close();
        inputFocus().releasePointer();
        dragDropController.clear();
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null) session.view().edits().press("");
    }

    /**
     * 画面が表示から外れたとき（{@code Screen#removed()}）に呼ぶ。
     *
     * <p>ESC による {@code onClose} だけでなく、サーバー側からのコンテナクローズや
     * 別画面への差し替えでも呼ばれるため、Headless State の閲覧者解除はここで行う。</p>
     */
    public void onScreenRemoved() {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null || !session.isHeadlessState()) return;
        try {
            ClientScreenInteractionManager.sendToServer(UiActionC2SPacket.close(sessionId));
        } catch (Exception ignored) {
            // 切断処理中で接続が無い場合。サーバー側はログアウトで閲覧者を外す
        }
    }

    public static class WebDevTools {
        public static void renderInspector(
                GuiGraphics guiGraphics, Font font,
                int webX, int webY, int virtualWidth, int virtualHeight,
                String sessionId
        ) {
            SessionContext session = ClientWebManager.getSession(sessionId);
            if (session == null || session.view().scene() == null) return;
            PoseStack pose = guiGraphics.pose();
            pose.pushPose();
            pose.translate(0, 0, 350f); // 面の上の飾りの奥行き: 選択欄 300 < ドラッグ 320 < DevTools 350

            String banner = " [F12] EnderFrame DevTools | [F5] Hot Reload | [Tab/Arrows] Focus | Viewport: "
                    + virtualWidth + "x" + virtualHeight + " | Mouse: (" + webX + ", " + webY + ") ";
            guiGraphics.fill(0, 0, font.width(banner) + 8, 13, 0xDD11111B);
            guiGraphics.drawString(font, banner, 4, 2, 0xFFA6E3A1, false);

            HtmlNode domNode = ElementInspector.pick(session.view(), webX, webY);
            if (domNode != null && "html".equalsIgnoreCase(domNode.tag)) domNode = null;
            ElementInspector.Info info = domNode != null ? ElementInspector.inspect(session.view(), domNode) : null;

            if (info != null) {
                int x = Math.round(info.x()), y = Math.round(info.y());
                int w = Math.round(info.w()), h = Math.round(info.h());
                if (w > 0 && h > 0) {
                    guiGraphics.renderOutline(x, y, w, h, 0xFF89B4FA);

                    List<String> infoLines = new ArrayList<>();
                    String tagLabel = "<" + domNode.tag + ">";
                    String idLabel = !domNode.key().isEmpty() ? "#" + domNode.key() : "";
                    String clsLabel = !domNode.getClasses().isEmpty() ? "." + String.join(".", domNode.getClasses()) : "";
                    infoLines.add("§b" + tagLabel + " §e" + idLabel + "§a" + clsLabel);
                    infoLines.add("§7Rect: §f" + w + "x" + h + " §7at (" + x + ", " + y + ")");
                    if (domNode.attrs.containsKey("data-model")) infoLines.add("§ddata-model: §f" + domNode.attrs.get("data-model"));
                    if (domNode.attrs.containsKey("data-bind")) infoLines.add("§ddata-bind: §f" + domNode.attrs.get("data-bind"));
                    if (domNode.attrs.containsKey("data-slot")) infoLines.add("§6data-slot: §f#" + domNode.attrs.get("data-slot"));
                    if (domNode.attrs.containsKey("onclick")) infoLines.add("§conclick: §f" + domNode.attrs.get("onclick"));

                    int cardW = 0;
                    for (String line : infoLines) cardW = Math.max(cardW, font.width(line) + 10);
                    int cardH = infoLines.size() * 11 + 6;
                    int cardX = Math.clamp(x, 4, Math.max(4, virtualWidth - cardW - 4));
                    int cardY = (y - cardH - 4 >= 16) ? (y - cardH - 4) : Math.min(virtualHeight - cardH - 4, y + h + 4);

                    guiGraphics.fill(cardX - 1, cardY - 1, cardX + cardW + 1, cardY + cardH + 1, 0xFF89B4FA);
                    guiGraphics.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xEE181825);
                    for (int i = 0; i < infoLines.size(); i++) {
                        guiGraphics.drawString(font, infoLines.get(i), cardX + 5, cardY + 4 + i * 11, 0xFFFFFFFF, false);
                    }
                }
            }

            pose.popPose();
        }
    }

    public static String glfwKeyToDomKey(int keyCode) {
        return switch (keyCode) {
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "Enter";
            case GLFW.GLFW_KEY_ESCAPE -> "Escape";
            case GLFW.GLFW_KEY_BACKSPACE -> "Backspace";
            case GLFW.GLFW_KEY_TAB -> "Tab";
            case GLFW.GLFW_KEY_SPACE -> " ";
            case GLFW.GLFW_KEY_UP -> "ArrowUp";
            case GLFW.GLFW_KEY_DOWN -> "ArrowDown";
            case GLFW.GLFW_KEY_LEFT -> "ArrowLeft";
            case GLFW.GLFW_KEY_RIGHT -> "ArrowRight";
            case GLFW.GLFW_KEY_PAGE_UP -> "PageUp";
            case GLFW.GLFW_KEY_PAGE_DOWN -> "PageDown";
            case GLFW.GLFW_KEY_HOME -> "Home";
            case GLFW.GLFW_KEY_END -> "End";
            case GLFW.GLFW_KEY_DELETE -> "Delete";
            default -> {
                String name = GLFW.glfwGetKeyName(keyCode, 0);
                yield (name != null && !name.isEmpty()) ? name : "Unidentified";
            }
        };
    }

    public static String glfwKeyToDomCode(int keyCode) {
        return switch (keyCode) {
            case GLFW.GLFW_KEY_ENTER -> "Enter";
            case GLFW.GLFW_KEY_KP_ENTER -> "NumpadEnter";
            case GLFW.GLFW_KEY_ESCAPE -> "Escape";
            case GLFW.GLFW_KEY_BACKSPACE -> "Backspace";
            case GLFW.GLFW_KEY_TAB -> "Tab";
            case GLFW.GLFW_KEY_SPACE -> "Space";
            case GLFW.GLFW_KEY_UP -> "ArrowUp";
            case GLFW.GLFW_KEY_DOWN -> "ArrowDown";
            case GLFW.GLFW_KEY_LEFT -> "ArrowLeft";
            case GLFW.GLFW_KEY_RIGHT -> "ArrowRight";
            case GLFW.GLFW_KEY_PAGE_UP -> "PageUp";
            case GLFW.GLFW_KEY_PAGE_DOWN -> "PageDown";
            case GLFW.GLFW_KEY_HOME -> "Home";
            case GLFW.GLFW_KEY_END -> "End";
            case GLFW.GLFW_KEY_DELETE -> "Delete";
            default -> "Key" + keyCode;
        };
    }

    public static class WebActionRouter {
        private final String sessionId;
        private final Map<String, Runnable> exactActionHandlers = new HashMap<>();
        private final Map<String, Consumer<String>> prefixActionHandlers = new LinkedHashMap<>();

        public WebActionRouter(String sessionId) {
            this.sessionId = sessionId;
        }

        public void clear() {
            exactActionHandlers.clear();
            prefixActionHandlers.clear();
        }

        public void onAction(String actionName, Runnable handler) {
            exactActionHandlers.put(actionName, handler);
        }

        public void onActionPrefix(String prefix, Consumer<String> payloadHandler) {
            prefixActionHandlers.put(prefix, payloadHandler);
        }

        public void sendServerAction(String actionName, Object value) {
            sendServerAction(actionName, value, "", "rpc");
        }

        /**
         * DOM のイベントから来たアクションは、要素 ID・イベント名・値（入力欄の値など）を付けて送る。
         * 以前は文脈を捨てて {@code rpc} と空の値で送っていたため、{@code oninput="server:…"} で
         * サーバーが入力値を受け取れなかった（実機で確認）。
         */
        public void sendServerAction(String actionName, Object value, String elementId, String eventName) {
            CompoundTag tag = new CompoundTag();
            tag.putString("ElementId", elementId != null ? elementId : "");
            tag.putString("EventName", eventName != null && !eventName.isEmpty() ? eventName : "rpc");
            tag.putString("ActionName", actionName != null ? actionName : "");
            tag.putString("Value", value != null ? String.valueOf(value) : "");

            SessionContext session = ClientWebManager.getSession(this.sessionId);
            if (session != null && session.isHeadlessState()) {
                String cleanAction = actionName != null && actionName.startsWith("server:")
                        ? actionName.substring(7)
                        : (actionName != null ? actionName : "");
                ClientScreenInteractionManager.sendToServer(new UiActionC2SPacket(this.sessionId, cleanAction, tag));
            } else {
                ClientScreenInteractionManager.sendToServer(new WebActionC2SPacket(this.sessionId, "ui_event", tag));
            }
        }

        public boolean dispatch(String action) {
            return dispatch(action, "", "rpc", "");
        }

        /**
         * アクションを振り分ける。{@code server:name:payload} は書かれた payload を、{@code server:name} は
         * イベントの値（{@code eventValue}）を値として送る。
         */
        public boolean dispatch(String action, String elementId, String eventName, String eventValue) {
            if (action == null || action.isEmpty()) return false;

            if (action.startsWith("server:")) {
                String rest = action.substring(7);
                if (rest.contains(":")) {
                    String[] sp = rest.split(":", 2);
                    sendServerAction(sp[0], sp[1], elementId, eventName);
                } else {
                    sendServerAction(rest, eventValue != null ? eventValue : "", elementId, eventName);
                }
                return true;
            }

            Runnable handler = exactActionHandlers.get(action);
            if (handler != null) {
                handler.run();
                return true;
            }

            for (Map.Entry<String, Consumer<String>> entry : prefixActionHandlers.entrySet()) {
                if (action.startsWith(entry.getKey())) {
                    entry.getValue().accept(action.substring(entry.getKey().length()));
                    return true;
                }
            }

            return false;
        }
    }

    public static class WebViewport {
        private int virtualWidth = 854;
        private int virtualHeight = 480;
        private float guiScaleFactor = 1.0f;
        private float offsetX = 0.0f;
        private float offsetY = 0.0f;

        public WebViewport() {}

        public WebViewport(int initialVirtualW, int initialVirtualH) {
            this.virtualWidth = initialVirtualW;
            this.virtualHeight = initialVirtualH;
        }

        public void update(int screenW, int screenH, int currentVirtualW, int currentVirtualH,
                           boolean fullscreenResponsive, float marginRatio, String sessionId) {
            int targetW = currentVirtualW;
            int targetH = currentVirtualH;

            double guiScale = guiScale();
            SessionContext session = ClientWebManager.getSession(sessionId);
            if (fullscreenResponsive) {
                // ブラウザと同じく、ビューポート（CSS px）= 実ピクセル ÷ デバイスピクセル比（OS の拡大率 × ズーム）。
                // 以前は 854×480 を下限にした固定の大きさを画面いっぱいに引き伸ばしていた
                var viewport = LayoutMetrics.DeviceViewport.of(
                        (int) Math.round(screenW * marginRatio * guiScale), (int) Math.round(screenH * marginRatio * guiScale),
                        LayoutMetrics.DeviceViewport.devicePixelRatio(osContentScale(), EnderFrameBuiltInConfig.uiZoomPercent));
                targetW = viewport.cssWidth();
                targetH = viewport.cssHeight();
            }

            float scaleX = (screenW * marginRatio) / Math.max(1, targetW);
            float scaleY = (screenH * marginRatio) / Math.max(1, targetH);
            float scale = Math.min(scaleX, scaleY);
            if (session != null && session.view().document() != null) {
                // 1 CSS px が実際に何ピクセルで描かれるか（@media (resolution) の値）
                session.view().setDevicePixelRatio((float) (scale * guiScale));
                if (fullscreenResponsive && (currentVirtualW != targetW || currentVirtualH != targetH)) {
                    // その場で作り直さず予約だけする。ウィンドウをつかんで広げている間は毎フレーム大きさが変わるので、
                    // 描画キューが 1 フレーム 1 回にまとめ、重い文書では間引いて反映する
                    session.requestResize(targetW, targetH);
                }
            }

            this.virtualWidth = targetW;
            this.virtualHeight = targetH;
            this.guiScaleFactor = scale;
            this.offsetX = Math.round((screenW - targetW * this.guiScaleFactor) / 2.0f);
            this.offsetY = Math.round((screenH - targetH * this.guiScaleFactor) / 2.0f);
        }

        /**
         * OS の画面の拡大率（Windows の「拡大/縮小」、macOS の Retina など）。ブラウザの devicePixelRatio の元になる値。
         * GLFW はウィンドウのある画面ごとの値を返す。取れないときは 1。
         */
        private static float osContentScale() {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return 1.0f;
            try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
                java.nio.FloatBuffer x = stack.mallocFloat(1);
                java.nio.FloatBuffer y = stack.mallocFloat(1);
                org.lwjgl.glfw.GLFW.glfwGetWindowContentScale(mc.getWindow().getWindow(), x, y);
                float scale = x.get(0);
                return Float.isFinite(scale) && scale > 0 ? scale : 1.0f;
            } catch (RuntimeException | LinkageError e) {
                return 1.0f;
            }
        }

        private static double guiScale() {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getWindow() != null ? mc.getWindow().getGuiScale() : 1.0;
        }

        public int virtualWidth() { return virtualWidth; }
        public int virtualHeight() { return virtualHeight; }
        public float guiScaleFactor() { return guiScaleFactor; }
        public float offsetX() { return offsetX; }
        public float offsetY() { return offsetY; }

        public double toWebX(double mouseX) { return (mouseX - offsetX) / guiScaleFactor; }
        public double toWebY(double mouseY) { return (mouseY - offsetY) / guiScaleFactor; }

        public Rect2i toScreenRect(int webX, int webY, int webW, int webH) {
            return new Rect2i(
                    Math.round(this.offsetX + webX * this.guiScaleFactor),
                    Math.round(this.offsetY + webY * this.guiScaleFactor),
                    Math.round(webW * this.guiScaleFactor),
                    Math.round(webH * this.guiScaleFactor)
            );
        }

        public Rect2i getViewportBounds() {
            return new Rect2i(
                    Math.round(this.offsetX),
                    Math.round(this.offsetY),
                    Math.round(this.virtualWidth * this.guiScaleFactor),
                    Math.round(this.virtualHeight * this.guiScaleFactor)
            );
        }
    }

    public static class WebDragDropController {
        public interface DropCallback {
            void onDrop(String draggedId, String dropTargetId, String dropAction);
        }

        private String draggingElementId = "";
        private String draggingLabel = "";

        public boolean isDragging() { return !draggingElementId.isEmpty(); }
        public String draggingElementId() { return draggingElementId; }

        public void startDrag(String elementId, String label) {
            this.draggingElementId = elementId != null ? elementId : "";
            this.draggingLabel = label != null ? label : "";
        }

        public void clear() {
            this.draggingElementId = "";
            this.draggingLabel = "";
        }

        public void renderGhost(GuiGraphics guiGraphics, Font font, int webX, int webY) {
            if (!isDragging()) return;
            PoseStack pose = guiGraphics.pose();
            pose.pushPose();
            pose.translate(0, 0, 320f); // 選択欄のポップアップ（300）より手前
            int w = Math.max(60, font.width(draggingLabel) + 12);
            guiGraphics.fill(webX + 6, webY + 6, webX + 6 + w, webY + 24, 0xAA89B4FA);
            guiGraphics.drawString(font, draggingLabel, webX + 12, webY + 11, 0xFF11111B, false);
            pose.popPose();
        }

        public void handleRelease(String sessionId, double webX, double webY, DropCallback onWebDrop) {
            if (!isDragging()) return;
            SessionContext session = ClientWebManager.getSession(sessionId);
            SceneHit hit = session != null ? session.view().hitTest(webX, webY) : null;
            if (hit != null) {
                String targetBaseId = hit.baseId();
                String dropAction = hit.layer().values().attr("ondrop", "");
                if (!targetBaseId.equals(draggingElementId) && onWebDrop != null) {
                    onWebDrop.onDrop(draggingElementId, targetBaseId, dropAction);
                }
            }
            clear();
        }
    }

}
