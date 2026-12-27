package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/** 映そうとしている UI の頁がまだ届いていない。見せてよければ、サーバーが {@link OpenUiS2CPacket} で答える。 */
@ApiStatus.Internal
public record RequestUiC2SPacket(String instanceId) implements CustomPacketPayload {

    public static final Type<RequestUiC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "request_ui"));

    public static final StreamCodec<FriendlyByteBuf, RequestUiC2SPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeUtf(packet.instanceId, 256), buf -> new RequestUiC2SPacket(buf.readUtf(256)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
