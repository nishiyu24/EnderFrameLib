package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/** 見本のデスクトップを開く（{@code window} は初めに開く窓の名前。空なら開かない）。 */
@ApiStatus.Internal
public record OpenDesktopS2CPacket(String window) implements CustomPacketPayload {

    public static final Type<OpenDesktopS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "open_desktop"));

    public static final StreamCodec<FriendlyByteBuf, OpenDesktopS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeUtf(packet.window, 64), buf -> new OpenDesktopS2CPacket(buf.readUtf(64)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        EnderFrameNetwork.onClient(context, client -> client.openDesktop(window));
    }
}
