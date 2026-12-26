package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.jetbrains.annotations.Nullable;

/**
 * 中の世界のサーバーの側を、画面無しで確かめる。パケットは本物と同じく、外の接続の荷としてバイトで往復させる。中の世界はサーバーに 1 つなので、
 * 1 つの試験の中で順に見る。
 */
@GameTestHolder(McWorld.OWNER)
@PrefixGameTestTemplate(false)
public final class InnerWorldGameTest {
    private InnerWorldGameTest() {}

    /** 外のプレイヤーと、その人の画面の代わり。 */
    static final class Someone {
        final ServerPlayer outer;
        final EmbeddedChannel channel;
        final List<String> shut = new ArrayList<>();
        /** 外の接続に届いた、荷でないパケット。 */
        final List<Packet<?>> outside = new ArrayList<>();
        List<Packet<?>> inside = new ArrayList<>();
        Wire wire;
        boolean trusted;

        Someone(MinecraftServer server, ServerLevel level, String name, boolean trusted) {
            this.trusted = trusted;
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name), false);
            outer = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation()) {
                @Override public boolean hasPermissions(int level) { return Someone.this.trusted; }
            };
            Connection c = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(c);
            ChannelAttributes.getOrCreateAdHocChannels(c).addAll(List.of(Tunnel.Down.TYPE.id(), Tunnel.Shut.TYPE.id()));
            server.getPlayerList().placeNewPlayer(c, outer, cookie);
            read();
            outside.clear();
        }

        void ask(boolean enter) { ask(enter, null); }

        void ask(boolean enter, @Nullable BlockPos at) {
            if (enter) wire = new Wire(PacketFlow.CLIENTBOUND, Tunnel.UP, outer.server.registryAccess(), ConnectionType.OTHER, outer.connection.getConnection());
            InnerWorld.ask(outer, enter, at);
            read();
        }

        void send(Packet<?>... packets) {
            for (Packet<?> p : packets) wire.send(p);
            wire.drain(b -> InnerWorld.up(outer, b));
            read();
        }

        /** 外の接続に届いた物を仕分ける。 */
        void read() {
            channel.flushOutbound();
            for (Object o; (o = channel.readOutbound()) != null; ) {
                if (o instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof Tunnel.Down d) {
                    wire.receive(d.bytes());
                    for (Packet<?> p; (p = wire.next()) != null; ) inside.add(p);
                } else if (o instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof Tunnel.Shut s) {
                    shut.add(s.why());
                } else if (o instanceof Packet<?> p) {
                    outside.add(p);
                }
            }
        }

        ServerPlayer inner() { return InnerWorld.player(outer.getUUID()); }

        /** 中のチャットに届いた、{@code part} を含む人の言葉の数。 */
        long heard(String part) {
            read();
            return inside.stream().filter(p -> p instanceof ClientboundSystemChatPacket c && c.content().getContents() instanceof TranslatableContents t && t.getKey().equals("chat.type.text") && c.content().getString().contains(part)).count();
        }

        <T> T last(Class<T> type) {
            read();
            for (int i = inside.size() - 1; i >= 0; i--) if (type.isInstance(inside.get(i))) return type.cast(inside.get(i));
            return null;
        }
    }

    /** チャットは、検査を通った物だけが、中にいる人へ届く。命令は実行しない（外へ漏れないことは、最後の {@code leaked} が見る）。 */
    private static void talk(GameTestHelper helper, Someone a, Someone b) {
        a.send(say("  hello  "));
        helper.assertTrue(a.heard("hello") == 1 && b.heard("hello") == 1, "the chat did not reach both guests: " + a.heard("hello") + ", " + b.heard("hello"));
        a.send(say("\u00a7cred"), say("line\nbreak"), say("   "));
        helper.assertTrue(b.heard("") == 1, "a chat with characters the game refuses was delivered: " + b.heard(""));
        for (int i = 0; i < 40; i++) a.send(say("spam" + i));
        helper.assertTrue(b.heard("spam") > 0 && b.heard("spam") <= 5, "the chat is not limited: " + b.heard("spam"));
        ServerLevel outside = helper.getLevel();
        long time = outside.getDayTime();
        b.send(new ServerboundChatCommandPacket("time set 12345"), new ServerboundChatCommandPacket("say leaked"));
        helper.assertTrue(outside.getDayTime() == time && b.last(ClientboundSystemChatPacket.class).content().getString().contains("命令は使えません"), "a command ran from the inner world");
    }

    private static ServerboundChatPacket say(String text) { return new ServerboundChatPacket(text, Instant.EPOCH, 0, null, new LastSeenMessages.Update(0, new BitSet())); }

    @GameTest(template = "empty_floor", batch = "mcworld_inner", timeoutTicks = 4_000)
    public static void aGuestDigsPlacesLeavesAndComesBack(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Someone a = new Someone(server, helper.getLevel(), "inner-a", true), b = new Someone(server, helper.getLevel(), "inner-b", true), c = new Someone(server, helper.getLevel(), "inner-c", false);
        for (Someone s : List.of(a, b)) {
            s.read();
            s.outside.clear();
        }

        c.ask(true);
        helper.assertTrue(InnerWorld.level() == null && c.shut.size() == 1, "a player without permission opened the inner world: " + c.shut);

        a.ask(true);
        ServerPlayer me = a.inner();
        helper.assertTrue(me != null && me.level() == InnerWorld.level() && me.level() != helper.getLevel(), "the guest is not in the inner world: " + a.shut);
        helper.assertTrue(a.last(ClientboundLoginPacket.class) != null && a.last(ClientboundLoginPacket.class).commonPlayerSpawnInfo().dimension() == InnerWorld.KEY, "no login packet");
        helper.assertFalse(server.getPlayerList().getPlayers().contains(me) || server.getPlayerList().getPlayer(me.getUUID()) != null, "the guest is on the server's player list");
        InnerWorld.ask(me, true, null); // 中の中へは入れない
        helper.assertTrue(InnerWorld.player(me.getUUID()) == null, "a guest entered from inside");
        b.ask(true);
        a.send(new ServerboundAcceptTeleportationPacket(a.last(ClientboundPlayerPositionPacket.class).getId()));

        // 掘る・置く。届かない所と、持っていない物は、本物の検査が断る
        InnerWorld.level().owner().guard(() -> me.setGameMode(GameType.CREATIVE));
        BlockPos under = me.blockPosition().below(), far = under.offset(0, 0, 40);
        InnerWorld.level().setBlockAndUpdate(under, Blocks.STONE.defaultBlockState());
        a.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, under, Direction.UP, 1));
        helper.assertTrue(InnerWorld.level().getBlockState(under).isAir(), "the block was not dug");
        InnerWorld.level().setBlockAndUpdate(far, Blocks.STONE.defaultBlockState());
        a.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, far, Direction.UP, 2));
        helper.assertTrue(InnerWorld.level().getBlockState(far).is(Blocks.STONE), "a block 40 away was dug");
        InnerWorld.level().setBlockAndUpdate(under, Blocks.STONE.defaultBlockState());
        InnerWorld.level().owner().guard(() -> me.setGameMode(GameType.SURVIVAL));
        me.getInventory().setItem(me.getInventory().selected, new ItemStack(Items.TORCH, 2));
        InnerWorld.level().setBlockAndUpdate(under.above(), Blocks.AIR.defaultBlockState());
        a.send(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(under).add(0, 0.5, 0), Direction.UP, under, false), 3));
        helper.assertTrue(InnerWorld.level().getBlockState(under.above()).is(Blocks.TORCH) && me.getMainHandItem().getCount() == 1, "the torch was not placed: " + me.getMainHandItem());
        InnerWorld.level().owner().guard(me::kill);
        a.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        helper.assertTrue(a.inner() != me && a.inner().isAlive() && a.inner().level() == InnerWorld.level(), "the guest did not come back to life inside");
        helper.assertFalse(server.getPlayerList().getPlayers().contains(a.inner()) || server.getPlayerList().getPlayer(a.inner().getUUID()) != null, "the revived guest is on the server's player list");
        a.inner().getInventory().setItem(3, new ItemStack(Items.EMERALD, 5));
        Vec3 left = a.inner().position();

        // 読めない荷と、大きすぎる長さを送った人だけが出される
        for (byte[] bad : List.of(new byte[] {0, 0, 0, 3, 127, 127, 127}, new byte[] {127, 0, 0, 0, 1}, new byte[] {-1, -1, -1, -1, 1})) {
            b.shut.clear();
            InnerWorld.up(b.outer, bad);
            b.read();
            helper.assertTrue(b.inner() == null && b.shut.size() == 1 && a.inner() != null && !b.outer.hasDisconnected(), "garbage did not remove only its sender: " + Arrays.toString(bad));
            b.ask(true);
            helper.assertTrue(b.inner() != null, "the sender cannot come back: " + b.shut);
        }

        helper.runAfterDelay(5, () -> {
            // 刻みの間に、互いの姿と、相手の変えたブロックが届く
            b.send(new ServerboundAcceptTeleportationPacket(b.last(ClientboundPlayerPositionPacket.class).getId()));
            ServerPlayer mine = a.inner(), other = b.inner();
            helper.assertTrue(b.inside.stream().anyMatch(p -> p instanceof ClientboundPlayerInfoUpdatePacket i && i.entries().stream().anyMatch(e -> e.profileId().equals(mine.getUUID()))), "b does not know a");
            helper.assertTrue(b.inside.stream().anyMatch(p -> p instanceof ClientboundAddEntityPacket e && e.getId() == mine.getId()), "b does not see a");
            helper.assertTrue(b.last(ClientboundLevelChunkWithLightPacket.class) != null, "no chunk reached b");
            helper.assertTrue(other.level().players().size() == 2, "both guests are not in the same world");
            talk(helper, a, b);
            a.ask(false);

            // 全員が出ると、保存して次元を外す。入り直すと続きから
            helper.startSequence().thenExecuteAfter(2, () -> {
                helper.assertTrue(b.last(ClientboundPlayerInfoRemovePacket.class) != null && a.inner() == null, "b was not told that a left");
                b.ask(false);
            }).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")).thenExecute(() -> {
                helper.assertTrue(server.getLevel(InnerWorld.KEY) == null, "the dimension is still registered");
                a.ask(true);
                helper.assertTrue(a.inner().position().equals(left) && a.inner().getInventory().getItem(3).is(Items.EMERALD) && a.inner().getInventory().getItem(3).getCount() == 5, "the guest was not kept: " + a.inner().position());
                helper.assertTrue(InnerWorld.level().getBlockState(under.above()).is(Blocks.TORCH), "the torch was not kept");
                a.shut.clear();
                a.trusted = false; // 権限を取り上げると、次の刻みで出される
            }).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "a player without permission stays in the inner world")).thenExecute(() -> {
                for (Someone s : List.of(a, b, c)) {
                    s.read();
                    List<Packet<?>> leaked = s.outside.stream().filter(p -> p instanceof ClientboundSystemChatPacket || p instanceof ClientboundPlayerCombatKillPacket || p instanceof ClientboundRespawnPacket
                            || p instanceof ClientboundPlayerInfoUpdatePacket i && i.entries().stream().anyMatch(e -> e.profileId().equals(Tunnel.inner(a.outer.getGameProfile()).getId()))).toList();
                    helper.assertTrue(leaked.isEmpty() && s.outer.level().dimension() == Level.OVERWORLD, "something leaked to " + s.outer.getScoreboardName() + ": "
                            + leaked.stream().map(p -> p instanceof ClientboundSystemChatPacket said ? said.content().getString() : p.type().toString()).toList());
                    server.getPlayerList().remove(s.outer);
                }
                helper.assertTrue(a.shut.size() == 1, "a was not told why: " + a.shut);
            }).thenSucceed();
        });
    }
}
