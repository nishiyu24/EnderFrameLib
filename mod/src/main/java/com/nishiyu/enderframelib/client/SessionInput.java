package com.nishiyu.enderframelib.client;
import io.github.bulixengine.platform.window.Clipboard;

import io.github.bulixengine.common.TextEditing;
import io.github.bulixengine.common.UiInput;
import io.github.bulixengine.core.text.model.TextSelection;
import io.github.bulixengine.core.paint.scene.SceneHit;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import net.minecraft.nbt.CompoundTag;

/**
 * 1 セッション分の入力処理の Minecraft 側。ヒットテスト・pointer/mouse/click の合成・キーとテキスト編集・
 * 既定動作はコアの {@link UiInput} が行い、ここには効果音・GUI のアクションルータ・グローバルハンドラ・
 * パケット送信・隠し入力欄の文字列だけを足す。
 *
 * <p>{@code Host} / {@code ClickSink} / {@code PressResult} は {@link UiInput} の型で、
 * {@code SessionInput.Host} の綴りのまま使える。</p>
 */
public final class SessionInput extends UiInput {

    private final SessionContext session;
    /**
     * 編集中の入力欄の描画 ID とその持ち主の節の ID（GUI の文字入力の行き先。無ければ空）と、範囲選択（M4-4a でコアのビューから移した。
     * MOD の画面だけが使い、文書を捨てると消える）。
     */
    private String activeInputId = "";
    private String activeInputBaseId = "";
    private final TextSelection textSelection = new TextSelection();

    SessionInput(SessionContext session) {
        super(session.view());
        this.session = session;
        textEdit().clipboard(MINECRAFT_CLIPBOARD); // テキスト欄の編集はスタンドアロンと同じ部品。クリップボードだけ Minecraft のもの（M4-3a）
    }

    public String activeInputId() {
        return activeInputId;
    }

    /** 編集中の入力欄の持ち主の節の ID。無ければ空。 */
    public String activeInputBaseId() {
        return activeInputBaseId;
    }

    public void setActiveInputId(String id) {
        activeInputId = id != null ? id : "";
        if (activeInputId.isEmpty()) activeInputBaseId = "";
    }

    /** 入力欄を編集中にし、その節へフォーカスを移す（対話状態だけを書く。焦点イベントは送らない）。 */
    public void activateInput(String renderId, String baseId) {
        setActiveInputId(renderId);
        activeInputBaseId = baseId != null ? baseId : "";
        var view = session.view();
        if (!activeInputBaseId.isEmpty() && view.interactionState().setFocusedNode(view.findInteractiveNode(activeInputBaseId), false)) {
            view.requestRestyle();
        }
    }

    public TextSelection textSelection() {
        return textSelection;
    }

    /** 文書を捨てた: 編集中の入力欄と範囲選択を忘れる。 */
    void clearActiveInput() {
        activeInputId = "";
        activeInputBaseId = "";
        textSelection.clear();
    }

    /**
     * Minecraft のクリップボード（ゲームの外・起動前は空として扱う）。編集は論理のスレッドで動くが、クリップボードは GLFW なので Minecraft の
     * スレッドで読み書きする（M3f-9b。貼り付けは答えを待つ）。
     */
    private static final Clipboard MINECRAFT_CLIPBOARD = new Clipboard() {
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
                }
            });
        }
    };

    @Override
    protected void playElementSound(SceneHit clicked) {
        ClientScreenInteractionManager.playElementSound(clicked);
    }

    @Override
    protected boolean mutateDomOnHover() {
        return ClientScreenInteractionManager.isMutateDomOnHover();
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

    @Override
    protected void triggerLocalEvent(String elementId, String eventName, String actionName, String value) {
        if (actionName == null || actionName.isEmpty()) return;
        boolean handledLocally = false;
        ClientScreenInteractionManager.IClientEventCallback local = ClientScreenInteractionManager.sessionEventCallback(session.sessionId());
        if (local != null) {
            handledLocally = local.onEvent(session.sessionId(), elementId, eventName, actionName, value);
        }
        if (!handledLocally) {
            handledLocally = ClientScreenInteractionManager.dispatchGlobalEvent(session.sessionId(), elementId, eventName, actionName, value);
        }
        if (!handledLocally && (actionName.startsWith("server:") || session.sync().isHeadlessState())) {
            sendUiEvent(elementId, eventName, actionName, value);
        }
    }

    @Override
    protected void sendUiEvent(String elementId, String eventName, String actionName, String value) {
        CompoundTag tag = new CompoundTag();
        tag.putString("ElementId", elementId != null ? elementId : "");
        tag.putString("EventName", eventName != null ? eventName : "");
        tag.putString("ActionName", actionName != null ? actionName : "");
        tag.putString("Value", value != null ? value : "");

        if (session.sync().isHeadlessState()) {
            String cleanAction = actionName != null && actionName.startsWith("server:")
                    ? actionName.substring(7)
                    : (actionName != null ? actionName : "");
            ClientScreenInteractionManager.sendToServer(new UiActionC2SPacket(session.sessionId(), cleanAction, tag));
        } else {
            ClientScreenInteractionManager.sendToServer(new WebActionC2SPacket(session.sessionId(), "ui_event", tag));
        }
    }
}
