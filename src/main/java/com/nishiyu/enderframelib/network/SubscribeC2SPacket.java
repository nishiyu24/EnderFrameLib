package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** チャンネル {@code channel} の購読と、その取り消し（{@code isUnsubscribe}）。 */
public record SubscribeC2SPacket(String channel, boolean isUnsubscribe) implements CustomPacketPayload {

    private static final int MAX_CHANNEL_LENGTH = 256;

    public static final Type<SubscribeC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "subscribe_pubsub"));

    public static final StreamCodec<FriendlyByteBuf, SubscribeC2SPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeUtf(packet.channel(), MAX_CHANNEL_LENGTH);
                buf.writeBoolean(packet.isUnsubscribe());
            },
            buf -> new SubscribeC2SPacket(buf.readUtf(MAX_CHANNEL_LENGTH), buf.readBoolean()));

    public SubscribeC2SPacket(String channel) {
        this(channel, false);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
