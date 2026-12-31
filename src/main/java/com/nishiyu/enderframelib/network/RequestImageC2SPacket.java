package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * サーバーから届いたページが使う画像の、手元に無い分を頼む（EF11-5）。サーバーは {@link ImageS2CPacket} で答える。
 *
 * @param instanceId 画像を使う UI（見ている人にだけ渡す）
 * @param name       画像の名前（{@code pages:ui/logo.png}）
 * @param from       何バイト目から
 */
public record RequestImageC2SPacket(String instanceId, String name, int from) implements CustomPacketPayload {
    /** 名前の長さの上限。これより長い名前の画像は頼まない。 */
    public static final int MOST_NAME = 256;

    public static final Type<RequestImageC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "request_image"));

    public static final StreamCodec<FriendlyByteBuf, RequestImageC2SPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeUtf(packet.instanceId, 256).writeUtf(packet.name, MOST_NAME).writeVarInt(packet.from),
            buf -> new RequestImageC2SPacket(buf.readUtf(256), buf.readUtf(MOST_NAME), buf.readVarInt()));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
