package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.common.ElementInspector;
import com.nishiyu.enderframelib.common.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.core.dom.node.ElementTraits;
import com.nishiyu.enderframelib.core.layout.model.LayoutMetrics;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import com.nishiyu.enderframelib.core.paint.scene.SceneLocation;
import com.nishiyu.enderframelib.core.paint.scene.SceneQuery;
import com.nishiyu.enderframelib.core.text.font.OutlineFontFace;
import com.nishiyu.enderframelib.client.WebFontManager;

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
import com.nishiyu.enderframelib.client.WebSceneContext;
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

public class EnderScreenDelegate {

    private final String sessionId;
    private final ReactiveStateStore state;
    private final WebViewport viewport;
    private final WebActionRouter router;
    private final WebDragDropController dragDropController;
    /** 画面のキーボードの振り分け（M4-6b）。 */
    private final ScreenKeyboard keyboard = new ScreenKeyboard(this);
    /** 画面のポインタ（押下・ドラッグ・解放・ホイール。M4-6b）。 */
    private final ScreenPointer pointer = new ScreenPointer(this);


    private final ClientScreenInteractionManager.IClientEventCallback eventCallback;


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

    String sessionId() { return sessionId; }
    ReactiveStateStore state() { return state; }

    /** キーの既定動作（Enter・Space）でクリックを送るときの受け皿。 */
    ScreenPointer.GuiClickSink clickSink(BiConsumer<String, String> onInputChanged, ClientDomEventDispatcher.TriActionCallback onWebAction) {
        return pointer.new GuiClickSink(onInputChanged, onWebAction);
    }

    WebDragDropController dragDropControllerInternal() { return dragDropController; }

    public WebViewport viewport() { return viewport; }
    public WebActionRouter router() { return router; }
    /** {@code <select>} の一覧（M4-3b。スタンドアロンと同じ部品 {@link SelectController}。一覧は面の重ね描きで描く）。 */
    SelectController select() {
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
    /**
     * 描く前の論理の側で決めるホバー（M4-6b。以前は画面の描画のコールバックの中で決めていた）: ポインタを捕捉している間は無し、開いた一覧の上は
     * 一覧の持ち主、それ以外は文書のホバーを進めてその要素。
     */
    public String hoverAt(String sessionId, double webX, double webY) {
        if (pointerCaptured(webX, webY)) return ""; // 捕捉している間は文書のホバーへ渡さない（P6c の口）
        if (hoverSelectDropdown(webX, webY)) return openSelectId();
        return com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleHover(sessionId, webX, webY);
    }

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
    TextEditController edit() {
        return ClientWebManager.getOrCreateSession(sessionId).input().textEdit();
    }

    /** いま編集している欄（無ければ null）。 */
    HtmlNode activeField() {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null || session.input().activeInputId().isEmpty()) return null;
        HtmlNode node = session.view().findNode(session.input().activeInputBaseId());
        return TextEditController.isTextField(node) ? node : null;
    }

    /** 欄の上の押下の位置（層の中の座標）でキャレットを置く（続けて押すと単語・行を選ぶ）。座標が無ければ末尾。 */
    void placeCaret(HtmlNode field, SceneHit hit, double localX, double localY) {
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
        if (keyboard.keyboardMode() == ScreenKeyboard.KeyboardMode.TEXTAREA_EDITING) {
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

    // ------------------------------------------------------------------
    // ポインタ（M4-6b で ScreenPointer へ分けた。ここは画面からの口）
    // ------------------------------------------------------------------

    public boolean handleMouseClicked(Screen screen, Font font, double webX, double webY, int button,
                                      BiConsumer<String, String> onInputChanged, ClientDomEventDispatcher.TriActionCallback onWebAction) {
        return pointer.handleMouseClicked(screen, font, webX, webY, button, onInputChanged, onWebAction);
    }

    public boolean handleMouseDragged(double webX, double webY, double dragX, double dragY, float guiScaleFactor, BiConsumer<String, String> onInputChanged) {
        return pointer.handleMouseDragged(webX, webY, dragX, dragY, guiScaleFactor, onInputChanged);
    }

    /** 次の解放でクリックを合成しない（画面が押下をドラッグとして扱ったとき）。 */
    public void suppressNextClick() {
        pointer.suppressNextClick();
    }

    public void handleMouseReleased(double webX, double webY, int button, WebDragDropController.DropCallback onWebDrop) {
        pointer.handleMouseReleased(webX, webY, button, onWebDrop);
    }

    public boolean handleMouseScrolled(double webX, double webY, double scrollX, double scrollY) {
        return pointer.handleMouseScrolled(webX, webY, scrollX, scrollY);
    }

    /** 要素の書体で測った、{@code localX} に最も近い字の境目（{@link ScreenPointer#estimateCharOffset}）。 */
    public static int estimateCharOffset(SceneHit hit, Font fallback, double localX) {
        return ScreenPointer.estimateCharOffset(hit, fallback, localX);
    }

    /** 値を送る（{@code input} と {@code change}）。値を変えた後で画面の状態と呼ぶ側へ知らせる。 */
    void commitValue(String baseId, String value, BiConsumer<String, String> onInputChanged) {
        ClientWebManager.getOrCreateSession(sessionId).input().submitInput(baseId, value);
        notifyChosen(baseId, value, onInputChanged);
    }

    /** 選んだ・送った値を画面の状態と呼ぶ側へ知らせる（DOM への反映は済んでいる）。 */
    void notifyChosen(String baseId, String value, BiConsumer<String, String> onInputChanged) {
        if (this.state != null) this.state.notifyElementModelChanged(baseId, value);
        if (onInputChanged != null) onInputChanged.accept(baseId, value);
    }

    /** 欄の値が変わったことを画面の状態と呼ぶ側へ知らせる。 */
    void notifyEdited(HtmlNode field, BiConsumer<String, String> onInputChanged) {
        String baseId = field.key();
        String value = TextEditController.valueOf(field);
        if (this.state != null) this.state.notifyElementModelChanged(baseId, value);
        if (onInputChanged != null) onInputChanged.accept(baseId, value);
    }

    // ------------------------------------------------------------------
    // キーボード（M4-6b で ScreenKeyboard へ分けた。ここは画面からの口）
    // ------------------------------------------------------------------

    public boolean handleCharTyped(char codePoint, int modifiers, BiConsumer<String, String> onInputChanged) {
        return keyboard.handleCharTyped(codePoint, modifiers, onInputChanged);
    }

    public boolean handleKeyReleased(int keyCode, int modifiers) {
        return keyboard.handleKeyReleased(keyCode, modifiers);
    }

    public boolean handleKeyPressed(Screen screen, Font font, int keyCode, int scanCode, int modifiers,
                                    boolean blockInventoryKey,
                                    BiConsumer<String, String> onInputChanged,
                                    BiConsumer<String, String> onInputSubmitted,
                                    ClientDomEventDispatcher.TriActionCallback onWebAction) {
        return keyboard.handleKeyPressed(screen, font, keyCode, scanCode, modifiers, blockInventoryKey, onInputChanged, onInputSubmitted, onWebAction);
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
        pointer.reset();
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
        if (session == null || !session.sync().isHeadlessState()) return;
        try {
            ClientScreenInteractionManager.sendToServer(UiActionC2SPacket.close(sessionId));
        } catch (Exception ignored) {
            // 切断処理中で接続が無い場合。サーバー側はログアウトで閲覧者を外す
        }
    }
}
