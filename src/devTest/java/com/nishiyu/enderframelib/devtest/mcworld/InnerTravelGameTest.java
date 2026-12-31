package com.nishiyu.enderframelib.devtest.mcworld;

import com.nishiyu.enderframelib.devtest.mcworld.InnerWorldGameTest.Someone;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.dimension.end.EndDragonFight;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** 中のワールドの 3 つの次元の行き来と、外の次元に何も起きないこと。中のワールドはサーバーに 1 つなので、試験ごとに組（batch）を分けて順に回す。 */
@GameTestHolder(McWorld.OWNER)
@PrefixGameTestTemplate(false)
public final class InnerTravelGameTest {
    private InnerTravelGameTest() {}

    // ------------------------------------------------------------------ 台

    private static void enter(GameTestHelper helper, Someone s, boolean home) {
        s.shut.clear();
        s.inside.clear();
        s.ask(true);
        helper.assertTrue(s.inner() != null, "could not enter: " + s.shut);
        settle(s);
        s.inner().setInvulnerable(true);
        run(() -> s.inner().setGameMode(GameType.SURVIVAL));
        InnerWorld.level().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        if (where(s) != Level.OVERWORLD && home) run(() -> s.inner().changeDimension(to(InnerWorld.level(), s.inner()))); // 前の回が、途中で終わっていた
        s.inner().setPortalCooldown(0); // ポータルを出てすぐに終わっていると、ポータルの中に立つ間ずっと通れない
        settle(s);
    }

    private static DimensionTransition to(ServerLevel level, ServerPlayer p) { return new DimensionTransition(level, p, DimensionTransition.DO_NOTHING); }

    private static void run(Runnable task) { InnerWorld.level().owner().guard(task); }

    /** 届いた瞬間移動を全て認める（認めるまで、サーバーは人の動きを捨てる）。 */
    private static void settle(Someone s) {
        s.read();
        for (var p : List.copyOf(s.inside)) if (p instanceof ClientboundPlayerPositionPacket t) s.send(new ServerboundAcceptTeleportationPacket(t.getId()));
        s.inside.removeIf(ClientboundPlayerPositionPacket.class::isInstance);
    }

    private static void go(Someone s, double x, double y, double z) {
        run(() -> s.inner().connection.teleport(x, y, z, 0, 0));
        settle(s);
    }

    /** その場で足踏みする（ポータルに触れたかは、動きが届くたびに調べられる）。 */
    private static void step(Someone s) {
        if (s.inner() == null) throw new GameTestAssertException("the guest was put out: " + s.shut);
        settle(s);
        Vec3 at = s.inner().position();
        s.send(new ServerboundMovePlayerPacket.Pos(at.x, at.y, at.z, true));
    }

    private static ResourceKey<Level> where(Someone s) { return s.inner().level().dimension(); }

    private static void inside(GameTestHelper helper, Someone s, ResourceKey<Level> name) {
        helper.assertTrue(s.inner() != null && s.inner().level() instanceof InnerLevel && where(s) == name, "not in the inner " + name.location() + ": " + (s.inner() == null ? s.shut : where(s).location()));
        ClientboundRespawnPacket told = s.last(ClientboundRespawnPacket.class);
        helper.assertTrue(told != null && told.commonPlayerSpawnInfo().dimension() == name, "the client was not told about " + name.location());
    }

