package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * この UI をもう見ていない（送った人を閲覧者から外す）。
 *
 * @param sync 最後に受け取った {@link OpenUiS2CPacket#sync}（開き直した頁と行き違ったら、サーバーが見分ける）
 */
@ApiStatus.Internal
public record StopViewingC2SPacket(String instanceId, int sync) implements CustomPacketPayload {

    public static final Type<StopViewingC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "stop_viewing"));

    public static final StreamCodec<FriendlyByteBuf, StopViewingC2SPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeUtf(packet.instanceId, 256);
                buf.writeVarInt(packet.sync);
            },
            buf -> new StopViewingC2SPacket(buf.readUtf(256), buf.readVarInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
