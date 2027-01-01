package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.loader.Channels;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiConsumer;

/** 通信の定義: どのパケットを、どちらへ送り、誰が受けるか。 */
public final class EnderFrameNetwork {
    private EnderFrameNetwork() {}

    /**
     * サーバーへ届くペイロードの受け手（M4-6a: 通信の定義はサーバーの実装を知らない。登録する側〈MOD の入口〉がサーバーの受け手を渡す）。
     */
    public record ServerHandlers(BiConsumer<UiActionC2SPacket, ServerPlayer> uiAction, BiConsumer<RequestUiC2SPacket, ServerPlayer> requestUi,
                                 BiConsumer<StopViewingC2SPacket, ServerPlayer> stopViewing, BiConsumer<SubscribeC2SPacket, ServerPlayer> subscribe,
                                 BiConsumer<WatchEntitiesC2SPacket, ServerPlayer> watchEntities, BiConsumer<RequestImageC2SPacket, ServerPlayer> requestImage) {
    }

    /** クライアントへ届くペイロードの受け手（クライアントの初期化が 1 回渡す。専用サーバーでは null のまま）。 */
    private static volatile @Nullable ClientReceiver clientReceiver;

    public static void receiveOnClient(@Nullable ClientReceiver receiver) {
        clientReceiver = receiver;
    }

    /** 送る側は、相手に口があるかを見てから送る（{@link ServerPacketSender}・クライアントは {@code ServerLink}）。 */
    public static void register(Channels channels, ServerHandlers server) {
        toClient(channels, OpenUiS2CPacket.TYPE, OpenUiS2CPacket.STREAM_CODEC, OpenUiS2CPacket::handle);
        toClient(channels, OpenMenuS2CPacket.TYPE, OpenMenuS2CPacket.STREAM_CODEC, OpenMenuS2CPacket::handle);
        toClient(channels, StateDeltaS2CPacket.TYPE, StateDeltaS2CPacket.STREAM_CODEC, StateDeltaS2CPacket::handle);
        toClient(channels, HudOptionsS2CPacket.TYPE, HudOptionsS2CPacket.STREAM_CODEC, HudOptionsS2CPacket::handle);
        toClient(channels, ClearHudS2CPacket.TYPE, ClearHudS2CPacket.STREAM_CODEC, ClearHudS2CPacket::handle);
        toClient(channels, HologramS2CPacket.TYPE, HologramS2CPacket.STREAM_CODEC, HologramS2CPacket::handle);
        toClient(channels, RemoveHologramS2CPacket.TYPE, RemoveHologramS2CPacket.STREAM_CODEC, RemoveHologramS2CPacket::handle);
        toClient(channels, PubSubUpdateS2CPacket.TYPE, PubSubUpdateS2CPacket.STREAM_CODEC, PubSubUpdateS2CPacket::handle);
        toClient(channels, EntityValuesS2CPacket.TYPE, EntityValuesS2CPacket.STREAM_CODEC, EntityValuesS2CPacket::handle);
        toClient(channels, ImageS2CPacket.TYPE, ImageS2CPacket.STREAM_CODEC, ImageS2CPacket::handle);
        toClient(channels, ShowRecipesS2CPacket.TYPE, ShowRecipesS2CPacket.STREAM_CODEC, ShowRecipesS2CPacket::handle);

        channels.toServer(UiActionC2SPacket.TYPE, UiActionC2SPacket.STREAM_CODEC, server.uiAction());
        channels.toServer(RequestUiC2SPacket.TYPE, RequestUiC2SPacket.STREAM_CODEC, server.requestUi());
        channels.toServer(StopViewingC2SPacket.TYPE, StopViewingC2SPacket.STREAM_CODEC, server.stopViewing());
        channels.toServer(SubscribeC2SPacket.TYPE, SubscribeC2SPacket.STREAM_CODEC, server.subscribe());
        channels.toServer(WatchEntitiesC2SPacket.TYPE, WatchEntitiesC2SPacket.STREAM_CODEC, server.watchEntities());
        channels.toServer(RequestImageC2SPacket.TYPE, RequestImageC2SPacket.STREAM_CODEC, server.requestImage());
    }

    private static <P extends CustomPacketPayload> void toClient(Channels channels, CustomPacketPayload.Type<P> type,
                                                                 StreamCodec<? super RegistryFriendlyByteBuf, P> codec, BiConsumer<P, ClientReceiver> handle) {
        channels.toClient(type, Traffic.counted(type, codec), packet -> {
            ClientReceiver receiver = clientReceiver;
            if (receiver != null) handle.accept(packet, receiver);
        });
    }
}
