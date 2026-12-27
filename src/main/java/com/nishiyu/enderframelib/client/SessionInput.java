package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.DocumentActions;
import com.nishiyu.enderframelib.dom.DocumentDragDrop;
import com.nishiyu.enderframelib.dom.DropSink;
import com.nishiyu.enderframelib.dom.ImageTitles;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.HitResult;
import io.github.bulixengine.host.HostInput;
import io.github.bulixengine.host.InputResult;
import io.github.bulixengine.host.MouseButton;
import io.github.bulixengine.host.PointerState;
import io.github.bulixengine.platform.window.Clipboard;
import io.github.bulixengine.platform.window.DragData;
import io.github.bulixengine.platform.window.DragFile;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.KeyboardEvent;
import net.minecraft.nbt.CompoundTag;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * 1 セッション分の入力の Minecraft 側（エンジンの計画書 §2.5 の M6f-7C）。ポインター・ホイール・キー・文字はビューの入力の口
 * {@code view.input().dispatch(HostInput)} へ渡し、当たり・押下・フォーカス・編集・一覧・既定動作はエンジンが行う（以前の {@code UiInput} の
 * 下位クラスと、画面ごとの編集・一覧・フォーカスの部品を消した）。ここには Minecraft にしかないもの（クリップボード・GUI の受け皿・グローバル
 * ハンドラ・パケットの送信）だけを足す。
 *
 * <p>入力はセッションの論理の側の列で処理する。答え（画面が入力を使ったか）は論理の側が空いていればその場で、塞がっていれば確定したフレームの
 * 事実（描いたフレームの当たり・編集中か）で答え、入力は列に入れて後で処理する（決定 CE。描画のスレッドは論理の側を待たない）。</p>
 */
public final class SessionInput {

    /** GUI の {@code onWebAction} の受け皿（動作名・押した要素〈無ければ null〉・DOM のボタンの番号）。 */
    @FunctionalInterface
    public interface ActionCallback {
        void onAction(String action, ElementHandle clicked, int mouseButton);
    }

    /**
     * 画面が渡す受け皿（動作・値の変化・送信・落とした結果〈{@link DocumentDragDrop}〉）。論理の側から呼ぶので、Minecraft のスレッドで
     * 動かすものは呼ぶ側が包んで渡す。null の欄は使わない。
     */
    public record Gui(ActionCallback actions, BiConsumer<String, String> inputChanged, BiConsumer<String, String> inputSubmitted,
                      DropSink dropped) {
        static final Gui NONE = new Gui(null, null, null, null);
    }

    private final SessionContext session;
    private final SceneGestures scenes;
    private volatile Gui gui = Gui.NONE;
    /** 今押している修飾キーの読み口（Minecraft のマウスの知らせは修飾キーを運ばない。試験は替える）。 */
    IntSupplier modifiers = GlfwKeys::heldModifiers;

    SessionInput(SessionContext session) {
        this.session = session;
        this.scenes = new SceneGestures(session.sessionId());
    }

    /** ビューを作った後: テキスト欄の編集はエンジン。クリップボードだけ Minecraft のもの。 */
    void viewCreated() {
        session.view().input().setClipboard(MINECRAFT_CLIPBOARD);
    }

    /** 画面の受け皿を替える（{@code null} で外す）。 */
    public void setGui(Gui callbacks) {
        gui = callbacks != null ? callbacks : Gui.NONE;
    }

    /** 画面の受け皿を {@code callbacks} のときだけ外す（後から開いた画面の受け皿を消さない）。 */
    public void clearGui(Gui callbacks) {
        if (gui == callbacks) gui = Gui.NONE;
    }

    // ------------------------------------------------------------------
    // ホストの入力（Minecraft のスレッド）
    // ------------------------------------------------------------------

    /** 今の修飾キーを添えたポインターの状態（Ctrl＋クリック・Shift＋クリック・Ctrl＋ホイールを文書へ届ける。M6f-9）。 */
    private PointerState held() {
        return PointerState.builder().modifiers(modifiers.getAsInt()).build();
    }