    /** 4×5 のポータルを、火をつけて開く。{@code at} はポータルの中の左下。 */
    private static void portal(InnerLevel level, BlockPos at) {
        run(() -> {
            for (int x = -3; x <= 4; x++) for (int z = -3; z <= 3; z++) for (int y = -1; y <= 4; y++) level.setBlockAndUpdate(at.offset(x, y, z), (y < 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
            for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++) if (x < 0 || x > 1 || y < 0 || y > 2) level.setBlockAndUpdate(at.offset(x, y, 0), Blocks.OBSIDIAN.defaultBlockState());
            level.setBlockAndUpdate(at, Blocks.FIRE.defaultBlockState());
        });
    }

    private static final List<ResourceKey<Level>> FAR = List.of(Level.NETHER, Level.END);

    /** 外のネザーとエンドの、全てのファイルの中身。襲撃の番号（{@code raids*.dat}）は、誰もいなくても Minecraft が 200 刻みごとに書き替えるので除く。 */
    private static Map<String, String> files(MinecraftServer server) {
        server.saveEverything(true, true, true);
        return files(server.getWorldPath(LevelResource.ROOT));
    }

    /** @param root 外のワールドのフォルダー */
    static Map<String, String> files(Path root) {
        Map<String, String> out = new TreeMap<>();
        for (String folder : List.of("DIM-1", "DIM1")) {
            if (!Files.isDirectory(root.resolve(folder))) continue;
            try (Stream<Path> all = Files.walk(root.resolve(folder))) {
                for (Path p : all.filter(Files::isRegularFile).filter(p -> !p.getFileName().toString().startsWith("raids")).toList()) {
                    out.put(root.relativize(p).toString(), Files.size(p) + ":" + HexFormat.of().toHexDigits(Arrays.hashCode(Files.readAllBytes(p))));
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return out;
    }

    private static List<Integer> loaded(MinecraftServer server) { return FAR.stream().map(server::getLevel).map(l -> l.getChunkSource().getLoadedChunksCount()).toList(); }

    private static void closed(GameTestHelper helper) { helper.assertTrue(InnerWorld.level() == null, "the inner world is still open"); }

    private static void end(Someone... all) { for (Someone s : all) s.outer.server.getPlayerList().remove(s.outer); }

    // ------------------------------------------------------------------ ネザー

    /**
     * ポータルでネザーへ行き、戻ると元のポータルに出る。外のネザーとエンドは、塊もファイルも変わらない。外の人が同じ時に外のネザーの同じ所にいても、互いに見えず、
     * 出て入り直すと、中のネザーの続きから始まる。
     */
    @GameTest(template = "empty_floor", batch = "mcworld_nether", timeoutTicks = 40_000)
    public static void aPortalLeadsToTheInnerNetherAndBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Someone a = new Someone(server, level, "travel-a", true), b = new Someone(server, level, "travel-b", true);
        BlockPos home = helper.absolutePos(new BlockPos(2, 1, 2));
        b.outer.teleportTo(level, home.getX(), home.getY(), home.getZ(), 0, 0); // 前の回は、外のネザーで終わっている
        Map<String, String> before = files(server);
        List<Integer> chunks = loaded(server);
        enter(helper, a, true);
        // いつも同じ所に建てる。ほかにポータルの無い所で、向こう側も真ん中に建つようにすると、戻る先は必ずこのポータルになる
        BlockPos gate = new BlockPos(3000, 120, 3000);
        portal(InnerWorld.level(), gate);
        run(() -> { if (InnerWorld.level().owner().levels().get(Level.NETHER).getBlockState(new BlockPos(375, 120, 375)).getBlock() != Blocks.NETHER_PORTAL) floor(InnerWorld.level().owner().levels().get(Level.NETHER), new BlockPos(375, 120, 375)); });
        helper.assertTrue(InnerWorld.level().getBlockState(gate).is(Blocks.NETHER_PORTAL), "the portal did not open: " + InnerWorld.level().getBlockState(gate));
        go(a, gate.getX() + 1, gate.getY(), gate.getZ() + 0.5);
        Vec3[] there = new Vec3[1];
        helper.startSequence().thenWaitUntil(() -> {
            step(a);
            helper.assertTrue(where(a) == Level.NETHER, "still in " + where(a).location());
        }).thenExecute(() -> {
            inside(helper, a, Level.NETHER);
            settle(a);
            there[0] = a.inner().position();
            helper.assertTrue(a.inner().level().getBlockState(a.inner().blockPosition()).is(Blocks.NETHER_PORTAL), "no portal at the other side: " + there[0]);
            helper.assertTrue(server.getLevel(Level.NETHER) != a.inner().level() && server.getLevel(Level.NETHER).players().isEmpty(), "the guest is in the outer nether");
            helper.assertTrue(loaded(server).equals(chunks), "the outer dimensions were loaded: " + chunks + " -> " + loaded(server));
            // 外の人が、外のネザーの同じ所に立つ
            b.outer.teleportTo(server.getLevel(Level.NETHER), there[0].x, there[0].y, there[0].z, 0, 0);
            go(a, there[0].x, there[0].y, there[0].z + 3);
            a.read();
            b.read();
            b.outside.clear();
        }).thenIdle(30).thenExecute(() -> {
            a.read();
            b.read();
            helper.assertTrue(a.inside.stream().noneMatch(p -> p instanceof ClientboundAddEntityPacket e && e.getUUID().equals(b.outer.getUUID())), "a sees the player of the outer nether");
            helper.assertTrue(b.outside.stream().noneMatch(p -> p instanceof ClientboundAddEntityPacket e && e.getUUID().equals(a.inner().getUUID())), "the player of the outer nether sees a");
            helper.assertTrue(server.getLevel(Level.NETHER).players().equals(List.of(b.outer)) && a.inner().level().players().equals(List.of(a.inner())), "the two nethers share their players");
            go(a, there[0].x, there[0].y, there[0].z);
        }).thenWaitUntil(() -> {
            step(a);
            helper.assertTrue(where(a) == Level.OVERWORLD, "still in " + where(a).location());
        }).thenExecute(() -> {
            inside(helper, a, Level.OVERWORLD);
            settle(a);
            helper.assertTrue(a.inner().position().closerThan(Vec3.atBottomCenterOf(gate), 3) && a.inner().level().getBlockState(a.inner().blockPosition()).is(Blocks.NETHER_PORTAL), "came out at another portal: " + a.inner().position() + ", not " + gate);
            // 中のネザーにいるまま出て、入り直す
            run(() -> a.inner().teleportTo(InnerWorld.level().owner().levels().get(Level.NETHER), there[0].x, there[0].y, there[0].z + 3, 0, 0));
            inside(helper, a, Level.NETHER);
            a.ask(false);
            helper.assertTrue(b.outer.level() == server.getLevel(Level.NETHER) && b.shut.isEmpty(), "the player of the outer nether was moved");
        }).thenWaitUntil(() -> closed(helper)).thenExecute(() -> {
            enter(helper, a, false);
            helper.assertTrue(a.inner().level() instanceof InnerLevel && where(a) == Level.NETHER && a.last(ClientboundLoginPacket.class).commonPlayerSpawnInfo().dimension() == Level.NETHER
                    && a.inner().position().closerThan(there[0].add(0, 0, 3), 1.5), "the guest did not come back to the inner nether: " + where(a).location() + " " + a.inner().position());
            helper.assertTrue(server.getLevel(Level.NETHER).players().equals(List.of(b.outer)), "the outer nether has another player");
            run(() -> a.inner().teleportTo(InnerWorld.level(), gate.getX(), gate.getY(), gate.getZ() + 2, 0, 0));
            a.ask(false);
            end(b);
        }).thenWaitUntil(() -> closed(helper)).thenExecute(() -> {
            // b が外のネザーで塊を作ったので、ファイルは、b が行く前のものと比べられる分（中のポータルがあるはずの塊）だけを見る
            helper.assertTrue(server.getLevel(Level.NETHER).getBlockState(BlockPos.containing(there[0])).getBlock() != Blocks.NETHER_PORTAL, "a portal was built in the outer nether");
            helper.assertTrue(before.keySet().stream().filter(k -> k.startsWith("DIM1")).allMatch(k -> before.get(k).equals(files(server).get(k))), "the outer end changed");
            end(a);
        }).thenSucceed();
    }

    // ------------------------------------------------------------------ エンド

    /** エンドのポータルで竜に会い、倒して出口から戻る。出て入り直しても、竜は倒れたまま。外の {@code level.dat} の竜と、外のネザーとエンドのファイルは変わらない。 */
    @GameTest(template = "empty_floor", batch = "mcworld_end", timeoutTicks = 60_000)
    public static void theDragonOfTheInnerEndIsSlainAndTheExitLeadsHome(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Someone a = new Someone(server, level, "travel-e", true), b = new Someone(server, level, "travel-w", true);
        Map<String, String> before = files(server);
        var fight = server.getWorldData().endDragonFightData();
        enter(helper, a, true);
        enter(helper, b, true); // 竜と戦う間、中のオーバーワールドにいる
        // 前の回に倒した竜を、また出す（開いた出口があると、もう倒したワールドだと決められる）。出口の場所を決めておかないと、前の回の塔の上に、また塔が建つ
        InnerLevel end = InnerWorld.level().owner().levels().get(Level.END);
        run(() -> { for (BlockPos p : BlockPos.betweenClosed(-4, EXIT.getY() - 1, -4, 4, 140, 4)) if (!end.getBlockState(p).isAir()) end.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()); });
        end.setDragonFight(new EndDragonFight(end, end.getSeed(), new EndDragonFight.Data(false, false, false, false, Optional.empty(), Optional.of(EXIT), Optional.empty())));
        BlockPos hole = new BlockPos(a.inner().getBlockX(), 130, a.inner().getBlockZ());
        run(() -> InnerWorld.level().setBlockAndUpdate(hole, Blocks.END_PORTAL.defaultBlockState()));
        go(a, hole.getX() + 0.5, hole.getY() + 0.2, hole.getZ() + 0.5);
        helper.startSequence().thenWaitUntil(() -> {
            step(a);
            helper.assertTrue(where(a) == Level.END, "still in " + where(a).location());
        }).thenExecute(() -> {
            inside(helper, a, Level.END);
            settle(a);
            helper.assertTrue(a.inner().level().getBlockState(ServerLevel.END_SPAWN_POINT.below(2)).is(Blocks.OBSIDIAN) && a.inner().position().closerThan(Vec3.atBottomCenterOf(ServerLevel.END_SPAWN_POINT), 3),
                    "not on the platform: " + a.inner().position());
        }).thenWaitUntil(() -> {
            settle(a);
            helper.assertTrue(!end.getDragons().isEmpty(), "no dragon");
        }).thenExecute(() -> run(() -> {
            EnderDragon dragon = end.getDragons().getFirst();
            helper.assertTrue(a.last(ClientboundBossEventPacket.class) != null, "the bar of the dragon is not shown");
            dragon.kill();
        })).thenWaitUntil(() -> {
            settle(a);
            run(() -> { for (EnderDragon d : List.copyOf(end.getDragons())) if (d.getHealth() > 0) d.hurt(end.damageSources().playerAttack(a.inner()), 10_000); });
            helper.assertTrue(exit(end) != null, "the exit is closed; dragons " + end.getDragons().size());
            // ここでは竜がすぐに消えるので、着いたときのクールダウンが残っていることがある。残ったままポータルに立ち続けると、本物でも通れない
            helper.assertFalse(a.inner().isOnPortalCooldown(), "the cooldown of the portal does not end");
        }).thenExecute(() -> {
            BlockPos at = exit(end);
            a.inside.removeIf(ClientboundRespawnPacket.class::isInstance);
            go(a, at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5);
        }).thenWaitUntil(() -> {
            step(a);
            helper.assertTrue(a.inside.stream().anyMatch(p -> p instanceof ClientboundGameEventPacket e && e.getEvent() == ClientboundGameEventPacket.WIN_GAME) || where(a) == Level.OVERWORLD, "nothing happened at the exit; cooldown " + a.inner().getPortalCooldown());
        }).thenExecute(() -> {
            if (where(a) != Level.OVERWORLD) a.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN)); // 終わりの画面を閉じた
            inside(helper, a, Level.OVERWORLD);
            helper.assertTrue(a.inner().isAlive() && !server.getPlayerList().getPlayers().contains(a.inner()), "the guest is not back");
            helper.assertTrue(where(b) == Level.OVERWORLD && InnerWorld.level().players().containsAll(List.of(a.inner(), b.inner())), "the other guest is not there");
            b.ask(false);
            a.ask(false);
        }).thenWaitUntil(() -> closed(helper)).thenExecute(() -> {
            enter(helper, a, true);
            var kept = InnerWorld.level().data().endDragonFightData();
            helper.assertTrue(kept.dragonKilled() && kept.previouslyKilled(), "the slain dragon was forgotten: " + kept);
            a.ask(false);
        }).thenWaitUntil(() -> closed(helper)).thenExecute(() -> {
            helper.assertTrue(server.getWorldData().endDragonFightData().equals(fight), "the dragon of the outer world changed: " + fight + " -> " + server.getWorldData().endDragonFightData());
            Map<String, String> after = files(server);
            helper.assertTrue(after.equals(before), "files of the outer nether or end changed: " + changed(before, after));
            end(a, b);
        }).thenSucceed();
    }

