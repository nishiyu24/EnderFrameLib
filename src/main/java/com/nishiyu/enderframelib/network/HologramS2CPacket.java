package com.nishiyu.enderframelib.network;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

/**
 * ホログラムを出す（同じ {@code id} は置き換える）。
 *
 * @param instanceId 映す UI
 * @param dimension  置いたディメンション（クライアントは、ほかのディメンションでは描かない）
 */
public record HologramS2CPacket(
        String id,
        String instanceId,
        ResourceKey<Level> dimension,
        double x,
        double y,
        double z,
        float widthBlocks,
        float heightBlocks,
        float yaw,
        boolean billboard,
        double maxDistance,
        boolean interactive
) implements CustomPacketPayload {

    public static final Type<HologramS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "hologram"));

    public static final StreamCodec<FriendlyByteBuf, HologramS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> packet.write(buf), HologramS2CPacket::read);

    private static HologramS2CPacket read(FriendlyByteBuf buf) {
        return new HologramS2CPacket(buf.readUtf(256), buf.readUtf(256), buf.readResourceKey(Registries.DIMENSION), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readDouble(), buf.readBoolean());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeUtf(id, 256);
        buf.writeUtf(instanceId, 256);
        buf.writeResourceKey(dimension);
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(widthBlocks);
        buf.writeFloat(heightBlocks);
        buf.writeFloat(yaw);
        buf.writeBoolean(billboard);
        buf.writeDouble(maxDistance);
        buf.writeBoolean(interactive);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        EnderFrameNetwork.onClient(context, client -> client.showHologram(this));
    }
}