    /** ポインターの移動（ビューの CSS px）。 */
    public void move(double x, double y) {
        session.dispatch(HostInput.pointerMove(x, y, held()), () -> InputResult.IGNORED);
    }

    /** ポインターが面を離れた。 */
    public void leave() {
        session.dispatch(HostInput.pointerLeave(held()), () -> InputResult.IGNORED);
    }

    /**
     * {@code (x, y)} で GLFW のボタン {@code button} を押す。画面が押下を使ったか（論理の側が塞がっていれば、描いたフレームでその点に
     * 押せる要素・欄・スクロールバーがあるか）を返す。
     */
    public boolean press(double x, double y, int button) {
        MouseButton b = GlfwKeys.button(button);
        if (b == null) return false;
        session.dispatch(HostInput.pointerMove(x, y, held()), () -> InputResult.IGNORED);
        return session.dispatch(HostInput.pointerButton(b, true, held()), () -> fromFrame(x, y)).consumed();
    }

    /** {@code (x, y)} で GLFW のボタン {@code button} を離す。 */
    public void release(double x, double y, int button) {
        MouseButton b = GlfwKeys.button(button);
        if (b == null) return;
        session.dispatch(HostInput.pointerMove(x, y, held()), () -> InputResult.IGNORED);
        session.dispatch(HostInput.pointerButton(b, false, held()), () -> InputResult.IGNORED);
    }

    /** ホイール（Minecraft の目盛り。上・左が正。ビューの口と同じ向き）。画面が使ったかを返す。 */
    public boolean wheel(double x, double y, double dx, double dy) {
        float step = com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig.scrollSensitivity / 30f; // 1 目盛りの量は利用者の設定
        session.dispatch(HostInput.pointerMove(x, y, held()), () -> InputResult.IGNORED);
        return session.dispatch(HostInput.wheel(dx * step, dy * step, held()), () -> fromFrame(x, y)).consumed();
    }

    /** GLFW のキーの押下・解放。ビューが使ったか（論理の側が塞がっていれば、欄を編集中か）を返す。 */
    public boolean key(int key, int scancode, int mods, boolean down, boolean repeat) {
        return session.dispatch(GlfwKeys.key(key, scancode, mods, down, repeat), this::editingFromFrame).consumed();
    }

    /** 文字の入力。ビューが使ったか（欄を編集中か）を返す。 */
    public boolean text(String text) {
        if (text == null || text.isEmpty()) return false;
        return session.dispatch(HostInput.text(text), this::editingFromFrame).consumed();
    }

    /** IME の変換の始まり・途中・確定。 */
    /**
     * OS から窓へ落としたファイル（Minecraft の窓は GLFW なので、落とした時の知らせ {@code Screen#onFilesDrop} だけが来る）。
     * 落とした点で {@code dragenter} → {@code dragover} → {@code drop} を続けて渡す（受け手が受けなければエンジンが {@code dragleave} にする。
     * 中身は {@code drop} で初めて読む。M6f-3G の GLFW と同じ形）。
     */
    public void dropFiles(double x, double y, List<Path> paths) {
        if (paths.isEmpty()) return;
        List<DragFile> files = new ArrayList<>();
        for (Path p : paths) files.add(DragFile.ofPath(p));
        DragData data = DragData.ofFiles(files);
        session.dispatch(HostInput.pointerMove(x, y, held()), () -> InputResult.IGNORED);
        session.dispatch(HostInput.dragEnter(x, y, 0, data), () -> InputResult.IGNORED);
        session.dispatch(HostInput.dragOver(x, y, 0, data), () -> InputResult.IGNORED);
        session.dispatch(HostInput.dragDrop(x, y, 0, data), () -> InputResult.IGNORED);
    }

    public void compositionStart() {
        session.dispatch(HostInput.compositionStart(), () -> InputResult.IGNORED);
    }

    public void compositionUpdate(String data, int cursor) {
        session.dispatch(HostInput.compositionUpdate(data, cursor), () -> InputResult.IGNORED);
    }

