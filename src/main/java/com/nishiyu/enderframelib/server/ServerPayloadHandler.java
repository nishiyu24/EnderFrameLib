package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.config.ServerSettings;
import com.nishiyu.enderframelib.network.RequestUiC2SPacket;
import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import com.nishiyu.enderframelib.server.PlayerRateLimiter.Limit;
import com.nishiyu.enderframelib.server.PlayerRateLimiter.Rate;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.Nullable;

/** クライアントから届いたパケットの受け手。回数を抑え（{@link PlayerRateLimiter}）、登録簿の検査つきの入口へ渡す。 */
public class ServerPayloadHandler {

    /** クライアントは購読を 1 度しか頼まない（落とすと値が届かないままになる）。使える 64 チャンネルの、解除と購読を続けて受ける。 */
    private static final Limit SUBSCRIBE = new Limit("sub", new Rate(200, 5), new Rate(50, 128));
    /** 同じ画面のくり返しは続けて受けない。合計は、画面の多いワールドに入った瞬間の分（落としても 2 秒後に頼み直す）。 */
    private static final Limit SYNC = new Limit("sync", new Rate(500, 1), new Rate(30, 64));
    /** 1 人に 1 つの設定なので、続けて受けずに最後の内容だけを渡す。 */
    private static final Limit WATCH = new Limit("watch", new Rate(100, 1), new Rate(100, 1));

    /** 待たせてよい値の長さの上限（待っている値がメモリを使い切らない）。 */
    private static final int MAX_WAITING_VALUE = 32_767;
    private static final int MAX_WAITING_ID = 64;

    public static void handleSubscribe(SubscribeC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) subscribe(player, packet, PlayerRateLimiter.now());
        });
    }

    static void subscribe(ServerPlayer player, SubscribeC2SPacket packet, long nowMs) {
        if (!ServerPubSubManager.isValidChannel(packet.channel())) return;
        if (!PlayerRateLimiter.allow(player, SUBSCRIBE, packet.channel(), nowMs)) return;
        if (packet.isUnsubscribe()) {
            ServerPubSubManager.unsubscribe(player, packet.channel());
        } else {
            ServerPubSubManager.subscribe(player, packet.channel());
        }
    }

    public static void handleWatchEntities(WatchEntitiesC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) watchEntities(player, packet, PlayerRateLimiter.now());
        });
    }

    static void watchEntities(ServerPlayer player, WatchEntitiesC2SPacket packet, long nowMs) {
        // 内容が変わった要求を落とすと HUD が止まるので、超えた分は最後の 1 つを待たせて渡す
        PlayerRateLimiter.submit(player, WATCH, "", nowMs, "", () -> ServerTargetSyncHandler.watch(player, packet));
    }

    public static void handleRequestUi(RequestUiC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) requestUi(player, packet, PlayerRateLimiter.now());
        });
    }

    static void requestUi(ServerPlayer player, RequestUiC2SPacket packet, long nowMs) {
        // 登録簿に無くても提供元が作ることがあるので、ID はまとめずに合計で抑える
        String id = packet.instanceId();
        if (UIStateManager.find(id) == null && !UiIds.isValid(id)) return;
        if (PlayerRateLimiter.allow(player, SYNC, id, nowMs)) UiRequests.request(player, id);
    }

    public static void handleStopViewing(StopViewingC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            // 自分を閲覧者から外すだけなので、回数で落とさない（落とすと、閉じた頁の更新が届き続ける）
            if (context.player() instanceof ServerPlayer player) UIStateManager.stopViewing(player, packet.instanceId(), packet.sync());
        });
    }

    public static void handleUiAction(UiActionC2SPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) uiAction(player, packet, PlayerRateLimiter.now());
        });
    }

    /** 操作の上限。続けて受ける回数は、サーバーが 1 秒詰まった間に普通の遊び方で溜まる分（EF1-7）。 */
    private static Limit actions() {
        ServerSettings settings = ServerSettings.now();
        Rate each = new Rate(settings.actionIntervalMs(), 1000 / settings.actionIntervalMs() + 1);
        return new Limit("event", each, each.times(settings.pagesAtOnce()));
    }

    static void uiAction(ServerPlayer player, UiActionC2SPacket packet, long nowMs) {
        PlayerRateLimiter.submit(player, actions(), limitKey(packet.instanceId()), nowMs, valueSlot(packet), () -> UiRequests.act(player, packet));
    }

    /**
     * 回数を数える ID。登録簿に在る UI だけを分け、ほか（クライアントだけが持つ画面・無い ID・提供元だけが知る ID）は全て 1 つにまとめる。
     * 無い ID でも開いているメニューへの操作は届くので、分けると ID を変えるだけで制限を抜けられる（EF1-12）。要素の ID も混ぜない（I-7）。
     */
    private static String limitKey(String instanceId) {
        return UIStateManager.find(instanceId) != null ? instanceId : "";
    }

    /** 値の変更なら、置き換えてよい欄の名前（画面・要素・イベント・動作）。それ以外と、覚えておくには大きすぎるものは null。 */
    private static @Nullable String valueSlot(UiActionC2SPacket packet) {
        String event = packet.eventName(), element = packet.elementId();
        if (!"oninput".equalsIgnoreCase(event) && !"onchange".equalsIgnoreCase(event)) return null;
        if (element.isEmpty() || element.length() > MAX_WAITING_ID || packet.value().length() > MAX_WAITING_VALUE) return null;
        return packet.instanceId() + '\n' + element + '\n' + event + '\n' + packet.action();
    }
}
