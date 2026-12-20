package com.nishiyu.enderframelib.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * クライアントの pub/sub（サーバーが配るチャンネルの値の写しと購読の要求）。M6f-7D でエンジンの内部の {@code UiPubSub}
 * から MOD へ移した（文書への写しはセッションごとの {@link SessionBindings}）。値はクライアントに 1 つで、どのスレッドから読んでもよい。
 */
public class ClientPubSubManager {
    /** 購読要求の送信口（Minecraft のスレッドで呼ぶ）。{@code null} の間は送らない。 */
    public static Consumer<String> subscriptionSender = null;

    /** チャンネル → 値の写し。 */
    private static final Map<String, Map<String, Object>> CACHE = new ConcurrentHashMap<>();
    /** 予約チャンネル（照準の先の追跡表示のデータ。届いたらパケットの受け口が描画の側へも渡す。S11）。 */
    public static final String AR_SYNC = "ar_sync";

    private ClientPubSubManager() {}

    /** チャンネル {@code channel} の購読をサーバーへ頼む（どのスレッドからでもよい。送るのは Minecraft のスレッド）。 */
    public static void requestSubscribe(String channel) {
        ClientLogicThreads.toGame(() -> {
            Consumer<String> sender = subscriptionSender;
            if (sender != null) sender.accept(channel);
        });
    }

    /** チャンネルの値の読み取り専用の写し（無ければ空）。 */
    public static Map<String, Object> getChannelData(String channel) {
        Map<String, Object> data = channel != null ? CACHE.get(channel) : null;
        return data != null ? Collections.unmodifiableMap(data) : Collections.emptyMap();
    }

    /** 仮想リストの行（キー {@code id}・値 {@code count}。数の大きい順、同じなら鍵の順）。 */
    static List<Map<String, String>> channelRows(String channel) {
        List<Map<String, String>> rows = new ArrayList<>();
        for (Map.Entry<String, Object> e : getChannelData(channel).entrySet()) {
            Map<String, String> row = new HashMap<>();
            row.put("id", e.getKey());
            row.put("count", String.valueOf(e.getValue()));
            rows.add(row);
        }
        rows.sort((a, b) -> {
            try {
                int c = Integer.compare(Integer.parseInt(b.get("count")), Integer.parseInt(a.get("count")));
                if (c != 0) return c;
            } catch (NumberFormatException ignored) {
                // 数でない値は鍵の順
            }
            return a.get("id").compareTo(b.get("id"));
        });
        return rows;
    }

    public static void clearAll() {
        CACHE.clear();
    }

    /** 差分（または全量）を取り込み、値が変わったら各セッションの論理の側で文書へ写す（M3f-9b）。 */
    public static void onReceiveUpdate(String channel, boolean isFull, Map<String, Object> diffData) {
        Map<String, Object> current = CACHE.computeIfAbsent(channel, k -> new ConcurrentHashMap<>());
        boolean changed = false;
        if (isFull) {
            if (!current.equals(diffData)) {
                current.clear();
                diffData.forEach((k, v) -> { if (v != null) current.put(k, v); });
                changed = true;
            }
        } else {
            for (Map.Entry<String, Object> e : diffData.entrySet()) {
                if (e.getValue() == null) changed |= current.remove(e.getKey()) != null;
                else changed |= !Objects.equals(current.put(e.getKey(), e.getValue()), e.getValue());
            }
        }
        if (!changed) return;
        for (SessionContext session : ClientWebManager.sessions()) {
            session.post(() -> session.bindings().refresh(channel));
        }
    }
}
