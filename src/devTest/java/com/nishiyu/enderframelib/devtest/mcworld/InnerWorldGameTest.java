package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Stream;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * 中のワールドのサーバーの側を、画面無しで確かめる。パケットは本物と同じく、外の接続の荷としてバイトで往復させる。中のワールドはサーバーに 1 つなので、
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
        /** 入れるまでの知らせと確認・ワールドの一覧（届くまで null）・中の人の名札（同じく null）。 */
        final List<Tunnel.Say> said = new ArrayList<>();
        @Nullable
        List<Shelf.Row> rows;
        Tunnel.@Nullable Named named;
        /** 外の接続に届いた、荷でないパケット。 */
        final List<Packet<?>> outside = new ArrayList<>();
        List<Packet<?>> inside = new ArrayList<>();
        Wire wire;
        boolean trusted;

        Someone(MinecraftServer server, ServerLevel level, String name, boolean trusted) {
            this.trusted = trusted;
            CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name), false);
            // 前の試験が途中で落ちて残した人がいると、この試験まで落ちる（どの試験も、初めに人を作る）
            InnerWorld.shut();
            ServerPlayer left = server.getPlayerList().getPlayer(cookie.gameProfile().getId());
            if (left != null) server.getPlayerList().remove(left);
            // 前の回の場所から始めると、そこに残った画面まで読み込んで、ほかの試験の「何も残っていない」を落とす
            for (String end : List.of(".dat", ".dat_old")) {
                try {
                    Files.deleteIfExists(server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(cookie.gameProfile().getId() + end));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            outer = new ServerPlayer(server, level, cookie.gameProfile(), cookie.clientInformation()) {
                @Override public boolean hasPermissions(int level) { return Someone.this.trusted; }
            };
            Connection c = new Connection(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel(c);
            ChannelAttributes.getOrCreateAdHocChannels(c).addAll(List.of(Tunnel.Down.TYPE.id(), Tunnel.Shut.TYPE.id(), Tunnel.Say.TYPE.id(), Tunnel.Named.TYPE.id(), Tunnel.Worlds.TYPE.id()));
            server.getPlayerList().placeNewPlayer(c, outer, cookie);
            read();
            outside.clear();
        }

        void ask(boolean enter) { ask(enter, null); }

        void ask(boolean enter, @Nullable BlockPos at) { ask(enter, at, Tunnel.Pick.USUAL); }

        /** ほかのワールドを開くよう頼む。 */
        void ask(Tunnel.Pick pick) {
            shut.clear();
            said.clear();
            inside.clear();
            named = null;
            ask(true, null, pick);
        }

        private void ask(boolean enter, @Nullable BlockPos at, Tunnel.Pick pick) {
            if (enter) wire = new Wire(PacketFlow.CLIENTBOUND, Tunnel.UP, outer.server.registryAccess(), ConnectionType.OTHER, outer.connection.getConnection());
            InnerWorld.ask(outer, enter, at, pick);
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
                } else if (o instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof Tunnel.Say s) {
                    said.add(s);
                } else if (o instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof Tunnel.Named n) {
                    named = n;
                } else if (o instanceof ClientboundCustomPayloadPacket c && c.payload() instanceof Tunnel.Worlds w) {
                    rows = w.rows();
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
        helper.assertTrue(a.last(ClientboundLoginPacket.class) != null && a.last(ClientboundLoginPacket.class).commonPlayerSpawnInfo().dimension() == Level.OVERWORLD, "no login packet");
        helper.assertFalse(server.getPlayerList().getPlayers().contains(me) || server.getPlayerList().getPlayer(me.getUUID()) != null, "the guest is on the server's player list");
        InnerWorld.ask(me, true, null, Tunnel.Pick.USUAL); // 中の中へは入れない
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
        ItemStack kept = new ItemStack(Items.EMERALD, 5); // 前の回に倒れた所の落とし物と、混ざらないように印を付ける
        kept.set(DataComponents.CUSTOM_NAME, Component.literal(UUID.randomUUID().toString()));
        a.inner().getInventory().setItem(3, kept.copy());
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

        TestTicks.stall(300); // 地形が遅れて届いても、何刻み目に届くかは変わらない（TestTicks）
        nest(under);
        helper.runAfterDelay(5, () -> {
            // 刻みの間に、互いの姿と、相手の変えたブロックが届く
            b.send(new ServerboundAcceptTeleportationPacket(b.last(ClientboundPlayerPositionPacket.class).getId()));
            ServerPlayer mine = a.inner(), other = b.inner();
            helper.assertTrue(b.inside.stream().anyMatch(p -> p instanceof ClientboundPlayerInfoUpdatePacket i && i.entries().stream().anyMatch(e -> e.profileId().equals(mine.getUUID()))), "b does not know a");
            helper.assertTrue(b.inside.stream().anyMatch(p -> p instanceof ClientboundAddEntityPacket e && e.getId() == mine.getId()), "b does not see a");
            helper.assertTrue(b.last(ClientboundLevelChunkWithLightPacket.class) != null, "no chunk reached b");
            helper.assertTrue(other.level().players().size() == 2, "both guests are not in the same world");
            helper.assertTrue(InnerWorld.level().getPoiManager().existsAtPosition(PoiTypes.BEE_NEST, under), "a nest of the land is not known to the world");
            InnerWorld.level().getPoiManager().remove(under);
            talk(helper, a, b);
            a.ask(false);

            // 全員が出ると、保存して次元を外す。入り直すと続きから
            helper.startSequence().thenExecuteAfter(2, () -> {
                helper.assertTrue(b.last(ClientboundPlayerInfoRemovePacket.class) != null && a.inner() == null, "b was not told that a left");
                b.ask(false);
            }).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")).thenExecute(() -> {
                a.ask(true);
                helper.assertTrue(a.inner().position().equals(left) && ItemStack.matches(a.inner().getInventory().getItem(3), kept), "the guest was not kept: " + left + " -> " + a.inner().position() + ", " + a.inner().getInventory().getItem(3));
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

    /**
     * 地形を作っている途中で抜けても、閉じるのにサーバーが止まらない。下ろすと決めた塊が、また要るようになって作られている所（作り終わるまで
     * 下ろせず、同じ列に並び直す）を作って、閉じさせる。閉じ切る前に入り直せることも見る。続けて、新しい所へ動き続けたまま、外のワールドごと終わるときの手順を呼ぶ。
     */
    @GameTest(template = "empty_floor", batch = "mcworld_hurry", timeoutTicks = 4_000)
    public static void leavingWhileTheLandGrowsDoesNotFreezeTheServer(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        Someone s = new Someone(server, helper.getLevel(), "hurry", true);
        watch(helper);
        s.ask(true);
        ChunkMap[] map = new ChunkMap[1];
        GenerationChunkHolder[] busy = new GenerationChunkHolder[1];
        long[] beat = new long[1], longest = new long[1];
        helper.startSequence().thenIdle(20).thenExecute(() -> {
            ServerChunkCache chunks = InnerWorld.level().getChunkSource();
            map[0] = chunks.chunkMap;
            busy[0] = map[0].acquireGeneration(s.inner().chunkPosition().toLong());
            map[0].releaseGeneration(busy[0]);
            s.ask(false);
            for (long until = System.nanoTime() + 20_000_000_000L; chunks.getLoadedChunksCount() > 0 && System.nanoTime() < until; ) {
                chunks.removeTicketsOnClosing();
                chunks.tick(() -> false, false); // 下ろすと決めて、列に並べるだけ
                while (chunks.pollTask()) { }
            }
            helper.assertTrue(chunks.getLoadedChunksCount() == 0 && map[0].hasWork(), "the chunks are not waiting to be unloaded: " + chunks.getLoadedChunksCount());
            busy[0].increaseGenerationRefCount();
        }).thenIdle(5).thenExecute(() -> {
            helper.assertTrue(InnerWorld.level() != null, "the inner world closed over a chunk that was still being made");
            s.ask(true); // 閉じ切る前に入り直すと、閉じるのをやめて続きから動く
            beat[0] = System.nanoTime();
        }).thenExecuteFor(5, () -> { // 人がいる間の刻みでも、作っている塊が下ろす列に並び直し続ける。試験のサーバーは休まないので、刻みの残り時間が何十秒も溜まっている
            longest[0] = Math.max(longest[0], System.nanoTime() - beat[0]);
            beat[0] = System.nanoTime();
        }).thenExecute(() -> {
            map[0].releaseGeneration(busy[0]);
            helper.assertTrue(longest[0] < 5_000_000_000L, "a tick waited for a chunk that was still being made: " + longest[0] / 1_000_000 + " ms");
        }).thenWaitUntil(() -> helper.assertTrue(s.inner() != null && InnerWorld.level().getChunkSource().chunkMap == map[0] && InnerWorld.level().isPositionEntityTicking(s.inner().blockPosition()),
                "a guest who came back while the world was closing stands in land that does not move")).thenExecute(() -> s.ask(false)).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")).thenExecute(() -> s.ask(true)).thenIdle(1).thenExecute(() -> {
            // 1 刻みの中で続けて動き、着いた先の地形を裏で作っている最中に終わらせる（刻みをまたぐと、作り終えてから次が始まる）
            for (int i = 0; i < 4; i++) {
                ServerPlayer p = s.inner();
                p.setInvulnerable(true);
                p.absMoveTo(p.getX() + 64, 150, p.getZ());
                p.connection.resetPosition();
                InnerWorld.level().getChunkSource().move(p);
                InnerWorld.level().owner().work(System.nanoTime() + 2_000_000);
            }
            helper.assertTrue(TestTicks.unfinished(server) != null, "no land is being made");
            nest(s.inner().blockPosition()).join(); // 登録が残ったまま閉じると、閉じた保存先を待って、次の刻みが始まらない
            InnerWorld.shut();
            helper.assertTrue(InnerWorld.level() == null && s.inner() == null, "the inner world was not closed with the outer one");
            server.getPlayerList().remove(s.outer);
        }).thenIdle(2).thenSucceed();
    }

    /** 地形を作るスレッドが、蜂の巣（Minecraft が場所を登録するブロック）を置いたことにする。 */
    private static CompletableFuture<Void> nest(BlockPos at) {
        InnerLevel level = InnerWorld.level();
        return CompletableFuture.runAsync(() -> level.onBlockStateChange(at, Blocks.AIR.defaultBlockState(), Blocks.BEE_NEST.defaultBlockState()), Util.backgroundExecutor());
    }

    /** サーバーが止まると、試験の時間切れも来ない。この試験の間に刻みが 40 秒進まなければ、止まっている所を出して終わらせる。 */
    private static void watch(GameTestHelper helper) {
        AtomicLong beat = new AtomicLong(System.nanoTime());
        helper.onEachTick(() -> beat.set(System.nanoTime()));
        Thread server = Thread.currentThread(), dog = new Thread(() -> {
            for (; !helper.testInfo.isDone(); LockSupport.parkNanos(200_000_000)) {
                if (System.nanoTime() - beat.get() < 40_000_000_000L) continue;
                LoggerFactory.getLogger("mcworld").error("the server froze at {}", String.join("\n  ", Stream.of(server.getStackTrace()).map(Object::toString).toList()));
                Runtime.getRuntime().halt(1);
            }
        }, "mcworld-watch");
        dog.setDaemon(true);
        dog.start();
    }
}
