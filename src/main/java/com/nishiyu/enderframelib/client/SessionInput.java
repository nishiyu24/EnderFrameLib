package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.DocumentActions;
import com.nishiyu.enderframelib.dom.DocumentDragDrop;
import com.nishiyu.enderframelib.dom.DropSink;
import com.nishiyu.enderframelib.dom.FieldChange;
import com.nishiyu.enderframelib.dom.ImageTitles;
import com.nishiyu.enderframelib.dom.control.ControlHint;
import com.nishiyu.enderframelib.dom.control.PageControls;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.resource.ProblemKind;
import io.github.bulixengine.host.ElementHandle;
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
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * 1 セッション分の入力の Minecraft 側（エンジンの計画書 §2.5 の M6f-7C）。ポインター・ホイール・キー・文字はビューの入力の口
 * {@code view.input().dispatch(HostInput)} へ渡し、当たり・押下・フォーカス・編集・一覧・既定動作はエンジンが行う（以前の {@code UiInput} の
 * 下位クラスと、画面ごとの編集・一覧・フォーカスの部品を消した）。ここには Minecraft にしかないもの（クリップボード・GUI の受け皿・グローバル
 * ハンドラ・パケットの送信）だけを足す。
 *
 * <p>入力はセッションの論理の側の列で処理する。答え（画面が入力を使ったか）が要るもの（押す・ホイール・キー・文字）だけ、論理の側が空いていれば
 * その場で処理し、塞がっていれば確定したフレームの事実（描いたフレームの当たり・編集中か）で答えて、列に入れる（決定 CE。描画のスレッドは論理の側を
 * 待たない）。ほかの入力は、いつも列に入れるだけ（EF3-11）。</p>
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
    /** 今の文書の画像の名前（論理の側）。 */
    private @Nullable ImageTitles titles;
    /** 今の文書の部品（論理の側）。 */
    private @Nullable PageControls controls;
    /** 今押している修飾キーの読み口（Minecraft のマウスの知らせは修飾キーを運ばない。試験は替える）。 */
    IntSupplier modifiers = GlfwKeys::heldModifiers;

    SessionInput(SessionContext session) {
        this.session = session;
        this.scenes = new SceneGestures(session.sessionId());
    }

    /** ビューを作った後: テキスト欄の編集はエンジン。クリップボードだけ Minecraft のもの（{@link SessionContext#steer} したページは、そのページだけのもの）。 */
    void viewCreated() {
        session.view().input().setClipboard(session.steered() ? Clipboard.inMemory() : MINECRAFT_CLIPBOARD);
    }

    /** 画面の受け皿を替える（{@code null} で外す）。 */
    public void setGui(Gui callbacks) {
        gui = callbacks != null ? callbacks : Gui.NONE;
    }

    /** 画面の受け皿を {@code callbacks} のときだけ外す（後から開いた画面の受け皿を消さない）。 */
    public void clearGui(Gui callbacks) {
        if (gui == callbacks) gui = Gui.NONE;
    }

    /** 画面がセッションを使い始めたか、返した。アイテムのツールチップは、画面に出ている間は Minecraft が、ほかの間はページが出す（EF11-2）。 */
    void screenChanged() {
        session.post(() -> {
            if (titles != null) titles.again();
        });
    }

    // ------------------------------------------------------------------
    // ホストの入力（Minecraft のスレッド）
    // ------------------------------------------------------------------

    /** 今の修飾キーを添えたポインターの状態（Ctrl＋クリック・Shift＋クリック・Ctrl＋ホイールを文書へ届ける。M6f-9）。 */
    private PointerState pointer() {
        return PointerState.builder().modifiers(modifiers.getAsInt()).build();
    }

    /**
     * 当たっている点（描くたび・tick ごとに呼ぶ）。動かず、ページも変わっていなければ届けない: 届けるたびに論理の側が 1 フレーム動く（EF3-1）。
     * ページが変わったら、動かないポインターの下の要素も変わりうるので届ける。
     */
    public void hover(double x, double y) {
        int keys = modifiers.getAsInt();
        SessionFrame frame = session.frame();
        if (!held && frame == hoverFrame && x == hoverX && y == hoverY && keys == hoverKeys) {
            session.stillInUse();
            return;
        }
        move(x, y);
        hoverFrame = frame;
        hoverX = x;
        hoverY = y;
        hoverKeys = keys;
    }

    /** 最後に {@link #hover} で届けた点と、そのときのページ（ほかの入力が来たら、ページを null にして忘れる）。Minecraft のスレッドだけ。 */
    private double hoverX, hoverY;
    private int hoverKeys;
    private @org.jetbrains.annotations.Nullable SessionFrame hoverFrame;
    private boolean held;

    /** ポインターの移動（ビューの CSS px）。 */
    public void move(double x, double y) {
        hoverFrame = null;
        session.send(HostInput.pointerMove(x, y, pointer()));
        if (held) toControls(c -> c.moved(x, y));
    }

    /** ポインターが面を離れた。 */
    public void leave() {
        hoverFrame = null;
        session.send(HostInput.pointerLeave(pointer()));
    }

    /**
     * {@code (x, y)} で GLFW のボタン {@code button} を押す。画面が押下を使ったか（論理の側が塞がっていれば、描いたフレームでその点に
     * ページがあるか。エンジンの答えと同じ）を返す。
     */
    public boolean press(double x, double y, int button) {
        MouseButton b = GlfwKeys.button(button);
        if (b == null) return false;
        held = true;
        hoverFrame = null;
        if (hitAt(x, y).isEmpty()) toControls(PageControls::pressedNothing);
        return dispatch(() -> used(captured() || hitAt(x, y).isPresent()), HostInput.pointerMove(x, y, pointer()), HostInput.pointerButton(b, true, pointer())).consumed();
    }

    /** {@code (x, y)} で GLFW のボタン {@code button} を離す。 */
    public void release(double x, double y, int button) {
        MouseButton b = GlfwKeys.button(button);
        if (b == null) return;
        held = false;
        hoverFrame = null;
        session.send(HostInput.pointerMove(x, y, pointer()), HostInput.pointerButton(b, false, pointer()));
        toControls(c -> c.released(x, y));
    }

    /** ホイール（Minecraft の目盛り。上・左が正。ビューの口と同じ向き）。画面が使ったかを返す。 */
    public boolean wheel(double x, double y, double dx, double dy) {
        float step = com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig.CURRENT.scrollSensitivity / 30f; // 1 目盛りの量は利用者の設定
        hoverFrame = null;
        return dispatch(() -> used(captured() || overScroller(x, y)), HostInput.pointerMove(x, y, pointer()), HostInput.wheel(dx * step, dy * step, pointer())).consumed();
    }

    /**
     * 点の下のページに、この向きのホイールを受けるものがあるか: スクロールできるボックス（端に着いて、もう動かないものも）か、{@code onwheel} の動作。
     * ワールドの面では、{@link #wheel} が使わなかったホイールをホットバーに戻すかをこれで決める（EF5-1。一覧の端で持ち物が替わらないように）。
     */
    public boolean takesWheel(double x, double y, double dx, double dy) {
        return session.answer(() -> {
            if (hitAt(x, y).flatMap(h -> session.view().elements().resolve(h.element())).map(e -> e.closest("[onwheel]")).isPresent()) return true;
            return session.shownFrame().map(f -> f.scrollContainersAt(x, y)).orElse(List.of()).stream()
                    .flatMap(h -> session.view().elements().resolve(h.element()).stream())
                    .anyMatch(e -> dy != 0 && e.getScrollHeight() > e.getClientHeight() && userScrolls(e, "overflow-y")
                            || dx != 0 && e.getScrollWidth() > e.getClientWidth() && userScrolls(e, "overflow-x"));
        }, () -> overScroller(x, y));
    }

    /** どちらかの軸はスクロールできるボックス {@code box} が、この軸を止めていないか。 */
    private boolean userScrolls(Element box, String axis) {
        return !"hidden".equals(session.view().window().getComputedStyle(box).getPropertyValue(axis));
    }

    /** GLFW のキーの押下・解放。ビューが使ったか（論理の側が塞がっていれば、欄を編集中か）を返す。 */
    public boolean key(int key, int scancode, int mods, boolean down, boolean repeat) {
        return dispatch(this::editingSoFar, GlfwKeys.key(key, scancode, mods, down, repeat)).consumed();
    }

    /** 答えを待っている Esc がある。 */
    private volatile boolean escaping;

    /**
     * Esc の押下。ビューが使ったかを返す。論理の側が塞がっていれば、使ったと答えておき、処理してから、使わなかったときだけ {@code unused} を呼ぶ
     * （Minecraft のスレッド）。すぐに「使わなかった」と答えると、開いているメニューの代わりに、画面が閉じる（EF15-1）。待っている間にもう 1 度押せば、
     * 使わなかったと答える（ページが固まっていても、画面を閉じられる）。
     */
    public boolean escape(int scancode, int mods, Runnable unused) {
        if (escaping) {
            escaping = false;
            return false;
        }
        escaping = true; // 列に入れる前に立てる（入れた途端に答えが来ることがある）
        boolean[] waits = new boolean[1];
        boolean used = session.dispatch(() -> used(waits[0] = true), result -> {
            escaping = false;
            if (result != null && !result.consumed()) ClientLogicThreads.toGame(unused);
        }, GlfwKeys.key(GLFW.GLFW_KEY_ESCAPE, scancode, mods, true, false)).consumed();
        if (!waits[0]) escaping = false;
        return used;
    }

    private InputResult dispatch(Supplier<InputResult> fromFrame, HostInput... inputs) { return session.dispatch(fromFrame, result -> {}, inputs); }

    /** 文字の入力（変換していれば、その確定）。ビューが使ったか（欄を編集中か）を返す。 */
    public boolean text(String text) {
        if (text == null || text.isEmpty()) return false;
        composing(null, 0); // 終わりの知らせが、確定した文字の後に来ることがある
        return dispatch(this::editingSoFar, HostInput.text(text)).consumed();
    }

    /** 変換の途中か（Minecraft のスレッド）。 */
    private boolean composing;

    /** 変換（IME）の途中の文字 {@code text} と、その中のカーソル。null なら変換が終わった（確定した文字は {@link #text} で来る）。 */
    public void composing(@Nullable String text, int cursor) {
        if (text == null) {
            if (composing) session.send(HostInput.compositionEnd(""));
        } else {
            if (!composing) session.send(HostInput.compositionStart());
            session.send(HostInput.compositionUpdate(text, cursor));
        }
        composing = text != null;
    }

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
        move(x, y);
        session.send(HostInput.dragEnter(x, y, 0, data), HostInput.dragOver(x, y, 0, data), HostInput.dragDrop(x, y, 0, data));
    }

    /** 描いたフレームで点 {@code (x, y)} の下の要素（無ければ空。論理の側を待たない）。 */
    public Optional<HitResult> hitAt(double x, double y) {
        return session.shownFrame().flatMap(f -> f.hitTest(x, y));
    }

    private static InputResult used(boolean used) { return new InputResult(false, used); }

    private boolean captured() { return session.inputState().held() != null; }

    /** 描いたフレームで、点の下に、ページの全体のほかにスクロールするボックスがあるか。 */
    private boolean overScroller(double x, double y) {
        ElementHandle page = session.frame().root();
        return session.shownFrame().map(f -> f.scrollContainersAt(x, y).stream().anyMatch(h -> !h.element().equals(page))).orElse(false);
    }

    /** 論理の側を待たない答え: 欄を編集中（文字の入るフォーカス。論理の側が処理し終えた入力まで）なら使った。 */
    private InputResult editingSoFar() {
        return used(session.inputState().editing());
    }

    // ------------------------------------------------------------------
    // 文書から外へ出る動作（論理の側。ビューのフック）
    // ------------------------------------------------------------------

    /**
     * 文書を結んだ: 値の変化・送信・落とした結果を画面の受け皿へ渡し、動作名・転送・押した音（{@link DocumentActions}）とドラッグ＆ドロップ
     * （{@link DocumentDragDrop}）とアイテムの画像の名前（{@link ImageTitles}）と場面のカメラの操作を付ける（論理の側）。
     */
    void attach(io.github.bulixengine.web.Document doc) {
        if (doc == null) return;
        FieldChange typed = FieldChange.attach(doc);
        doc.addEventListener("input", this::valueChanged, true);
        doc.addEventListener("change", e -> { if (!typed.telling()) valueChanged(e); }, true);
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
                if (!session.steered()) ClientScreenInteractionManager.playElementSound(element);
            }
        });
        DocumentDragDrop.attach(doc, (dragged, target, action) -> {
            DropSink sink = gui.dropped();
            if (sink != null) sink.dropped(dragged, target, action);
        });
        titles = ImageTitles.attach(doc, ItemSpecs::title, src -> session.screenHold() != null && src.startsWith("item:"));
        scenes.attach(doc);
        ZoomGestures.attach(doc, () -> PageZoom.on() && session.screenHold() != null ? session.screenHold().zoom() : null);
        controls = PageControls.attach(doc, ClientLocalEnvProvider::translateKey, selector -> session.problems().add(ProblemKind.VALUE, selector, "not a CSS selector"));
        controlsChanged();
    }

    /** ページの部品が増えたか減った（論理の側）。 */
    void controlsChanged() { if (controls != null) controls.update(session.stateStore().controls()); }

    /** フレームを組んだ（論理の側）。 */
    void framed(int width, int height) { if (controls != null) controls.sized(width, height); }

    /** フォーカスのある要素の、部品としての使い方（論理の側）。 */
    List<ControlHint> hints(Element focused) { return controls != null ? controls.hints(focused) : List.of(); }

    private void toControls(Consumer<PageControls> task) { session.post(() -> { if (controls != null) task.accept(controls); }); }

    private void valueChanged(Event e) {
        if (!(e.getTarget() instanceof Element el)) return;
        String value = valueOf(el);
        session.stateStore().fieldChanged(el, value); // 先にストアへ入れる: 画面の受け皿は、新しい値を state から読める
        Gui g = gui;
        if (g.inputChanged() != null && !el.getId().isEmpty()) g.inputChanged().accept(el.getId(), value);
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
        PageOwner owner = session.owner();
        if (owner != null && (owner.takesServerActions() || !UiActionC2SPacket.isForServer(actionName))) {
            owner.action(elementId, eventName, actionName, value);
            return;
        }
        boolean handledLocally = false;
        ClientScreenInteractionManager.IClientEventCallback local = ClientScreenInteractionManager.sessionEventCallback(session.sessionId());
        if (local != null) {
            handledLocally = local.onEvent(session.sessionId(), elementId, eventName, actionName, value);
        }
        if (!handledLocally) {
            handledLocally = ClientScreenInteractionManager.dispatchGlobalEvent(session.sessionId(), elementId, eventName, actionName, value);
        }
        if (!handledLocally && (UiActionC2SPacket.isForServer(actionName) || session.kind() == SessionKind.TEMPLATE)) {
            sendUiEvent(elementId, eventName, actionName, UiActionC2SPacket.hasArgument(actionName) ? "" : value);
        }
    }

    void sendUiEvent(String elementId, String eventName, String actionName, String value) {
        PageOwner owner = session.owner();
        if (owner != null && owner.takesServerActions()) owner.action(elementId, eventName, actionName, value);
        else ServerLink.send(UiActionC2SPacket.of(session.sessionId(), actionName, elementId, eventName, value));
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

    /** 確定したフレームから引く答え（試験・画面の補助）。 */
    static <T> T orElse(Optional<T> v, Supplier<T> other) {
        return v.isPresent() ? v.get() : other.get();
    }
}
