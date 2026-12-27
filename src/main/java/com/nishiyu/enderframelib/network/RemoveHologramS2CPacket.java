package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/** ホログラムを消す（{@code id} が空なら全部）。 */
@ApiStatus.Internal
public record RemoveHologramS2CPacket(String id) implements CustomPacketPayload {

    public static final Type<RemoveHologramS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "remove_hologram"));

    public static final StreamCodec<FriendlyByteBuf, RemoveHologramS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeUtf(packet.id, 256), buf -> new RemoveHologramS2CPacket(buf.readUtf(256)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        EnderFrameNetwork.onClient(context, client -> client.removeHologram(id));
    }
}
