package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.common.ElementInspector;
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
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.onLogic(() -> session.input().setLocalEventCallback(this.eventCallback)); // 入力の状態は論理のスレッド（M3f-9b）
    }

    String sessionId() { return sessionId; }
    ReactiveStateStore state() { return state; }

    private SessionContext session() {
        return ClientWebManager.getOrCreateSession(sessionId);
    }

    /**
     * 論理の側の仕事を論理のスレッドで動かす（M3f-9b）: 論理のスレッドの上（入力の振り分けの中）からならそのまま、Minecraft のスレッド
     * （画面のコード）からなら入れて順に動かす。
     */
    private void onLogic(Runnable task) {
        session().onLogic(task);
    }

    /** DevTools のインスペクタが最後に論理のスレッドで調べた結果（描画の側はこれを描く。まだ無ければ null）。 */
    private volatile WebDevTools.Inspection inspection;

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
        SessionContext s = session();
        return s.answer(() -> { // 決めるのは論理のスレッド。すぐ答えられなければ確定したフレームのホバー（M3f-9b）
            if (pointerCaptured(webX, webY)) return ""; // 捕捉している間は文書のホバーへ渡さない（P6c の口）
            if (hoverSelectDropdown(webX, webY)) return openSelectId();
            return com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleHover(sessionId, webX, webY);
        }, () -> s.frame() != null ? s.frame().hoveredId() : "");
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
        WebDevTools.renderInspector(guiGraphics, font, webX, webY, virtualWidth, virtualHeight, inspectAt(webX, webY));
    }

    /** 点の下の要素を論理のスレッドで調べる（すぐ答えられなければ前に調べた結果を描く。M3f-9b）。 */
    private WebDevTools.Inspection inspectAt(int webX, int webY) {
        SessionContext s = session();
        return s.answer(() -> inspection = WebDevTools.inspect(s.view(), webX, webY), () -> inspection);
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

    public void focusWebTextarea(SceneHit hit, double localX, double localY) {
        if (hit == null) return;
        String baseId = hit.baseId();
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.input().activateInput(baseId + "_textarea", baseId);
        HtmlNode field = session.view().findNode(baseId);
        if (TextEditController.isTextField(field)) placeCaret(field, hit, localX, localY);
    }

    public void updateViewport(int screenW, int screenH, int currentVirtualW, int currentVirtualH, boolean fullscreenResponsive, float marginRatio) {
        viewport.update(screenW, screenH, currentVirtualW, currentVirtualH, fullscreenResponsive, marginRatio, session());
    }

    public void syncInputValueToDomNodes(String baseId, String safeVal) {
        String cleanVal = safeVal != null ? safeVal : "";
        onLogic(() -> {
            SessionContext session = session();
            HtmlNode vNode = session.view().findNode(baseId);
            if (vNode != null) vNode.setAttribute("value", cleanVal);
            session.input().updateInputLocally(baseId + "_input", cleanVal);
        });
    }

    public void focusWebInput(Screen screen, String inputElementId, String currentText) {
        onLogic(() -> focusInput(inputElementId, currentText));
    }

    private void focusInput(String inputElementId, String currentText) {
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
        onLogic(this::unfocusInput);
    }

    private void unfocusInput() {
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
        if (session != null) onLogic(() -> session.view().edits().focus(safeNext, focusVisible));
    }

    public void renderOverlays(GuiGraphics guiGraphics, Font font,
                               int webX, int webY, int virtualWidth, int virtualHeight, boolean devToolsEnabled) {
        RenderSystem.disableDepthTest();
        try {
            dragDropController.renderGhost(guiGraphics, font, webX, webY);
            if (devToolsEnabled) {
                WebDevTools.renderInspector(guiGraphics, font, webX, webY, virtualWidth, virtualHeight, inspectAt(webX, webY));
            }
        } finally {
            RenderSystem.enableDepthTest();
        }
    }

    // ------------------------------------------------------------------
    // ポインタ（M4-6b で ScreenPointer へ分けた。ここは画面からの口）
    // ------------------------------------------------------------------

    // 入力は論理のスレッドで振り分ける（M3f-9b。決定 CE ②④）: 画面の受け皿は Minecraft のスレッドへ戻して呼び、すぐ答えられなければ
    // 画面が消費するかを確定したフレームから答える

    public boolean handleMouseClicked(Screen screen, Font font, double webX, double webY, int button,
                                      BiConsumer<String, String> onInputChanged, ClientDomEventDispatcher.TriActionCallback onWebAction) {
        SessionContext s = session();
        var changed = ScreenThreads.toGame(onInputChanged);
        var action = ScreenThreads.toGame(onWebAction);
        return s.answer(() -> pointer.handleMouseClicked(screen, font, webX, webY, button, changed, action),
                () -> ScreenThreads.overInteractive(s, webX, webY));
    }

    public boolean handleMouseDragged(double webX, double webY, double dragX, double dragY, float guiScaleFactor, BiConsumer<String, String> onInputChanged) {
        SessionContext s = session();
        var changed = ScreenThreads.toGame(onInputChanged);
        return s.answer(() -> pointer.handleMouseDragged(webX, webY, dragX, dragY, guiScaleFactor, changed), () -> ScreenThreads.over(s, webX, webY));
    }

    /** 次の解放でクリックを合成しない（画面が押下をドラッグとして扱ったとき）。 */
    public void suppressNextClick() {
        onLogic(pointer::suppressNextClick);
    }

    public void handleMouseReleased(double webX, double webY, int button, WebDragDropController.DropCallback onWebDrop) {
        var drop = ScreenThreads.toGame(onWebDrop);
        onLogic(() -> pointer.handleMouseReleased(webX, webY, button, drop));
    }

    public boolean handleMouseScrolled(double webX, double webY, double scrollX, double scrollY) {
        SessionContext s = session();
        int mods = ScreenKeyboard.hostModifiers(0);
        return s.answer(() -> pointer.handleMouseScrolled(webX, webY, scrollX, scrollY, mods), () -> ScreenThreads.over(s, webX, webY));
    }

    /** 要素の書体で測った、{@code localX} に最も近い字の境目（{@link ScreenPointer#estimateCharOffset}）。 */
    public static int estimateCharOffset(SceneHit hit, double localX) {
        return ScreenPointer.estimateCharOffset(hit, localX);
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

    // キーの修飾と「インベントリのキーか」は Minecraft のスレッドで読んで渡す（GLFW のキーの状態と設定は Minecraft のスレッドのもの）

    public boolean handleCharTyped(char codePoint, int modifiers, BiConsumer<String, String> onInputChanged) {
        SessionContext s = session();
        int mods = ScreenKeyboard.hostModifiers(modifiers);
        var changed = ScreenThreads.toGame(onInputChanged);
        return s.answer(() -> keyboard.handleCharTyped(codePoint, mods, changed), () -> ScreenThreads.editing(s));
    }

    public boolean handleKeyReleased(int keyCode, int modifiers) {
        SessionContext s = session();
        int mods = ScreenKeyboard.hostModifiers(modifiers);
        return s.answer(() -> keyboard.handleKeyReleased(keyCode, mods), () -> false);
    }

    public boolean handleKeyPressed(Screen screen, Font font, int keyCode, int scanCode, int modifiers,
                                    boolean blockInventoryKey,
                                    BiConsumer<String, String> onInputChanged,
                                    BiConsumer<String, String> onInputSubmitted,
                                    ClientDomEventDispatcher.TriActionCallback onWebAction) {
        SessionContext s = session();
        int mods = ScreenKeyboard.hostModifiers(modifiers);
        boolean inventoryKey = ScreenKeyboard.isInventoryKey(keyCode, scanCode);
        var changed = ScreenThreads.toGame(onInputChanged);
        var submitted = ScreenThreads.toGame(onInputSubmitted);
        var action = ScreenThreads.toGame(onWebAction);
        return s.answer(() -> keyboard.handleKeyPressed(screen, font, keyCode, inventoryKey, mods, blockInventoryKey, changed, submitted, action),
                () -> ScreenThreads.editing(s));
    }

    public void setElementText(String id, String text) {
        onLogic(() -> {
            SessionContext session = session();
            HtmlNode target = session.view().findNode(id);
            if (target != null) {
                target.setTextContent(text);
                session.view().requestRender();
            }
        });
    }

    public void setInputValue(String id, String value) {
        String baseId = id;
        String safeVal = value != null ? value : "";
        syncInputValueToDomNodes(baseId, safeVal); // 値は DOM だけにある（キャレットは TextEditController が値の長さへ寄せる）
    }

    public void setTextareaValue(String id, String value) {
        String safeVal = value != null ? value.replace("\r\n", "\n") : "";
        onLogic(() -> {
            HtmlNode node = session().view().findNode(id);
            if (node != null) node.setAttribute("value", safeVal);
            ClientScreenInteractionManager.updateInputLocally(sessionId, id + "_textarea", safeVal);
        });
    }

    /** 欄の値（読むのは論理のスレッド。すぐ答えられなければ確定したフレームの値。M3f-9b）。 */
    public String getTextareaValue(String id) {
        SessionContext s = session();
        return s.answer(() -> {
            HtmlNode node = s.view().findNode(id);
            return node == null ? "" : node.getAttributeOr("value", node.getTextContent());
        }, () -> ScreenThreads.valueFromFrame(s, id, ""));
    }

    public String getInputValue(String id) {
        SessionContext s = session();
        return s.answer(() -> {
            HtmlNode node = s.view().findNode(id);
            return node != null ? node.getAttributeOr("value", "") : "";
        }, () -> ScreenThreads.valueFromFrame(s, id, ""));
    }

    public void addClass(String id, String cls) {
        onLogic(() -> {
            HtmlNode target = session().view().findNode(id);
            if (target != null && !target.hasClass(cls)) {
                target.addClass(cls);
                session().view().requestRender();
            }
        });
    }

    public void removeClass(String id, String cls) {
        onLogic(() -> {
            HtmlNode target = session().view().findNode(id);
            if (target != null && target.hasClass(cls)) {
                target.removeClass(cls);
                session().view().requestRender();
            }
        });
    }

    public void toggleClass(String id, String cls, boolean enable) {
        if (enable) addClass(id, cls);
        else removeClass(id, cls);
    }

    /**
     * 読み込み済みの文書があれば、文書を保ったまま大きさだけを {@code w}×{@code h} に変えて true。無ければ false（通常の読み込みに任せる）。
     * 文書の有無は論理のスレッドで見る（すぐ答えられなければ、確定したフレームがあれば読み込み済みとみなす。M3f-9b）。通常画面とコンテナ画面が
     * 同じ判定を使う（M6a-7 C2）。
     */
    public boolean resizeLoadedDocument(int w, int h) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return false;
        return session.answer(() -> {
            if (session.view().document() == null) return false;
            session.requestResize(w, h);
            return true;
        }, () -> session.frame() != null);
    }

    /**
     * 画面を閉じる（ESC など。{@code Screen#onClose}）: 入力の状態を片付け、画面が自分で読み込んだ文書（{@code localHtmlSession}）でサーバーが
     * 持つ文書でなければセッションも消す。通常画面とコンテナ画面が同じ終了条件を使う（M6a-7 C2）。
     */
    public void closeScreen(boolean localHtmlSession) {
        onClose();
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (localHtmlSession && (session == null || !session.sync().isServerManaged())) {
            ClientWebManager.clearSession(sessionId);
        }
    }

    public void onClose() {
        ClientScreenInteractionManager.clearSessionEventCallback(sessionId, this.eventCallback);
        dragDropController.clear();
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        onLogic(() -> { // 入力の状態を片付けるのは論理のスレッド（M3f-9b）
            unfocusInput();
            session.view().edits().focus("", false);
            pointer.reset();
            select().close();
            inputFocus().releasePointer();
            session.view().edits().press("");
        });
    }

    /**
     * 画面が表示から外れたとき（{@code Screen#removed()}）に呼ぶ。
     *
     * <p>ESC による {@code onClose} だけでなく、サーバー側からのコンテナクローズや
     * 別画面への差し替えでも呼ばれるため、Headless State の閲覧者解除はここで行う。</p>
     */
    public void onScreenRemoved() {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        onLogic(() -> { // 状態がヘッドレスかは論理の側が持つ。送るのは Minecraft のスレッド（sendToServer）
            if (!session.sync().isHeadlessState()) return;
            try {
                ClientScreenInteractionManager.sendToServer(UiActionC2SPacket.close(sessionId));
            } catch (Exception ignored) {
                // 切断処理中で接続が無い場合。サーバー側はログアウトで閲覧者を外す
            }
        });
    }
}
