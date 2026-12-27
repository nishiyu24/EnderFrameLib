package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import java.util.function.Consumer;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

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
        sendServerAction(actionName, value, "", UiActionC2SPacket.RPC);
    }

    /**
     * 動作 {@code [server:]名前[:引数]} をサーバーへ送る。値が空なら、書かれた引数が値になる。DOM のイベントから来た動作には、要素 ID と
     * イベントの名前を付ける。
     */
    public void sendServerAction(String actionName, Object value, String elementId, String eventName) {
        if (actionName == null || actionName.isEmpty()) return;
        ClientScreenInteractionManager.sendToServer(UiActionC2SPacket.of(sessionId, actionName, elementId, eventName,
                value != null ? String.valueOf(value) : ""));
    }

    public boolean dispatch(String action) {
        return dispatch(action, "", UiActionC2SPacket.RPC, "");
    }

    /**
     * アクションを振り分ける。{@code server:name:payload} は書かれた payload を、{@code server:name} は
     * イベントの値（{@code eventValue}）を値として送る。
     */
    public boolean dispatch(String action, String elementId, String eventName, String eventValue) {
        if (action == null || action.isEmpty()) return false;

        if (UiActionC2SPacket.isForServer(action)) {
            sendServerAction(action, UiActionC2SPacket.hasArgument(action) ? "" : eventValue, elementId, eventName);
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
