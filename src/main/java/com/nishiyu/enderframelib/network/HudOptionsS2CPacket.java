package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.api.HudOptions;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** サーバーが HUD に出したページの、出し方（EF14-3）。HUD に出す {@link OpenUiS2CPacket} のすぐ後に送る。送らなければ {@link HudOptions#DEFAULT}。 */
public record HudOptionsS2CPacket(String instanceId, HudOptions options) implements CustomPacketPayload {

    public static final Type<HudOptionsS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "hud_options"));

    public static final StreamCodec<FriendlyByteBuf, HudOptionsS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeUtf(packet.instanceId, 256).writeBoolean(packet.options.inFront()).writeDouble(packet.options.seconds()),
            buf -> new HudOptionsS2CPacket(buf.readUtf(256), new HudOptions(buf.readBoolean(), buf.readDouble())));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    void handle(ClientReceiver client) {
        client.hudOptions(instanceId, options);
    }
}
