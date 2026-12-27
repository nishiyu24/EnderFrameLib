package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.dom.DocumentDragDrop;
import com.nishiyu.enderframelib.dom.DropSink;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import com.nishiyu.enderframelib.client.ScreenHold;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionInput;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.SessionUser;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLSelectElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Minecraft の画面（{@code AbstractEnderScreen}・{@code AbstractEnderContainerScreen}）とセッションのビューの間の口（エンジンの計画書 §2.5 の
 * M6f-7C）。ポインター・ホイール・キー・文字はビューの入力の口へ渡し（{@link SessionInput}）、当たり・押下とクリックの合成・フォーカスと
 * Tab の移動・文字の欄の編集と選択・{@code <select>} の一覧・range のつまみ・コピーはエンジンが行う（以前の画面のポインタとキーボードの
 * 振り分け〈{@code ScreenPointer}・{@code ScreenKeyboard} の大半〉と内部の部品を消した）。ここに残るのは Minecraft の画面の作法だけ:
 * Esc で編集を抜ける・編集中はインベントリーのキーで画面を閉じない・ゲームの受け皿（動作・値・送信・ドロップ）・DevTools・ドラッグの見本。
 *
 * <p>DOM を触る操作は論理の側（{@link SessionContext#onLogic}）で公開の DOM の口を使う。答えを返す口は論理の側がすぐ答えられなければ
 * 確定したフレームの事実で答える（決定 CE）。</p>
 */
public class EnderScreenDelegate {
    private final String sessionId;
    private final ReactiveStateStore state;
    private final WebViewport viewport;
    private final WebActionRouter router;
    private final DropSink dropped;
    private final ClientScreenInteractionManager.IClientEventCallback eventCallback;
    /** この画面がセッションを使っている間の記録（{@link #bindScreen}）。 */
    private final ScreenHold hold = new ScreenHold();
    /** 画面が最後に渡した受け皿（Minecraft のスレッドで呼ぶ形に包んだもの）。 */
    private SessionInput.ActionCallback actions;
    private BiConsumer<String, String> inputChanged, inputSubmitted;
    /** 次の解放でクリックを合成しない（画面が押下をドラッグとして扱った）。 */
    private boolean suppressNextClick;
    /** DevTools のインスペクタが最後に調べた結果（まだ無ければ null）。 */
    private volatile WebDevTools.Inspection inspection;

    /** 落とした結果を受けない画面の受け皿。 */
    public EnderScreenDelegate(String sessionId, ReactiveStateStore state) {
        this(sessionId, state, null);
    }

    /**
     * @param onDrop 画面の {@code onWebDrop}（Minecraft のスレッドで呼ぶ。{@link DocumentDragDrop}。エンジンのドラッグ＆ドロップで落とした結果）
     */
    public EnderScreenDelegate(String sessionId, ReactiveStateStore state, DropSink onDrop) {
        this.sessionId = sessionId;
        this.state = state;
        this.viewport = new WebViewport();
        this.router = new WebActionRouter(sessionId);
        this.dropped = ScreenThreads.toGame(onDrop);
        this.eventCallback = (sid, elementId, eventName, actionName, value) -> {
            if (!this.sessionId.equals(sid)) return false;
            return router.dispatch(actionName, elementId, eventName, value);
        };
        ClientWebManager.getOrCreateSession(sessionId).input().setLocalEventCallback(this.eventCallback);
    }

    String sessionId() { return sessionId; }

    ReactiveStateStore state() { return state; }

    /** 画面のセッション。閉じていれば null（開くのは {@link #bindScreen} だけ。触っただけで空のセッションを作らない。EF8-1）。 */
    private @Nullable SessionContext session() {
        return ClientWebManager.getSession(sessionId);
    }

    /**
     * 論理の側で {@code task} を動かす。仕事には積んだときのセッションを渡し、仕事の中で ID から引き直さない（閉じた画面の仕事が後で回ると、
     * 登録簿から外れたセッションを作り直していた。7H-7D）。
     */
    private void onLogic(java.util.function.Consumer<SessionContext> task) {
        SessionContext s = session();
        if (s != null) s.onLogic(() -> task.accept(s));
    }

    /** 画面の受け皿を覚え、セッションの入力へ渡す（null の受け皿は前のものを保つ）。 */
    private void bindGui(BiConsumer<String, String> changed, BiConsumer<String, String> submitted, SessionInput.ActionCallback action) {
        if (changed != null) inputChanged = ScreenThreads.toGame(changed);
        if (submitted != null) inputSubmitted = ScreenThreads.toGame(submitted);
        if (action != null) actions = ScreenThreads.toGame(action);
        SessionContext session = session();
        if (session == null) return;
        BiConsumer<String, String> notify = inputChanged;
        BiConsumer<String, String> withState = (id, value) -> {
            if (state != null) state.notifyElementModelChanged(id, value);
            if (notify != null) notify.accept(id, value);
        };
        session.input().setGui(new SessionInput.Gui(actions, withState, inputSubmitted, dropped));
    }

    public WebViewport viewport() { return viewport; }
    public WebActionRouter router() { return router; }

    /** ポインターの移動（描く前の論理の側のホバー）。ホバーはエンジンが持ち、ここは何も返さない（互換のため空）。 */
    public String hoverAt(String sessionId, double webX, double webY) {
        SessionContext s = session();
        if (s != null) s.input().move(webX, webY);
        return "";
    }

    /** OS から画面へ落としたファイル（{@code Screen#onFilesDrop}。位置は Web の座標）。 */
    public void dropFiles(double webX, double webY, java.util.List<java.nio.file.Path> paths) {
        SessionContext s = session();
        if (s != null) s.input().dropFiles(webX, webY, paths);
    }

    /** 今のマウスの位置（GUI の座標）を Web の座標にする（{@code onFilesDrop} は位置を持たない）。 */
    public double[] mouseInWeb() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        var w = mc.getWindow();
        double gx = mc.mouseHandler.xpos() * w.getGuiScaledWidth() / Math.max(1, w.getScreenWidth());
        double gy = mc.mouseHandler.ypos() * w.getGuiScaledHeight() / Math.max(1, w.getScreenHeight());
        return new double[] {toWebX(gx), toWebY(gy)};
    }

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

    /** 点の下の要素を調べる（すぐ答えられなければ前に調べた結果を描く）。 */
    private WebDevTools.Inspection inspectAt(int webX, int webY) {
        SessionContext s = session();
        if (s == null) return null;
        return s.answer(() -> inspection = WebDevTools.inspect(s, webX, webY), () -> inspection);
    }

    public void updateViewport(int screenW, int screenH, int currentVirtualW, int currentVirtualH, boolean fullscreenResponsive, float marginRatio) {
        viewport.update(screenW, screenH, currentVirtualW, currentVirtualH, fullscreenResponsive, marginRatio, session());
    }

    // ------------------------------------------------------------------
    // DOM の操作（論理の側。公開の DOM）
    // ------------------------------------------------------------------

    /** 欄 {@code id} の値を {@code value} にする（input・textarea・select。ほかは {@code value} 属性）。 */
    public void syncInputValueToDomNodes(String id, String value) {
        String clean = value != null ? value : "";
        onLogic(s -> setValue(s.element(id), clean));
    }

    private static void setValue(Element el, String value) {
        if (el instanceof HTMLInputElement in) in.setValue(value);
        else if (el instanceof HTMLTextAreaElement ta) ta.setValue(value);
        else if (el instanceof HTMLSelectElement sel) sel.setValue(value);
        else if (el != null) el.setAttribute("value", value);
    }

    /** 欄 {@code id} に値 {@code currentText} を入れてフォーカスする（キャレットは末尾。エンジンが編集する）。 */
    public void focusWebInput(Screen screen, String id, String currentText) {
        String clean = currentText != null ? currentText : "";
        onLogic(s -> {
            Element el = s.element(id);
            if (el == null) return;
            setValue(el, clean);
            el.focus();
        });
    }

    /** 編集中の欄からフォーカスを外す（値は打つたびに入っている。{@code change} はエンジンが送る）。 */
    public void unfocusWebInput() {
        onLogic(s -> {
            Element active = s.dom().getActiveElement();
            if (active != null) active.blur();
        });
    }

    public void setFocusedDomElement(String id) {
        setFocusedDomElement(id, false);
    }

    /** 要素 {@code id} へフォーカスする（空なら外す）。 */
    public void setFocusedDomElement(String id, boolean focusVisible) {
        if (id == null || id.isEmpty()) {
            unfocusWebInput();
            return;
        }
        onLogic(s -> {
            Element el = s.element(id);
            if (el != null) el.focus();
        });
    }

    public void setElementText(String id, String text) {
        onLogic(s -> {
            Element el = s.element(id);
            if (el != null) el.setTextContent(text);
        });
    }

    public void setInputValue(String id, String value) {
        syncInputValueToDomNodes(id, value);
    }

    public void setTextareaValue(String id, String value) {
        syncInputValueToDomNodes(id, value != null ? value.replace("\r\n", "\n") : "");
    }

    /** {@link #getInputValue} と同じ。 */
    public @Nullable String getTextareaValue(String id) {
        return getInputValue(id);
    }

    /** 欄の今の値（{@link EnderScreenHost#getInputValue}）。閉じたセッションは作り直さない。 */
    public @Nullable String getInputValue(String id) {
        SessionContext s = ClientWebManager.getSession(sessionId);
        return s != null ? s.fieldValue(id) : null;
    }

    /** 欄の確かな値を読んで渡す（{@link EnderScreenHost#readInputValue}）。 */
    public void readInputValue(String id, Consumer<@Nullable String> receiver) {
        SessionContext s = ClientWebManager.getSession(sessionId);
        if (s != null) s.readFieldValue(id, receiver);
        else ClientLogicThreads.toGame(() -> receiver.accept(null));
    }

    public void addClass(String id, String cls) {
        onLogic(s -> {
            Element el = s.element(id);
            if (el != null) el.getClassList().add(cls);
        });
    }

    public void removeClass(String id, String cls) {
        onLogic(s -> {
            Element el = s.element(id);
            if (el != null) el.getClassList().remove(cls);
        });
    }

    public void toggleClass(String id, String cls, boolean enable) {
        if (enable) addClass(id, cls);
        else removeClass(id, cls);
    }

    public void renderOverlays(GuiGraphics guiGraphics, Font font,
                               int webX, int webY, int virtualWidth, int virtualHeight, boolean devToolsEnabled) {
        RenderSystem.disableDepthTest();
        try {
            if (devToolsEnabled) {
                WebDevTools.renderInspector(guiGraphics, font, webX, webY, virtualWidth, virtualHeight, inspectAt(webX, webY));
            }
        } finally {
            RenderSystem.enableDepthTest();
        }
    }

    // ------------------------------------------------------------------
    // ポインター（Minecraft のスレッドから。ビューの入力の口へ）
    // ------------------------------------------------------------------

    /** 押下。画面が押下を使ったか（GUI のコンテナ画面は使わなかった押下をスロットへ渡す）。 */
    public boolean handleMouseClicked(Screen screen, Font font, double webX, double webY, int button,
                                      BiConsumer<String, String> onInputChanged, SessionInput.ActionCallback onWebAction) {
        bindGui(onInputChanged, null, onWebAction);
        suppressNextClick = false;
        SessionContext s = session();
        return s != null && s.input().press(webX, webY, button);
    }

    /** ドラッグ（押したままの移動）。押下を捕捉している・要素の上なら使った。 */
    public boolean handleMouseDragged(double webX, double webY, double dragX, double dragY, float guiScaleFactor, BiConsumer<String, String> onInputChanged) {
        bindGui(onInputChanged, null, null);
        SessionContext s = session();
        if (s == null) return false;
        SessionInput in = s.input();
        in.move(webX, webY);
        return s.view().input().pointerCapture().isPresent() || in.hitAt(webX, webY).isPresent();
    }

    /** 次の解放でクリックを合成しない（画面が押下をドラッグとして扱ったとき）。 */
    public void suppressNextClick() {
        suppressNextClick = true;
    }

    public void handleMouseReleased(double webX, double webY, int button) {
        SessionContext s = session();
        if (s == null) return;
        SessionInput in = s.input();
        if (suppressNextClick) { // 押した要素の外で離したことにする（DOM の作法でクリックは出ない）
            suppressNextClick = false;
            in.release(-1e6, -1e6, button);
            in.move(webX, webY);
        } else {
            in.release(webX, webY, button);
        }
    }

    public boolean handleMouseScrolled(double webX, double webY, double scrollX, double scrollY) {
        SessionContext s = session();
        return s != null && s.input().wheel(webX, webY, scrollX, scrollY);
    }

    // ------------------------------------------------------------------
    // キーボード（Minecraft のスレッドから）
    // ------------------------------------------------------------------

    public boolean handleCharTyped(char codePoint, int modifiers, BiConsumer<String, String> onInputChanged) {
        bindGui(onInputChanged, null, null);
        if (codePoint < 0x20 || codePoint == 0x7F) return false;
        SessionContext s = session();
        return s != null && s.input().text(String.valueOf(codePoint));
    }

    public boolean handleKeyReleased(int keyCode, int modifiers) {
        SessionContext s = session();
        return s != null && s.input().key(keyCode, 0, ScreenKeyboard.hostModifiers(modifiers), false, false);
    }

    /**
     * キーの押下。Minecraft の作法: 文字の欄の編集中は Esc で編集を抜け（画面は閉じない）、インベントリーのキー（{@code E}）でも画面を
     * 閉じない。ほかはビューへ渡し、ビューが使ったかを返す。
     */
    public boolean handleKeyPressed(Screen screen, Font font, int keyCode, int scanCode, int modifiers,
                                    boolean blockInventoryKey,
                                    BiConsumer<String, String> onInputChanged,
                                    BiConsumer<String, String> onInputSubmitted,
                                    SessionInput.ActionCallback onWebAction) {
        bindGui(onInputChanged, onInputSubmitted, onWebAction);
        SessionContext s = session();
        if (s == null) return false;
        boolean editing = s.view().input().focus().map(io.github.bulixengine.host.FocusInfo::textEntry).orElse(false);
        if (editing && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            unfocusWebInput();
            return true;
        }
        boolean used = s.input().key(keyCode, scanCode, ScreenKeyboard.hostModifiers(modifiers), true, false);
        if (editing && ScreenKeyboard.isInventoryKey(keyCode, scanCode)) return true;
        return used;
    }

    /**
     * 読み込み済みの文書があれば、文書を保ったまま大きさだけを {@code w}×{@code h} に変えて true。無ければ false（通常の読み込みに任せる）。
     * 文書の有無は論理の側で見る（すぐ答えられなければ、確定したフレームがあれば読み込み済みとみなす）。
     */
    public boolean resizeLoadedDocument(int w, int h) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return false;
        return session.answer(() -> resizeIfLoaded(session, w, h), () -> {
            boolean loaded = session.frame().hasScene(); // 塞がっていれば確定したフレームで答え、大きさは列に入れて変える
            if (loaded) session.post(() -> resizeIfLoaded(session, w, h));
            return loaded;
        });
    }

    private static boolean resizeIfLoaded(SessionContext session, int w, int h) {
        if (!session.hasDocument()) return false;
        session.requestResize(w, h);
        return true;
    }

    /**
     * 画面をセッションに結ぶ（頁を読む・読み直すたび）。同じセッションを使う前の画面があれば、この画面が引き継ぐ。片付けた後に同じ画面を
     * 出し直したときも、作り直したセッションへここで結び直す。
     */
    public void bindScreen() {
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.input().setLocalEventCallback(eventCallback);
        session.screenHold(hold);
        session.use().take(SessionUser.SCREEN);
    }

    /** サーバーの文書を映す画面なら、まだ届いていない文書を頼む（描く前に毎フレーム呼ぶ）。 */
    void ensureSynced() {
        SessionContext s = session();
        if (s != null && s.kind() == SessionKind.SERVER) ClientScreenInteractionManager.ensureSynced(sessionId);
    }

    /**
     * 画面が表示から外れた（{@code Screen#removed()}）。別の画面へ差し替えて後で戻すものがあるので、ここでは閉じない（EF2-1）。閉じた後・
     * 別の画面がセッションを引き継いだ後なら何もしない。
     *
     * @param comeback この画面がまた表示されるか（隠れている間、tick ごとに聞く）
     * @param close    戻らないと分かったときの仕事（{@link #closeScreen} を呼ぶ）
     */
    public void screenRemoved(Screen screen, Supplier<ScreenHold.Comeback> comeback, Runnable close) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null && session.screenHold() == hold) hold.hide(screen, comeback, close);
    }

    /**
     * 画面を閉じる（Esc・コンテナのメニューが閉じた・隠れたまま戻らない）: 入力の状態を片付け、セッションを返す。HUD か世界の面にも映して
     * いれば、セッションも閲覧もそのまま残す（サーバーの閲覧者は面と画面で 1 つ）。誰も使っていなければ閉じる: 手元の文書はすぐ、テンプレートは
     * 閉じたとサーバーへ送ってすぐ、サーバーの文書は少し待ってから（{@link ClientWebManager#closeUnused}）。別の画面が同じセッションを使って
     * いれば触らない。
     */
    public void closeScreen() {
        hold.release();
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null && session.screenHold() != null && session.screenHold() != hold) return;
        onClose();
        if (session == null) return;
        session.screenHold(null);
        session.use().giveBack(SessionUser.SCREEN);
        if (!session.use().unused() || session.kind() == SessionKind.SERVER) return;
        if (session.kind() == SessionKind.TEMPLATE) {
            try {
                ClientScreenInteractionManager.sendToServer(UiActionC2SPacket.close(sessionId));
            } catch (RuntimeException ignored) {
                // 切断の途中で接続が無い。サーバーはログアウトで閲覧者を外すので、こちらの片付けだけを続ける
            }
        }
        ClientWebManager.clearSession(sessionId);
    }

    /** 画面の受け皿とフォーカスをセッションから外す。 */
    public void onClose() {
        ClientScreenInteractionManager.clearSessionEventCallback(sessionId, this.eventCallback);
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        session.input().leave();
        session.input().setGui(null);
        unfocusWebInput();
    }
}
