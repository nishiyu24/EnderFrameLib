package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.ByteBuf;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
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
    /** 中の接続を通す荷の名前空間。ほかの MOD の荷は、次元の名前や人で物を覚える外のワールドの控えを書き換えうるので、どちらの向きも通さない。 */
    private static final Set<String> PASSED = Set.of("minecraft", "neoforge", "c");

    /**
     * 開くワールド。
     *
     * @param world  サーバーが作った一覧（{@link Worlds}）の中の名前（いつもの中のワールドなら空）。サーバーは自分の一覧と照らし、パスとしては使わない
     * @param fresh  今あるコピーを捨てて、コピーし直す
     * @param agreed サーバーの確認（{@link Say}）に「はい」と答えた
     */
    record Pick(String world, boolean fresh, boolean agreed) {
        /** いつもの中のワールド。 */
        static final Pick USUAL = new Pick("", false, false);
        static final StreamCodec<ByteBuf, Pick> CODEC = StreamCodec.composite(ByteBufCodecs.stringUtf8(255), Pick::world, ByteBufCodecs.BOOL, Pick::fresh, ByteBufCodecs.BOOL, Pick::agreed, Pick::new);

        boolean usual() { return world.isEmpty(); }

        /** 確認に「はい」と答えた形。 */
        Pick yes() { return new Pick(world, fresh, true); }

        /** もうコピーし終えて、続きから開くだけの形。 */
        Pick again() { return new Pick(world, false, false); }
    }

    /**
     * 中のワールドへ入る・出る。
     *
     * @param at 遊ぶモニターの左下のブロック（画面で遊ぶなら空）。使ってよいかは、サーバーが自分のワールドを見て決める
     */
    record Ask(boolean enter, Optional<BlockPos> at, Pick pick) implements CustomPacketPayload {
        static final Type<Ask> TYPE = named("ask");
        static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.composite(ByteBufCodecs.BOOL, Ask::enter, ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Ask::at, Pick.CODEC, Ask::pick, Ask::new);

        @Override public Type<Ask> type() { return TYPE; }
    }

    /** 開けるワールドの一覧をくれるよう頼む。 */
    record Look() implements CustomPacketPayload {
        static final Type<Look> TYPE = named("look");
        static final StreamCodec<RegistryFriendlyByteBuf, Look> CODEC = StreamCodec.unit(new Look());

        @Override public Type<Look> type() { return TYPE; }
    }

    /** {@link Look} の答え。 */
    record Worlds(List<Shelf.Row> rows) implements CustomPacketPayload {
        static final Type<Worlds> TYPE = named("worlds");
        static final StreamCodec<RegistryFriendlyByteBuf, Worlds> CODEC = StreamCodec.composite(Shelf.Row.CODEC.apply(ByteBufCodecs.list(Shelf.MOST)), Worlds::rows, Worlds::new);

        @Override public Type<Worlds> type() { return TYPE; }
    }

    /**
     * 入れるまでの知らせ。
     *
     * @param question 確認。サーバーはこの頼みを忘れるので、「はい」なら {@link Pick#yes} で頼み直す
     */
    record Say(String text, boolean question) implements CustomPacketPayload {
        static final Type<Say> TYPE = named("say");
        static final StreamCodec<RegistryFriendlyByteBuf, Say> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Say::text, ByteBufCodecs.BOOL, Say::question, Say::new);

        @Override public Type<Say> type() { return TYPE; }
    }

    /** 入れた。中の人の UUID と名前（サーバーが決める）。{@link Down} は、この後にだけ来る。 */
    record Named(UUID id, String name) implements CustomPacketPayload {
        static final Type<Named> TYPE = named("named");
        static final StreamCodec<RegistryFriendlyByteBuf, Named> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Named::id, ByteBufCodecs.stringUtf8(16), Named::name, Named::new);

        @Override public Type<Named> type() { return TYPE; }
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

    /** サンプルを持たない相手ともつながる（無ければ、画面がそう言う）。処理は両側とも Minecraft のスレッド。 */
    @SubscribeEvent
    static void onRegister(RegisterPayloadHandlersEvent event) {
        event.registrar("3").optional()
                .playToServer(Look.TYPE, Look.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) Visits.look(s); })
                .playToServer(Ask.TYPE, Ask.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) InnerWorld.ask(s, p.enter, p.at.orElse(null), p.pick); })
                .playToServer(Up.TYPE, Up.CODEC, (p, c) -> { if (c.player() instanceof ServerPlayer s) InnerWorld.up(s, p.bytes); })
                .playToClient(Down.TYPE, Down.CODEC, Tunnel::down)
                .playToClient(Shut.TYPE, Shut.CODEC, Tunnel::shut)
                .playToClient(Say.TYPE, Say.CODEC, Tunnel::say)
                .playToClient(Named.TYPE, Named.CODEC, Tunnel::entered)
                .playToClient(Worlds.TYPE, Worlds.CODEC, Tunnel::worlds);
    }

    private static void down(Down p, IPayloadContext c) { InnerClient.receive(p.bytes); }

    private static void shut(Shut p, IPayloadContext c) { InnerClient.shut(p.why); }

    private static void say(Say p, IPayloadContext c) { InnerClient.say(p.text, p.question); }

    private static void entered(Named p, IPayloadContext c) { InnerClient.entered(p.id, p.name); }

    private static void worlds(Worlds p, IPayloadContext c) { Chooser.worlds(p.rows); }

    /**
     * いつもの中のワールドでの、中のプレイヤーの名札。外のプレイヤーとは別の UUID と名前にする（同じ名前だと、1 人遊びのサーバーが持ち主と取り違える）。
     *
     * @param outer 外のプレイヤー
     */
    static GameProfile inner(GameProfile outer) {
        String name = "mc_" + outer.getName();
        return inner(outer, UUID.nameUUIDFromBytes((McWorld.NAMESPACE + ":" + outer.getId()).getBytes(StandardCharsets.UTF_8)), name.substring(0, Math.min(16, name.length())));
    }

    /** {@code id} と {@code name} の名札。見た目（スキン）は外のプレイヤーの物。 */
    static GameProfile inner(GameProfile outer, UUID id, String name) {
        GameProfile p = new GameProfile(id, name);
        p.getProperties().putAll(outer.getProperties());
        return p;
    }
}
