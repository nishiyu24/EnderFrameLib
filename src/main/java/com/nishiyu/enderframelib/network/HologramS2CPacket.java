package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.api.Hologram;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** ホログラムを出す（同じ {@code id} は置き換える）。クライアントは、置いた所のほかのディメンションでは描かない。 */
public record HologramS2CPacket(String id, Hologram hologram) implements CustomPacketPayload {

    public static final Type<HologramS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "hologram"));

    public static final StreamCodec<FriendlyByteBuf, HologramS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> packet.write(buf), HologramS2CPacket::read);

    private static HologramS2CPacket read(FriendlyByteBuf buf) {
        String id = buf.readUtf(256), sessionId = buf.readUtf(256);
        ResourceKey<Level> dimension = buf.readBoolean() ? buf.readResourceKey(Registries.DIMENSION) : null;
        Vec3 center = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        float width = buf.readFloat(), height = buf.readFloat(), yaw = buf.readFloat(), pitch = buf.readFloat(), roll = buf.readFloat();
        boolean billboard = buf.readBoolean();
        @Nullable UUID follows = buf.readBoolean() ? buf.readUUID() : null;
        return new HologramS2CPacket(id, new Hologram(sessionId, dimension, center, width, height, yaw, pitch, roll, billboard, follows, buf.readDouble(), buf.readBoolean()));
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeUtf(id, 256);
        buf.writeUtf(hologram.sessionId(), 256);
        buf.writeBoolean(hologram.dimension() != null);
        if (hologram.dimension() != null) buf.writeResourceKey(hologram.dimension());
        buf.writeDouble(hologram.center().x);
        buf.writeDouble(hologram.center().y);
        buf.writeDouble(hologram.center().z);
        buf.writeFloat(hologram.widthBlocks());
        buf.writeFloat(hologram.heightBlocks());
        buf.writeFloat(hologram.yawDegrees());
        buf.writeFloat(hologram.pitchDegrees());
        buf.writeFloat(hologram.rollDegrees());
        buf.writeBoolean(hologram.billboard());
        buf.writeBoolean(hologram.follows() != null);
        if (hologram.follows() != null) buf.writeUUID(hologram.follows());
        buf.writeDouble(hologram.maxDistance());
        buf.writeBoolean(hologram.interactive());
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    void handle(ClientReceiver client) {
        client.showHologram(this);
    }
}
