package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

public class EnderFrameNetwork {

    private EnderFrameNetwork() {}

    /**
     * プロトコルバージョン。
     * ハードコードした "1.0.0" のままだと、パケットの形を変えても
     * 新旧クライアントが同じバージョンを名乗って接続できてしまう。
     */
    private static String protocolVersion() {
        return ModList.get().getModContainerById(EnderFrameLib.MODID)
                .map(container -> container.getModInfo().getVersion().toString())
                .orElse("0.0.0");
    }

    /**
     * サーバーへ届くペイロードの受け手（M4-6a: 通信の定義はサーバーの実装を知らない。登録する側〈MOD の入口〉がサーバーの受け手を渡す）。
     */
    public record ServerHandlers(IPayloadHandler<UiActionC2SPacket> uiAction, IPayloadHandler<RequestUiC2SPacket> requestUi,
                                 IPayloadHandler<StopViewingC2SPacket> stopViewing, IPayloadHandler<SubscribeC2SPacket> subscribe,
                                 IPayloadHandler<WatchEntitiesC2SPacket> watchEntities) {
    }

    /** クライアントへ届くペイロードの受け手（クライアントの初期化が 1 回渡す。専用サーバーでは null のまま）。 */
    private static volatile @Nullable ClientReceiver clientReceiver;

    public static void receiveOnClient(@Nullable ClientReceiver receiver) {
        clientReceiver = receiver;
    }

    /** 届いたパケットを Minecraft のスレッドで受け手へ渡す。 */
    static void onClient(IPayloadContext context, Consumer<ClientReceiver> work) {
        context.enqueueWork(() -> {
            ClientReceiver receiver = clientReceiver;
            if (receiver != null) work.accept(receiver);
        });
    }

    public static void registerPayloads(final RegisterPayloadHandlersEvent event, ServerHandlers server) {
        final PayloadRegistrar registrar = event.registrar(EnderFrameLib.MODID).versioned(protocolVersion());

        registrar.playToClient(OpenUiS2CPacket.TYPE, Traffic.counted(OpenUiS2CPacket.TYPE, OpenUiS2CPacket.STREAM_CODEC), OpenUiS2CPacket::handle);
        registrar.playToClient(StateDeltaS2CPacket.TYPE, Traffic.counted(StateDeltaS2CPacket.TYPE, StateDeltaS2CPacket.STREAM_CODEC), StateDeltaS2CPacket::handle);
        registrar.playToClient(ClearHudS2CPacket.TYPE, Traffic.counted(ClearHudS2CPacket.TYPE, ClearHudS2CPacket.STREAM_CODEC), ClearHudS2CPacket::handle);
        registrar.playToClient(HologramS2CPacket.TYPE, Traffic.counted(HologramS2CPacket.TYPE, HologramS2CPacket.STREAM_CODEC), HologramS2CPacket::handle);
        registrar.playToClient(RemoveHologramS2CPacket.TYPE, Traffic.counted(RemoveHologramS2CPacket.TYPE, RemoveHologramS2CPacket.STREAM_CODEC), RemoveHologramS2CPacket::handle);
        registrar.playToClient(PubSubUpdateS2CPacket.TYPE, Traffic.counted(PubSubUpdateS2CPacket.TYPE, PubSubUpdateS2CPacket.STREAM_CODEC), PubSubUpdateS2CPacket::handle);
        registrar.playToClient(EntityValuesS2CPacket.TYPE, Traffic.counted(EntityValuesS2CPacket.TYPE, EntityValuesS2CPacket.STREAM_CODEC), EntityValuesS2CPacket::handle);
        registrar.playToClient(OpenDesktopS2CPacket.TYPE, Traffic.counted(OpenDesktopS2CPacket.TYPE, OpenDesktopS2CPacket.STREAM_CODEC), OpenDesktopS2CPacket::handle);

        registrar.playToServer(UiActionC2SPacket.TYPE, UiActionC2SPacket.STREAM_CODEC, server.uiAction());
        registrar.playToServer(RequestUiC2SPacket.TYPE, RequestUiC2SPacket.STREAM_CODEC, server.requestUi());
        registrar.playToServer(StopViewingC2SPacket.TYPE, StopViewingC2SPacket.STREAM_CODEC, server.stopViewing());
        registrar.playToServer(SubscribeC2SPacket.TYPE, SubscribeC2SPacket.STREAM_CODEC, server.subscribe());
        registrar.playToServer(WatchEntitiesC2SPacket.TYPE, WatchEntitiesC2SPacket.STREAM_CODEC, server.watchEntities());
    }
}
