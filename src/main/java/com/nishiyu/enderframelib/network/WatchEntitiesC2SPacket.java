package com.nishiyu.enderframelib.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * 今見えている HUD と追跡表示が要る値の一覧（EF3-12）。前の一覧と置き換わる。両方が空なら、もう要らない。
 *
 * @param target  照準の先のブロックかエンティティの NBT のパス
 * @param around  周りのエンティティ。種類ごとに 1 つ
 */
public record WatchEntitiesC2SPacket(List<String> target, List<EntitiesAround> around) implements CustomPacketPayload {

    /** 1 つの一覧に入れてよいパスの数。 */
    public static final int MAX_PATHS = 16;
    private static final int MAX_PATH_LENGTH = 128;

    public static final WatchEntitiesC2SPacket NOTHING = new WatchEntitiesC2SPacket(List.of(), List.of());

    public static final Type<WatchEntitiesC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "watch_entities"));

    private static final StreamCodec<ByteBuf, List<String>> PATHS = ByteBufCodecs.stringUtf8(MAX_PATH_LENGTH).apply(ByteBufCodecs.list(MAX_PATHS));
    private static final StreamCodec<ByteBuf, TrackedKind> KIND = ByteBufCodecs.idMapper(
            i -> TrackedKind.values()[Math.floorMod(i, TrackedKind.values().length)], TrackedKind::ordinal);
    private static final StreamCodec<ByteBuf, EntitiesAround> AROUND = StreamCodec.composite(
            KIND, EntitiesAround::kind, ByteBufCodecs.DOUBLE, EntitiesAround::radius, PATHS, EntitiesAround::paths, EntitiesAround::new);

    public static final StreamCodec<FriendlyByteBuf, WatchEntitiesC2SPacket> STREAM_CODEC = StreamCodec.composite(
            PATHS, WatchEntitiesC2SPacket::target,
            AROUND.apply(ByteBufCodecs.list(TrackedKind.values().length)), WatchEntitiesC2SPacket::around, WatchEntitiesC2SPacket::new);

    public boolean isEmpty() {
        return target.isEmpty() && around.isEmpty();
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
