package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/** サーバーが出した HUD を消す（{@code instanceId} が空なら、サーバーが出したもの全部）。 */
@ApiStatus.Internal
public record ClearHudS2CPacket(String instanceId) implements CustomPacketPayload {

    public static final Type<ClearHudS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "clear_hud"));

    public static final StreamCodec<FriendlyByteBuf, ClearHudS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeUtf(packet.instanceId, 256), buf -> new ClearHudS2CPacket(buf.readUtf(256)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        EnderFrameNetwork.onClient(context, client -> client.clearHud(instanceId));
    }
}
