package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** 映そうとしている UI のページがまだ届いていない。見せてよければ、サーバーが {@link OpenUiS2CPacket} で答える。 */
public record RequestUiC2SPacket(String instanceId) implements CustomPacketPayload {

    public static final Type<RequestUiC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "request_ui"));

    private static final int MAX_ID = 256;

    public static final StreamCodec<FriendlyByteBuf, RequestUiC2SPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeUtf(packet.instanceId, MAX_ID), buf -> new RequestUiC2SPacket(buf.readUtf(MAX_ID)));

    /** 書ける長さか（書けないものを書くと、例外で接続が切れる）。ID は、アイテムのデータなど、だれでも書ける所からも来る。 */
    public boolean fits() { return instanceId.length() <= MAX_ID; }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
