package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import java.util.function.Consumer;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;

public class WebActionRouter {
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
        if (session != null && session.kind() == com.nishiyu.enderframelib.client.SessionKind.TEMPLATE) {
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

        // 画面が登録した受け皿は画面のコード: Minecraft のスレッドで呼ぶ（DOM のイベントは論理のスレッドから来る。M3f-9b）
        Runnable handler = exactActionHandlers.get(action);
        if (handler != null) {
            com.nishiyu.enderframelib.client.ClientLogicThreads.toGame(handler);
            return true;
        }

        for (Map.Entry<String, Consumer<String>> entry : prefixActionHandlers.entrySet()) {
            if (action.startsWith(entry.getKey())) {
                Consumer<String> payloadHandler = entry.getValue();
                String payload = action.substring(entry.getKey().length());
                com.nishiyu.enderframelib.client.ClientLogicThreads.toGame(() -> payloadHandler.accept(payload));
                return true;
            }
        }

        return false;
    }
}