    static List<String> changed(Map<String, String> before, Map<String, String> after) {
        return Stream.concat(before.keySet().stream(), after.keySet().stream()).distinct().filter(k -> !Objects.equals(before.get(k), after.get(k))).toList();
    }

    /** 竜の出口を建てる所。 */
    private static final BlockPos EXIT = new BlockPos(0, 64, 0);

    /** 開いた出口の、ポータルのブロック（無ければ null）。 */
    private static BlockPos exit(InnerLevel end) {
        for (BlockPos p : BlockPos.betweenClosed(-3, 30, -3, 3, 100, 3)) if (end.getBlockState(p).is(Blocks.END_PORTAL)) return p.immutable();
        return null;
    }

    // ------------------------------------------------------------------ 復活

    /** 寝床とリスポーンアンカーで、その次元に復活する。どちらも無くなると、中の初めの場所に戻る。 */
    @GameTest(template = "empty_floor", batch = "mcworld_respawn", timeoutTicks = 20_000)
    public static void aBedAndAnAnchorBringTheGuestBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Someone a = new Someone(server, level, "travel-r", true);
        enter(helper, a, true);
        InnerLevel over = InnerWorld.level(), nether = over.owner().levels().get(Level.NETHER);
        BlockPos bed = new BlockPos(over.getSharedSpawnPos().getX() + 200, 140, over.getSharedSpawnPos().getZ()), anchor = new BlockPos(40, 100, 40);
        run(() -> {
            floor(over, bed);
            BlockState b = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
            over.setBlock(bed, b.setValue(BedBlock.PART, BedPart.FOOT), 2);
            over.setBlock(bed.north(), b.setValue(BedBlock.PART, BedPart.HEAD), 2);
            floor(nether, anchor);
            nether.setBlockAndUpdate(anchor, Blocks.RESPAWN_ANCHOR.defaultBlockState());
            a.inner().teleportTo(over, bed.getX() + 0.5, bed.getY(), bed.getZ() + 1.5, 0, 0);
            over.setDayTime(6000);
        });
        settle(a);
        a.send(use(bed)); // 昼でも、触れば復活する所になる
        helper.assertTrue(bed.north().equals(a.inner().getRespawnPosition()) && a.inner().getRespawnDimension() == Level.OVERWORLD, "the bed was not remembered: " + a.inner().getRespawnPosition());
        die(helper, a);
        inside(helper, a, Level.OVERWORLD);
        helper.assertTrue(a.inner().position().closerThan(Vec3.atCenterOf(bed), 4), "did not wake up at the bed: " + a.inner().position());

