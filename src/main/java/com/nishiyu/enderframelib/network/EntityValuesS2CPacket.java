package com.nishiyu.enderframelib.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 頼まれた値のうち、前に送ったものと違う分（EF3-3）。値は NBT のパス → 文字列。載っていないものは変わっていない。
 *
 * @param fresh    前に届いた値を全て捨ててから当てる（頼みが替わった後の初めの 1 回）
 * @param target   照準の先の値（変わっていなければ空の {@link Optional}、見るものが無くなったら空の表）
 * @param entities 値が変わった実体の番号と、その全ての値（空の表なら、もう範囲にいない）
 */
public record EntityValuesS2CPacket(
        boolean fresh,
        Optional<Map<String, String>> target,
        Map<Integer, Map<String, String>> entities
) implements CustomPacketPayload {

    private static final int MAX_NAME_LENGTH = 128, MAX_VALUE_LENGTH = 256;
    private static final int MAX_VALUES = WatchEntitiesC2SPacket.MAX_PATHS * TrackedKind.values().length;
    /** 入れてよい実体の数。サーバーは 1 種類につき 128 体までしか集めず、去った分と合わせてもこれに収まる。 */
    static final int MAX_ENTITIES = 2 * 128 * TrackedKind.values().length;

    public static final Type<EntityValuesS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "entity_values"));

    private static final StreamCodec<ByteBuf, Map<String, String>> VALUES = ByteBufCodecs.map(
            HashMap::new, ByteBufCodecs.stringUtf8(MAX_NAME_LENGTH), ByteBufCodecs.stringUtf8(MAX_VALUE_LENGTH), MAX_VALUES);

    public static final StreamCodec<FriendlyByteBuf, EntityValuesS2CPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, EntityValuesS2CPacket::fresh,
            ByteBufCodecs.optional(VALUES), EntityValuesS2CPacket::target,
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT, VALUES, MAX_ENTITIES), EntityValuesS2CPacket::entities,
            EntityValuesS2CPacket::new);

    public void handle(IPayloadContext context) {
        EnderFrameNetwork.onClient(context, client -> client.entityValues(this));
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
