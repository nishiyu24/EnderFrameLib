package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import com.nishiyu.enderframelib.server.PlayerRateLimiter.Limit;
import com.nishiyu.enderframelib.server.PlayerRateLimiter.Rate;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

/** クライアントから届いたパケットの受け手。回数を抑え（{@link PlayerRateLimiter}）、登録簿の検査つきの入口へ渡す。 */
public class ServerPayloadHandler {

    // 続けて受ける回数は、サーバーが 1 秒詰まった間に普通の遊び方で溜まる分（EF1-7）。平均の上限（間隔）は変えない
    private static final Rate FETCH_EACH = new Rate(40, 25);
    private static final Rate EVENT_EACH = new Rate(30, 34);

    // 合計の上限（EF1-12）。操作と取得は、画面・HUD・世界の画面を同時に使える 3 枚ぶん
    private static final Limit FETCH = new Limit("fetch", FETCH_EACH, FETCH_EACH.times(3));
    private static final Limit EVENT = new Limit("event", EVENT_EACH, EVENT_EACH.times(3));
    /** クライアントは購読を 1 度しか頼まない（落とすと値が届かないままになる）。使える 64 チャンネルの、解除と購読を続けて受ける。 */
    private static final Limit SUBSCRIBE = new Limit("sub", new Rate(200, 5), new Rate(50, 128));
    /** 同じ画面のくり返しは続けて受けない。合計は、画面の多いワールドに入った瞬間の分（落としても 2 秒後に頼み直す）。 */
    private static final Limit SYNC = new Limit("sync", new Rate(500, 1), new Rate(30, 64));
    /** 1 人に 1 つの設定なので、続けて受けずに最後の内容だけを渡す。 */
    private static final Limit AR_SUBSCRIBE = new Limit("ar_sub", new Rate(100, 1), new Rate(100, 1));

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
            if (!ServerPubSubManager.isValidChannel(packet.channel())) return;
            if (!PlayerRateLimiter.allow(player, SUBSCRIBE, packet.channel(), nowMs)) return;
            if (packet.isUnsubscribe()) {
                ServerPubSubManager.unsubscribe(player, packet.channel());
            } else {
                ServerPubSubManager.subscribe(player, packet.channel());
            }
        } else {
            // 内容が変わった要求を落とすと HUD が止まるので、超えた分は最後の 1 つを待たせて渡す
            PlayerRateLimiter.submit(player, AR_SUBSCRIBE, "", nowMs, "", () -> ServerPubSubManager.updateArSubscription(
                    player, packet.needsHud(), packet.needsTracker(),
                    packet.radius(), packet.targetType(), packet.hudNbtPaths(), packet.trackerNbtPaths()));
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
                // 登録簿に無くても提供元が作ることがあるので、ID はまとめずに合計で抑える
                if (WebSessionManager.isValidSessionId(packet.sessionId())
                        && PlayerRateLimiter.allow(player, SYNC, packet.sessionId(), nowMs)) {
                    WebSessionManager.handleSyncRequest(player, packet.sessionId());
                }
            }
            // 自分を閲覧者から外すだけなので、回数で落とさない（落とすと、閉じた頁の更新が届き続ける）
            case WebActionC2SPacket.STOP_VIEWING -> WebSessionManager.stopViewing(player, packet.sessionId(), tag.getLong("Sync"));
            case "fetch" -> {
                if (PlayerRateLimiter.allow(player, FETCH, sessionKey(packet.sessionId()), nowMs)) {
                    WebSessionManager.handleFetchRequest(
                            player,
                            packet.sessionId(),
                            tag.getString("RequestId"),
                            tag.getString("Endpoint"),
                            tag.getString("JsonPayload")
                    );
                }
            }
            // 回数を数える ID に ElementId を混ぜてはいけない。
            // クライアントが要素 ID を変えるだけで制限を完全に迂回できた（I-7）
            case "ui_event" -> PlayerRateLimiter.submit(player, EVENT, sessionKey(packet.sessionId()), nowMs,
                    valueSlot(packet.sessionId(), tag, tag.getString("ActionName")),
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
        String key = "state:" + (UIStateManager.findState(packet.instanceId()) != null ? packet.instanceId() : "");
        PlayerRateLimiter.submit(player, EVENT, key, nowMs, valueSlot(packet.instanceId(), packet.payload(), packet.actionName()), action);
    }

    /**
     * 回数を数える ID。登録簿に在るセッションだけを分け、ほか（クライアントだけが持つ画面・無い ID・提供元だけが知る ID）は全て 1 つに
     * まとめる。無い ID でも開いているメニューへの操作は届くので、分けると ID を変えるだけで制限を抜けられる（EF1-12）。
     */
    private static String sessionKey(@Nullable String sessionId) {
        return "session:" + (WebSessionManager.findStandaloneSession(sessionId) != null ? sessionId : "");
    }

    /** 値の変更なら、置き換えてよい欄の名前（画面・要素・イベント・動作）。それ以外と、覚えておくには大きすぎるものは null。 */
    private static @Nullable String valueSlot(@Nullable String screenId, @Nullable CompoundTag payload, String actionName) {
        if (payload == null || screenId != null && screenId.length() > 4 * MAX_WAITING_ID) return null;
        String event = payload.getString("EventName"), element = payload.getString("ElementId");
        if (!WebSessionManager.isValueEvent(event) || element.isEmpty() || element.length() > MAX_WAITING_ID) return null;
        if (actionName.length() > 2 * MAX_WAITING_ID || payload.getString("Value").length() > MAX_WAITING_VALUE) return null;
        return screenId + '\n' + element + '\n' + event + '\n' + actionName;
    }
}
