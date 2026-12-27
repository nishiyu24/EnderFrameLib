package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 中の接続（{@link Wire}）を、外側の本物の接続に載せる荷。中身を解くのは両端の {@link Wire} だけ。 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class Tunnel {
    /** 荷の大きさの上限（Minecraft の上限 1 MiB・32 KiB の内側）。 */
    static final int DOWN = 900_000, UP = 30_000;
    /** 中の接続を通す荷の名前空間。ほかの MOD の荷は、次元の名前や人で物を覚える外の世界の控えを書き換えうるので、どちらの向きも通さない。 */
    private static final Set<String> PASSED = Set.of("minecraft", "neoforge", "c");

    /**
     * 中の世界へ入る・出る。
     *
     * @param at 遊ぶモニターの左下のブロック（画面で遊ぶなら空）。使ってよいかは、サーバーが自分の世界を見て決める
     */
    record Ask(boolean enter, Optional<BlockPos> at) implements CustomPacketPayload {
        static final Type<Ask> TYPE = named("ask");
        static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Ask::enter, ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Ask::at, Ask::new);

        @Override public Type<Ask> type() { return TYPE; }
    }

    /** 入れない・追い出された理由。 */
    record Shut(String why) implements CustomPacketPayload {
        static final Type<Shut> TYPE = named("shut");
        static final StreamCodec<RegistryFriendlyByteBuf, Shut> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Shut::why, Shut::new);

        @Override public Type<Shut> type() { return TYPE; }
    }

    record Down(byte[] bytes) implements CustomPacketPayload {
        static final Type<Down> TYPE = named("down");
        static final StreamCodec<RegistryFriendlyByteBuf, Down> CODEC = StreamCodec.composite(ByteBufCodecs.byteArray(DOWN), Down::bytes, Down::new);

        @Override public Type<Down> type() { return TYPE; }
    }

    record Up(byte[] bytes) implements CustomPacketPayload {
        static final Type<Up> TYPE = named("up");
        static final StreamCodec<RegistryFriendlyByteBuf, Up> CODEC = StreamCodec.composite(ByteBufCodecs.byteArray(UP), Up::bytes, Up::new);

        @Override public Type<Up> type() { return TYPE; }
    }

    private Tunnel() {}

    static boolean passes(CustomPacketPayload p) { return PASSED.contains(p.type().id().getNamespace()); }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> named(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(McWorld.NAMESPACE, path));
    }

    /** 見本を持たない相手ともつながる（無ければ、画面がそう言う）。処理は両側とも Minecraft のスレッド。 */
    @SubscribeEvent
    static void onRegister(RegisterPayloadHandlersEvent event) {
        event.registrar("2").optional()
                .playToServer(Ask.TYPE, Ask.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) InnerWorld.ask(s, p.enter, p.at.orElse(null)); })
                .playToServer(Up.TYPE, Up.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) InnerWorld.up(s, p.bytes); })
                .playToClient(Down.TYPE, Down.CODEC, Tunnel::down)
                .playToClient(Shut.TYPE, Shut.CODEC, Tunnel::shut);
    }

    private static void down(Down p, IPayloadContext c) { InnerClient.receive(p.bytes); }

    private static void shut(Shut p, IPayloadContext c) { InnerClient.shut(p.why); }

    /**
     * 中のプレイヤーの名札。外のプレイヤーとは別の UUID と名前にする（同じ名前だと、1 人遊びのサーバーが持ち主と取り違える）。
     *
     * @param outer 外のプレイヤー
     */
    static GameProfile inner(GameProfile outer) {
        String name = "mc_" + outer.getName();
        GameProfile p = new GameProfile(UUID.nameUUIDFromBytes((McWorld.NAMESPACE + ":" + outer.getId()).getBytes(StandardCharsets.UTF_8)), name.substring(0, Math.min(16, name.length())));
        p.getProperties().putAll(outer.getProperties());
        return p;
    }
}