    public void compositionEnd(String data) {
        session.dispatch(HostInput.compositionEnd(data), () -> InputResult.IGNORED);
    }

    /** 描いたフレームで点 {@code (x, y)} の下の要素（無ければ空。論理の側を待たない）。 */
    public Optional<HitResult> hitAt(double x, double y) {
        return session.view().frames().drawn().flatMap(f -> f.hitTest(x, y))
                .or(() -> session.view().frames().committed().flatMap(f -> f.hitTest(x, y)));
    }

    /** 論理の側を待たない答え: 点の下に押せる要素・欄・スクロールバーがあれば使った。 */
    private InputResult fromFrame(double x, double y) {
        boolean over = hitAt(x, y).map(h -> h.interaction() != HitResult.Interaction.NONE).orElse(false);
        return new InputResult(false, over || session.view().input().pointerCapture().isPresent());
    }

    /** 論理の側を待たない答え: 欄を編集中（文字の入るフォーカス）なら使った。 */
    private InputResult editingFromFrame() {
        return new InputResult(false, session.frame().editing());
    }

    // ------------------------------------------------------------------
    // 文書から外へ出る動作（論理の側。ビューのフック）
    // ------------------------------------------------------------------

    /**
     * 文書を結んだ: 値の変化・送信・落とした結果を画面の受け皿へ渡し、動作名・転送・押した音（{@link DocumentActions}）とドラッグ＆ドロップ
     * （{@link DocumentDragDrop}）と品物の画像の名前（{@link ImageTitles}）と場面のカメラの操作を付ける（論理の側）。
     */
    void attach(io.github.bulixengine.web.Document doc) {
        if (doc == null) return;
        doc.addEventListener("input", this::valueChanged, true);
        doc.addEventListener("change", this::valueChanged, true);
        doc.addEventListener("keydown", this::submitted, true);
        DocumentActions.attach(doc, new DocumentActions.Sink() {
            @Override
            public void inlineAction(Element holder, String eventName, String action, String payload, int button) {
                SessionInput.this.inlineAction(holder, eventName, action, payload, button);
            }

            @Override
            public void forward(Element holder, String eventName, String action, String payload) {
                sendUiEvent(holder.getId(), eventName, action, payload);
            }

            @Override
            public void pressed(Element element) {
                ClientScreenInteractionManager.playElementSound(element);
            }
        }, () -> session.sync().defaultOwnership());
        DocumentDragDrop.attach(doc, (dragged, target, action) -> {
            DropSink sink = gui.dropped();
            if (sink != null) sink.dropped(dragged, target, action);
        });
        ImageTitles.attach(doc, ItemNames::of);
        scenes.attach(doc);
    }

    private void valueChanged(Event e) {
        Gui g = gui;
        if (g.inputChanged() == null || !(e.getTarget() instanceof Element el) || el.getId().isEmpty()) return;
        String value = valueOf(el);
        g.inputChanged().accept(el.getId(), value);
        session.stateStore().notifyElementModelChanged(el.getId(), value);
    }

    private void submitted(Event e) {
        Gui g = gui;
        if (g.inputSubmitted() == null || !(e instanceof KeyboardEvent k) || !"Enter".equals(k.getKey())) return;
        if (e.getTarget() instanceof io.github.bulixengine.web.HTMLInputElement in && !in.getId().isEmpty()) {
            g.inputSubmitted().accept(in.getId(), in.getValue());
        }
    }

    private static String valueOf(Element el) {
        if (el instanceof io.github.bulixengine.web.HTMLInputElement in) {
            String type = in.getType();
            if ("checkbox".equals(type) || "radio".equals(type)) return String.valueOf(in.isChecked());
            return in.getValue();
        }
        if (el instanceof io.github.bulixengine.web.HTMLTextAreaElement ta) return ta.getValue();
        if (el instanceof io.github.bulixengine.web.HTMLSelectElement sel) return sel.getValue();
        return el.getAttribute("value") != null ? el.getAttribute("value") : "";
    }

