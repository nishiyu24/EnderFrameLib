package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.dom.DocumentDragDrop;
import com.nishiyu.enderframelib.dom.DropSink;

import com.nishiyu.enderframelib.api.client.ScreenSupport;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ScreenHold;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionInput;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.SessionUser;
import io.github.bulixengine.web.Element;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Minecraft の画面（{@code AbstractEnderScreen}・{@code AbstractEnderContainerScreen}）とセッションのビューの間の口（エンジンの計画書 §2.5 の
 * M6f-7C）。ポインター・ホイール・キー・文字はビューの入力の口へ渡し（{@link SessionInput}）、当たり・押下とクリックの合成・フォーカスと
 * Tab の移動・文字の欄の編集と選択・{@code <select>} の一覧・range のつまみ・コピーはエンジンが行う（以前の画面のポインタとキーボードの
 * 振り分け〈{@code ScreenPointer}・{@code ScreenKeyboard} の大半〉と内部の部品を消した）。ここに残るのは Minecraft の画面の作法だけ:
 * Esc で編集を抜ける・編集中はインベントリーのキーで画面を閉じない・ゲームの受け皿（動作・値・送信・ドロップ）・DevTools・ドラッグのサンプル。
 *
 * <p>DOM を触る操作は論理の側（{@link SessionContext#onLogic}）で公開の DOM の口を使う。答えを返す口は論理の側がすぐ答えられなければ
 * 確定したフレームの事実で答える（決定 CE）。</p>
 */
public class EnderScreenDelegate {
    private final String sessionId;
    /** 画面の {@code state()}（{@link #bindScreen} が、今のセッションのストアへつなぐ）。 */
    private final ScreenValues state;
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

    /** 落とした結果を受けない画面の受け皿。 */
    public EnderScreenDelegate(String sessionId) {
        this(sessionId, null);
    }

    /**
     * @param onDrop 画面の {@code onWebDrop}（Minecraft のスレッドで呼ぶ。{@link DocumentDragDrop}。エンジンのドラッグ＆ドロップで落とした結果）
     */
    public EnderScreenDelegate(String sessionId, DropSink onDrop) {
        this.sessionId = sessionId;
        this.router = new WebActionRouter(sessionId);
        this.dropped = ScreenThreads.toGame(onDrop);
        this.eventCallback = (sid, elementId, eventName, actionName, value) -> {
            if (!this.sessionId.equals(sid)) return false;
            return router.dispatch(actionName, elementId, eventName, value);
        };
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        this.state = new ScreenValues(session);
        session.input().setLocalEventCallback(this.eventCallback);
    }

    ScreenValues state() { return state; }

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
        session.input().setGui(new SessionInput.Gui(actions, inputChanged, inputSubmitted, dropped));
    }

    /** ポインターの移動（描く前の論理の側のホバー。ホバー中の要素はエンジンが持つ）。 */
    void hoverAt(double webX, double webY) {
        SessionContext s = session();
        if (s != null) s.input().hover(webX, webY);
    }

    /** OS から画面へ落としたファイル（{@code Screen#onFilesDrop}。位置は Web の座標）。 */
    public void dropFiles(double webX, double webY, java.util.List<java.nio.file.Path> paths) {
        SessionContext s = session();
        if (s != null) s.input().dropFiles(webX, webY, paths);
    }

    WebActionRouter router() { return router; }

    public void onAction(String actionName, Runnable handler) { router.onAction(actionName, handler); }

    void onActionPrefix(String prefix, Consumer<String> payloadHandler) { router.onActionPrefix(prefix, payloadHandler); }

    /** 編集中の欄からフォーカスを外す（値は打つたびに入っている。{@code change} はエンジンが送る）。 */
    private void unfocus() {
        onLogic(s -> {
            Element active = s.dom().getActiveElement();
            if (active != null) active.blur();
        });
    }

    /** 欄の今の値（{@code EnderScreen#getInputValue}）。閉じたセッションは作り直さない。 */
    public @Nullable String getInputValue(String id) {
        SessionContext s = ClientWebManager.getSession(sessionId);
        return s != null ? s.fieldValue(id) : null;
    }

    /** 欄の確かな値を読んで渡す（{@code EnderScreen#readInputValue}）。 */
    public void readInputValue(String id, Consumer<@Nullable String> receiver) {
        SessionContext s = ClientWebManager.getSession(sessionId);
        if (s != null) s.readFieldValue(id, receiver);
        else ClientLogicThreads.toGame(() -> receiver.accept(null));
    }

    // ------------------------------------------------------------------
    // ポインター（Minecraft のスレッドから。ビューの入力の口へ）
    // ------------------------------------------------------------------

    /** 押下。画面が押下を使ったか（GUI のコンテナ画面は使わなかった押下をスロットへ渡す）。 */
    public boolean handleMouseClicked(double webX, double webY, int button,
                                      BiConsumer<String, String> onInputChanged, SessionInput.ActionCallback onWebAction) {
        bindGui(onInputChanged, null, onWebAction);
        suppressNextClick = false;
        SessionContext s = session();
        return s != null && s.input().press(webX, webY, button);
    }

    /** ドラッグ（押したままの移動）。押下を捕捉している・要素の上なら使った。 */
    public boolean handleMouseDragged(double webX, double webY, BiConsumer<String, String> onInputChanged) {
        bindGui(onInputChanged, null, null);
        SessionContext s = session();
        if (s == null) return false;
        SessionInput in = s.input();
        in.move(webX, webY);
        return s.inputState().held() != null || in.hitAt(webX, webY).isPresent();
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

    /** ページの文字の欄を編集しているか。 */
    public boolean editing() {
        SessionContext s = session();
        return s != null && s.inputState().editing();
    }

    public boolean handleKeyReleased(int keyCode, int modifiers) {
        SessionContext s = session();
        return s != null && s.input().key(keyCode, 0, ScreenKeyboard.hostModifiers(modifiers), false, false);
    }

    /**
     * キーの押下。Minecraft の作法: 文字の欄の編集中は Esc で編集を抜け（画面は閉じない）、インベントリーのキー（{@code E}）でも画面を
     * 閉じない。ほかはビューへ渡し、ビューが使ったかを返す。{@code unusedEscape} は、Esc の答えが遅れ、ビューが使わなかったときに呼ぶ
     * （{@link SessionInput#escape}）。
     */
    public boolean handleKeyPressed(int keyCode, int scanCode, int modifiers,
                                    BiConsumer<String, String> onInputChanged,
                                    BiConsumer<String, String> onInputSubmitted,
                                    SessionInput.ActionCallback onWebAction, Runnable unusedEscape) {
        bindGui(onInputChanged, onInputSubmitted, onWebAction);
        SessionContext s = session();
        if (s == null) return false;
        boolean editing = editing();
        if (editing && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            unfocus();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) return s.input().escape(scanCode, ScreenKeyboard.hostModifiers(modifiers), unusedEscape);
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
     * 画面をセッションに結ぶ（ページを読む・読み直すたび）。同じセッションを使う前の画面があれば、この画面が引き継ぐ。片付けた後に同じ画面を
     * 出し直したときも、作り直したセッションへここで結び直す。前に登録した動作と値の結びは外す（画面が {@code registerWebActions} で登録し直す）。
     */
    public void bindScreen() {
        SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
        session.input().setLocalEventCallback(eventCallback);
        session.screenHold(hold);
        session.use().take(SessionUser.SCREEN);
        router.clear();
        state.follow(session);
        state.clearBindings();
    }

    /** プレイヤーがページを拡大・縮小した（1 なら大きく、-1 なら小さく、0 なら元へ。EF14-4）。 */
    void onZoom(IntConsumer zoom) { hold.onZoom(zoom); }

    /** 画面の一部に置いたページとして、{@code screen} の開閉に従う（{@link ScreenHold#follow}）。引数は {@link #screenRemoved} と同じ。 */
    void followScreen(Screen screen, Supplier<ScreenSupport.Comeback> comeback, Runnable close) {
        bindScreen();
        hold.follow(screen, comeback, close);
    }

    /** サーバーのページを映す画面なら、まだ届いていないページを頼む（描く前に毎フレーム呼ぶ）。 */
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
    public void screenRemoved(Screen screen, Supplier<ScreenSupport.Comeback> comeback, Runnable close) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null && session.screenHold() == hold) hold.hide(screen, comeback, close);
    }

    /**
     * 画面を閉じる（Esc・コンテナのメニューが閉じた・隠れたまま戻らない）: 入力の状態と値の結びを片付け、セッションを返す。HUD かワールドの面にも映して
     * いれば、セッションも閲覧もそのまま残す（サーバーの閲覧者は面と画面で 1 つ）。誰も使っていなければ閉じる
     * （{@link ClientWebManager#closeIfUnused}）。別の画面が同じセッションを使っていれば触らない。
     */
    public void closeScreen() {
        hold.release();
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null && session.screenHold() != null && session.screenHold() != hold) return;
        state.clearBindings(); // ストアはセッションのもので、画面より長く残ることがある
        onClose();
        if (session == null) return;
        session.screenHold(null);
        session.use().giveBack(SessionUser.SCREEN);
        ClientWebManager.closeIfUnused(session);
    }

    /** 画面の受け皿とフォーカスをセッションから外す。 */
    public void onClose() {
        ClientScreenInteractionManager.clearSessionEventCallback(sessionId, this.eventCallback);
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        session.input().leave();
        session.input().setGui(null);
        unfocus();
    }
}
