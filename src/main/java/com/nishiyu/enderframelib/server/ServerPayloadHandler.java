package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import com.nishiyu.enderframelib.server.PlayerRateLimiter.Rate;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

/** クライアントから届いたパケットの受け手。回数を抑え（{@link PlayerRateLimiter}）、登録簿の検査つきの入口へ渡す。 */
public class ServerPayloadHandler {

    // 続けて受ける回数は、サーバーが 1 秒詰まった間に普通の遊び方で溜まる分（EF1-7）。平均の上限（間隔）は変えない
    private static final Rate SUBSCRIBE = new Rate(200, 5);
    private static final Rate FETCH = new Rate(40, 25);
    private static final Rate EVENT = new Rate(30, 34);
    // 同じ要求のくり返しなので、続けて受けない
    private static final Rate AR_SUBSCRIBE = new Rate(100, 1);
    private static final Rate SYNC = new Rate(500, 1);

    /** 待たせてよい値の長さの上限（待っている値がメモリを使い切らない）。 */
    private static final int MAX_WAITING_VALUE = 32_767;
    private static final int MAX_WAITING_ID = 64;

    public static void handleSubscribe(SubscribeC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) subscribe(player, packet, PlayerRateLimiter.now());
        });
    }

    static void subscribe(ServerPlayer player, SubscribeC2SPacket packet, long nowMs) {
        if (packet.channel() != null && !packet.channel().isEmpty()) {
            if (!PlayerRateLimiter.allow(player, "sub_" + packet.channel(), SUBSCRIBE, nowMs)) return;
            if (packet.isUnsubscribe()) {
                ServerPubSubManager.unsubscribe(player, packet.channel());
            } else {
                ServerPubSubManager.subscribe(player, packet.channel());
            }
        } else {
            // キーに購読内容のハッシュを混ぜる。同じ要求の連打だけを弾き、
            // 内容が変わった要求（＝落とすと HUD が止まる）は通す
            String arKey = Integer.toHexString(java.util.Objects.hash(
                    packet.needsHud(), packet.needsTracker(), packet.radius(),
                    packet.targetType(), packet.hudNbtPaths(), packet.trackerNbtPaths()));

            if (!PlayerRateLimiter.allow(player, "ar_sub_" + arKey, AR_SUBSCRIBE, nowMs)) return;
            ServerPubSubManager.updateArSubscription(
                    player, packet.needsHud(), packet.needsTracker(),
                    packet.radius(), packet.targetType(), packet.hudNbtPaths(), packet.trackerNbtPaths()
            );
        }
    }

    public static void handleWebAction(WebActionC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) webAction(player, packet, PlayerRateLimiter.now());
        });
    }

    static void webAction(ServerPlayer player, WebActionC2SPacket packet, long nowMs) {
        CompoundTag tag = packet.payload() != null ? packet.payload() : new CompoundTag();
        switch (packet.action()) {
            case "request_sync" -> {
                if (PlayerRateLimiter.allow(player, "sync_" + packet.sessionId(), SYNC, nowMs)) {
                    WebSessionManager.forceSyncToPlayer(player, packet.sessionId());
                }
            }
            case "fetch" -> {
                if (PlayerRateLimiter.allow(player, "fetch_" + packet.sessionId(), FETCH, nowMs)) {
                    WebSessionManager.handleFetchRequest(
                            player,
                            packet.sessionId(),
                            tag.getString("RequestId"),
                            tag.getString("Endpoint"),
                            tag.getString("JsonPayload")
                    );
                }
            }
            // レート制限のキーに ElementId を混ぜてはいけない。
            // クライアントが要素 ID を変えるだけで制限を完全に迂回できた（I-7）
            case "ui_event" -> PlayerRateLimiter.submit(player, "ev_" + packet.sessionId(), EVENT, nowMs,
                    valueSlot(tag, tag.getString("ActionName")),
                    () -> WebSessionManager.handleClientEvent(
                            player,
                            packet.sessionId(),
                            tag.getString("ElementId"),
                            tag.getString("EventName"),
                            tag.getString("ActionName"),
                            tag.getString("Value")
                    ));
            default -> { /* 未知のアクションは黙って捨てる */ }
        }
    }

    public static void handleUiAction(UiActionC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) uiAction(player, packet, PlayerRateLimiter.now());
        });
    }

    static void uiAction(ServerPlayer player, UiActionC2SPacket packet, long nowMs) {
        if (packet == null || packet.instanceId() == null || packet.actionName() == null) return;
        Runnable action = () -> UIStateManager.handleAction(packet.instanceId(), packet.actionName(), player, packet.payload());
        if (UiActionC2SPacket.CLOSE_ACTION.equals(packet.actionName())) {
            action.run(); // クローズ通知は自分を閲覧者から外すだけなので、直前のクリックと同 tick でも落とさない
            return;
        }
        PlayerRateLimiter.submit(player, "act_" + packet.instanceId(), EVENT, nowMs, valueSlot(packet.payload(), packet.actionName()), action);
    }

    /** 値の変更なら、置き換えてよい欄の名前（要素・イベント・動作）。それ以外と、覚えておくには大きすぎるものは null。 */
    private static @Nullable String valueSlot(@Nullable CompoundTag payload, String actionName) {
        if (payload == null) return null;
        String event = payload.getString("EventName"), element = payload.getString("ElementId");
        if (!WebSessionManager.isValueEvent(event) || element.isEmpty() || element.length() > MAX_WAITING_ID) return null;
        if (actionName.length() > 2 * MAX_WAITING_ID || payload.getString("Value").length() > MAX_WAITING_VALUE) return null;
        return element + '\n' + event + '\n' + actionName;
    }
}
