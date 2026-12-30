package com.nishiyu.enderframelib.loader;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * サーバーとクライアントの間のパケット。相手にこの MOD が無くてもつながる形で登録する（EF10-1）ので、送る前に、相手に受ける口があるかを見る。
 * 両方にあるときは版を比べ、違えばつながらない（決まった番号を名乗ると、パケットの形が違う相手ともつながってしまう）。
 */
public final class Channels {
    private final PayloadRegistrar registrar;

    public Channels(RegisterPayloadHandlersEvent event, String modId, String version) {
        registrar = event.registrar(modId).versioned(version).optional();
    }

    /** サーバーから届く。{@code receive} は Minecraft のスレッドで呼ぶ。 */
    public <P extends CustomPacketPayload> void toClient(CustomPacketPayload.Type<P> type, StreamCodec<? super RegistryFriendlyByteBuf, P> codec, Consumer<P> receive) {
        registrar.playToClient(type, codec, (packet, context) -> context.enqueueWork(() -> receive.accept(packet)));
    }

    /** クライアントから届く。{@code receive} はサーバーのスレッドで呼ぶ。 */
    public <P extends CustomPacketPayload> void toServer(CustomPacketPayload.Type<P> type, StreamCodec<? super RegistryFriendlyByteBuf, P> codec, BiConsumer<P, ServerPlayer> receive) {
        registrar.playToServer(type, codec, (packet, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) receive.accept(packet, player);
        }));
    }

    /** {@code player} のクライアントに、このパケットを受ける口があるか。 */
    public static boolean canReceive(ServerPlayer player, CustomPacketPayload.Type<?> type) { return player.connection.hasChannel(type); }

    /** 受ける口の無い相手に送ると、例外を投げる。 */
    public static void send(ServerPlayer player, CustomPacketPayload packet) { PacketDistributor.sendToPlayer(player, packet); }
}