        run(() -> {
            a.inner().teleportTo(nether, anchor.getX() + 0.5, anchor.getY(), anchor.getZ() + 1.5, 0, 0);
            a.inner().getInventory().setItem(a.inner().getInventory().selected, new ItemStack(Items.GLOWSTONE, 1));
        });
        settle(a);
        a.send(use(anchor));
        helper.assertTrue(nether.getBlockState(anchor).getValue(RespawnAnchorBlock.CHARGE) == 1, "the anchor was not charged");
        a.send(use(anchor));
        helper.assertTrue(anchor.equals(a.inner().getRespawnPosition()) && a.inner().getRespawnDimension() == Level.NETHER, "the anchor was not remembered: " + a.inner().getRespawnPosition());
        run(() -> a.inner().teleportTo(over, bed.getX() + 0.5, bed.getY(), bed.getZ() + 1.5, 0, 0));
        settle(a);
        die(helper, a);
        inside(helper, a, Level.NETHER);
        helper.assertTrue(a.inner().position().closerThan(Vec3.atCenterOf(anchor), 4) && nether.getBlockState(anchor).getValue(RespawnAnchorBlock.CHARGE) == 0, "did not wake up at the anchor: " + a.inner().position());
        die(helper, a); // 力の尽きたアンカー
        inside(helper, a, Level.OVERWORLD);
        helper.assertTrue(a.inner().level() == over && a.inner().position().closerThan(Vec3.atCenterOf(over.getSharedSpawnPos()), 120), "did not wake up at the first place: " + a.inner().position());
        helper.assertTrue(server.getLevel(Level.NETHER).getBlockState(anchor).getBlock() != Blocks.RESPAWN_ANCHOR, "the anchor is in the outer nether");
        a.ask(false);
        helper.startSequence().thenWaitUntil(() -> closed(helper)).thenExecute(() -> end(a)).thenSucceed();
    }

    private static void floor(InnerLevel level, BlockPos at) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) for (int y = -1; y <= 3; y++) level.setBlockAndUpdate(at.offset(x, y, z), (y < 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState());
    }

    private static ServerboundUseItemOnPacket use(BlockPos on) { return new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on), Direction.SOUTH, on, false), 1); }

    private static void die(GameTestHelper helper, Someone s) {
        ServerPlayer was = s.inner();
        s.inside.removeIf(ClientboundRespawnPacket.class::isInstance);
        run(was::kill);
        s.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
        helper.assertTrue(s.inner() != was && s.inner().isAlive(), "the guest did not come back to life");
        s.inner().setInvulnerable(true);
        settle(s);
    }

    // ------------------------------------------------------------------ 前の版の続き

    /** 次元が 1 つで {@code mcworld:inner} という名前だった頃の人の記録は、オーバーワールドの続きになる。 */
    @GameTest(template = "empty_floor", batch = "mcworld_old", timeoutTicks = 8_000)
    public static void aGuestOfTheOldInnerWorldGoesOn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Someone a = new Someone(server, level, "travel-o", true);
        enter(helper, a, true);
        BlockPos home = a.inner().blockPosition().offset(5, 0, 5);
        run(() -> {
            a.inner().teleportTo(InnerWorld.level(), home.getX(), 150, home.getZ(), 0, 0);
            a.inner().setRespawnPosition(Level.OVERWORLD, home, 0, true, false);
            a.inner().setLastDeathLocation(Optional.of(GlobalPos.of(Level.OVERWORLD, home)));
        });
        Path file = InnerWorld.folder(server).resolve("playerdata").resolve(a.inner().getStringUUID() + ".dat");
        a.ask(false);
        helper.startSequence().thenWaitUntil(() -> closed(helper)).thenExecute(() -> {
            try {
                CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
                String old = OldName.NAME.toString();
                helper.assertTrue(tag.getString("Dimension").equals("minecraft:overworld") && tag.getString("SpawnDimension").equals("minecraft:overworld"), "another shape of the file: " + tag.getString("Dimension"));
                tag.putString("Dimension", old);
                tag.putString("SpawnDimension", old);
                tag.getCompound("LastDeathLocation").putString("dimension", old);
                NbtIo.writeCompressed(tag, file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            enter(helper, a, true);
            helper.assertTrue(a.inner().level() == InnerWorld.level() && a.inner().getBlockX() == home.getX() && a.inner().getRespawnDimension() == Level.OVERWORLD && home.equals(a.inner().getRespawnPosition())
                    && a.inner().getLastDeathLocation().orElseThrow().dimension() == Level.OVERWORLD, "the old guest lost something: " + a.inner().getRespawnDimension().location() + ", " + a.inner().getLastDeathLocation());
            a.ask(false);
        }).thenWaitUntil(() -> closed(helper)).thenExecute(() -> end(a)).thenSucceed();
    }

    // ------------------------------------------------------------------ 外との境

    /** 外と中は、名前が同じ次元を持つ。ポータルでない移り方・MOD のアイテムと荷・命令・外の表のどこからも、混ざらない。 */
    @GameTest(template = "empty_floor", batch = "mcworld_bounds", timeoutTicks = 8_000)
    public static void theTwoWorldsDoNotMix(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Map<ResourceKey<Level>, ServerLevel> table = Map.copyOf(server.forgeGetWorldMap());
        Someone a = new Someone(server, level, "travel-x", true);
        var source = a.outer.createCommandSourceStack().withSuppressedOutput();
        long time = level.getDayTime();
        server.getCommands().performPrefixedCommand(source.withPermission(4), "mcworld run time set 777"); // 入る前
        enter(helper, a, true);
        helper.assertTrue(server.forgeGetWorldMap().equals(table) && server.overworld() == table.get(Level.OVERWORLD), "the table still holds the inner dimensions");
        run(() -> helper.assertTrue(server.overworld() == InnerWorld.level() && InnerWorld.outside(server) == table.get(Level.OVERWORLD) && server.forgeGetWorldMap().keySet().equals(table.keySet()), "the table was not swapped"));

        // 中から外の次元へも、外から中の次元へも移れない
        ServerLevel outerNether = table.get(Level.NETHER);
        a.inner().changeDimension(to(server.getLevel(Level.NETHER), a.inner()));
        helper.assertTrue(a.inner().level() instanceof InnerLevel, "a guest left to the outer nether");
        run(() -> a.outer.changeDimension(to(server.getLevel(Level.NETHER), a.outer)));
        helper.assertTrue(a.outer.level() == level, "a player of the outer world moved into the inner nether");

        // 持ち主の MOD のアイテムは使えず、画面のブロックは置けない
        Item rod = BuiltInRegistries.ITEM.stream().filter(i -> BuiltInRegistries.ITEM.getKey(i).getNamespace().startsWith(McWorld.OWNER)).findFirst().orElseThrow();
        BlockPos ground = a.inner().blockPosition().below().south();
        run(() -> { for (int y = 0; y < 3; y++) InnerWorld.level().setBlockAndUpdate(ground.above(y), (y == 0 ? Blocks.STONE : Blocks.AIR).defaultBlockState()); });
        for (Item item : List.of(rod, Monitor.block.asItem())) {
            a.inside.removeIf(p -> p instanceof ClientboundSystemChatPacket || p instanceof ClientboundContainerSetContentPacket);
            a.inner().getInventory().setItem(a.inner().getInventory().selected, new ItemStack(item, 2));
            a.send(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(ground).add(0, 0.5, 0), Direction.UP, ground, false), 1));
            helper.assertTrue(InnerWorld.level().getBlockState(ground.above()).isAir() && a.inner().getMainHandItem().getCount() == 2, item + " was used inside");
            helper.assertTrue(a.last(ClientboundSystemChatPacket.class) != null && a.last(ClientboundSystemChatPacket.class).content().getString().contains("中のワールドでは使えません"), item + ": the guest was not told why");
            helper.assertTrue(a.last(ClientboundContainerSetContentPacket.class) != null, item + ": the client still thinks it used one"); // クライアントは、答えを待たずに 1 つ減らす
        }
        a.inner().getInventory().clearContent();

        // MOD の荷は、中の人としては届かない
        Tunnel.Ask foreign = new Tunnel.Ask(false, Optional.empty(), Tunnel.Pick.USUAL);
        helper.assertFalse(Tunnel.passes(foreign), "a payload of a mod passes");
        a.inner().connection.handleCustomPayload(new ServerboundCustomPayloadPacket(foreign));
        helper.assertTrue(a.inner() != null, "a payload of a mod was handled");

        // 命令は、後の刻みに、中のワールドだけに効く。権限の無い人と、サーバー全体の命令は断る
        server.getCommands().performPrefixedCommand(source.withPermission(4), "mcworld run time set 777");
        server.getCommands().performPrefixedCommand(source.withPermission(1), "mcworld run setblock ~ ~5 ~ minecraft:gold_block");
        server.getCommands().performPrefixedCommand(source.withPermission(4), "mcworld run stop");
        server.getCommands().performPrefixedCommand(source.withPermission(4), "mcworld run execute in the_nether run setblock 0 100 0 minecraft:diamond_block");
        run(() -> InnerWorld.level().owner().levels().get(Level.NETHER).getChunk(0, 0));
        BlockPos above = a.inner().blockPosition().above(5);
        helper.startSequence().thenExecuteAfter(5, () -> {
            long now = InnerWorld.level().getDayTime();
            helper.assertTrue(now >= 777 && now < 900 && level.getDayTime() - time < 900 && level.getDayTime() != now, "the time of the wrong world was set: inside " + now + ", outside " + time + " -> " + level.getDayTime());
            helper.assertTrue(!InnerWorld.level().getBlockState(above).is(Blocks.GOLD_BLOCK), "a player without permission used a command inside");
            helper.assertTrue(server.isRunning(), "the whole server was stopped from inside");
            helper.assertTrue(InnerWorld.level().owner().levels().get(Level.NETHER).getBlockState(new BlockPos(0, 100, 0)).is(Blocks.DIAMOND_BLOCK), "the command did not reach the inner nether");
            helper.assertTrue(!outerNether.getBlockState(new BlockPos(0, 100, 0)).is(Blocks.DIAMOND_BLOCK), "the command reached the outer nether");
            a.ask(false);
        }).thenWaitUntil(() -> closed(helper)).thenExecute(() -> {
            helper.assertTrue(server.forgeGetWorldMap().equals(table), "the table was not restored");
            end(a);
        }).thenSucceed();
    }
}