    /** インラインの動作名を持つ要素がイベントを受けた（論理の側。{@link DocumentActions}）。 */
    void inlineAction(Element target, String eventName, String action, String payload, int button) {
        Gui g = gui;
        if (g.actions() != null && isClick(eventName)) {
            ElementHandle clicked = target != null && target.isConnected() ? session.view().elements().handle(target) : null;
            g.actions().onAction(action, clicked, button);
        }
        triggerLocalEvent(target != null ? target.getId() : "", eventName, action, payload);
    }

    private static boolean isClick(String eventName) {
        return switch (eventName) {
            case "onclick", "ondblclick", "onauxclick", "oncontextmenu" -> true;
            default -> false;
        };
    }

    /**
     * GUI 画面のルータなど、このセッション専用のアクション受け皿を登録する。
     * 画面を閉じるときは {@link #clearLocalEventCallback} で自分のものだけを外す。
     */
    public void setLocalEventCallback(ClientScreenInteractionManager.IClientEventCallback callback) {
        ClientScreenInteractionManager.setSessionEventCallback(session.sessionId(), callback);
    }

    public void clearLocalEventCallback(ClientScreenInteractionManager.IClientEventCallback callback) {
        ClientScreenInteractionManager.clearSessionEventCallback(session.sessionId(), callback);
    }

    void triggerLocalEvent(String elementId, String eventName, String actionName, String value) {
        if (actionName == null || actionName.isEmpty()) return;
        boolean handledLocally = false;
        ClientScreenInteractionManager.IClientEventCallback local = ClientScreenInteractionManager.sessionEventCallback(session.sessionId());
        if (local != null) {
            handledLocally = local.onEvent(session.sessionId(), elementId, eventName, actionName, value);
        }
        if (!handledLocally) {
            handledLocally = ClientScreenInteractionManager.dispatchGlobalEvent(session.sessionId(), elementId, eventName, actionName, value);
        }
        if (!handledLocally && (actionName.startsWith("server:") || session.kind() == SessionKind.TEMPLATE)) {
            sendUiEvent(elementId, eventName, actionName, value);
        }
    }

    void sendUiEvent(String elementId, String eventName, String actionName, String value) {
        CompoundTag tag = new CompoundTag();
        tag.putString("ElementId", elementId != null ? elementId : "");
        tag.putString("EventName", eventName != null ? eventName : "");
        tag.putString("ActionName", actionName != null ? actionName : "");
        tag.putString("Value", value != null ? value : "");

        if (session.kind() == SessionKind.TEMPLATE) {
            String cleanAction = actionName != null && actionName.startsWith("server:")
                    ? actionName.substring(7)
                    : (actionName != null ? actionName : "");
            ClientScreenInteractionManager.sendToServer(new UiActionC2SPacket(session.sessionId(), cleanAction, tag));
        } else {
            ClientScreenInteractionManager.sendToServer(new WebActionC2SPacket(session.sessionId(), "ui_event", tag));
        }
    }

    /**
     * Minecraft のクリップボード（ゲームの外・起動前は空として扱う）。編集は論理の側で動くが、クリップボードは GLFW なので Minecraft の
     * スレッドで読み書きする（M3f-9b。貼り付けは答えを待つ）。
     */
    static final Clipboard MINECRAFT_CLIPBOARD = new Clipboard() {
        @Override
        public String get() {
            return ClientLogicThreads.fromGame(() -> net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard(), "");
        }

        @Override
        public void set(String text) {
            ClientLogicThreads.toGame(() -> {
                try {
                    net.minecraft.client.Minecraft.getInstance().keyboardHandler.setClipboard(text);
                } catch (Throwable ignored) {
                    // ゲームの外（試験）・起動前: クリップボードは無い
                }
            });
        }
    };

    /** 描いたフレームの写し（論理の側を待たない。無ければ確定したもの）。 */
    public Optional<FrameSnapshot> drawnFrame() {
        return session.view().frames().drawn().or(() -> session.view().frames().committed());
    }

    /** 確定したフレームから引く答え（試験・画面の補助）。 */
    static <T> T orElse(Optional<T> v, Supplier<T> other) {
        return v.isPresent() ? v.get() : other.get();
    }
}
