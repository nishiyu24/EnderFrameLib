package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.serialization.Lifecycle;
import com.nishiyu.enderframelib.devtest.mcworld.InnerWorldGameTest.Someone;
import com.nishiyu.enderframelib.devtest.mcworld.Tunnel.Pick;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Semaphore;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldGenSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * ほかのワールドをコピーで開く所の、サーバーの側。試すワールドは、サーバーのフォルダーの {@link Shelf#FOLDER} に作り、終わったら消す。1 人遊びの持ち主の引き継ぎと、
 * Minecraft が保存した本物のワールドは、{@link ShelfCheck} が見る。
 */
@GameTestHolder(McWorld.OWNER)
@PrefixGameTestTemplate(false)
public final class ShelfGameTest {
    private static final String PREFIX = "gt-";
    /** 1.20.1（アイテムの形が今と違う、最後の版の 1 つ）。 */
    private static final int OLD = 3465;

    private ShelfGameTest() {}

    // ------------------------------------------------------------------ 台

    private interface Write { void run() throws IOException; }

    private static void io(Write task) {
        try {
            task.run();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static WorldDimensions preset(MinecraftServer server, ResourceKey<WorldPreset> name) { return server.registryAccess().registryOrThrow(Registries.WORLD_PRESET).getOrThrow(name).createWorldDimensions(); }

    /** 1 度も開いていないワールドを棚に置く。 */
    private static Path put(MinecraftServer server, String name, ResourceKey<WorldPreset> terrain, Consumer<CompoundTag> change) {
        Path folder = Shelf.root(server).resolve(PREFIX + name);
        var options = new WorldOptions(4242, true, false);
        var settings = new LevelSettings("棚の " + name, GameType.SURVIVAL, false, Difficulty.NORMAL, true, new GameRules(), server.getWorldData().getDataConfiguration());
        var data = new PrimaryLevelData(settings, options, PrimaryLevelData.SpecialWorldProperty.NONE, Lifecycle.stable());
        CompoundTag root = new CompoundTag(), tag = data.createTag(server.registryAccess(), null);
        tag.put("WorldGenSettings", WorldGenSettings.encode(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), options, preset(server, terrain)).getOrThrow());
        root.put("Data", tag);
        CommonHooks.writeAdditionalLevelSaveData(data, root);
        root.put("fml", root.getCompound("fml").copy()); // 一覧は、サーバー全体で 1 つの控え
        change.accept(root);
        io(() -> {
            Files.createDirectories(folder);
            NbtIo.writeCompressed(root, folder.resolve("level.dat"));
        });
        return folder;
    }

    /** 前の回と、この回が置いた物を消す。 */
    private static void clean(MinecraftServer server) {
        InnerWorld.shut();
        go();
        for (Path root : List.of(Shelf.root(server), Shelf.copies(server))) {
            if (!Files.isDirectory(root)) continue;
            io(() -> {
                try (Stream<Path> all = Files.list(root)) {
                    all.filter(p -> p.getFileName().toString().startsWith(PREFIX)).toList().forEach(Copying::wipe);
                }
                try (Stream<Path> all = Files.list(root)) {
                    if (all.findAny().isEmpty()) Files.delete(root);
                }
            });
        }
    }

    /** 途中で止めたコピーを、進ませる。 */
    private static void go() {
        Semaphore held = Copying.turns;
        Copying.turns = null;
        if (held != null) held.release(1 << 20);
    }

    static Map<String, String> files(Path root) {
        Map<String, String> out = new TreeMap<>();
        io(() -> {
            try (Stream<Path> all = Files.walk(root)) {
                for (Path p : all.filter(Files::isRegularFile).toList()) out.put(root.relativize(p).toString(), Files.getLastModifiedTime(p) + " " + HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(p))));
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        });
        return out;
    }

    private static Pick pick(String name) { return new Pick(PREFIX + name, false, false); }

    private static GameTestSequence in(GameTestSequence q, GameTestHelper helper, Someone s) {
        return q.thenWaitUntil(() -> {
            s.read();
            helper.assertTrue(s.inner() != null, "not in yet: " + s.shut + s.said);
        });
    }

    private static GameTestSequence out(GameTestSequence q, GameTestHelper helper, Someone s) { return q.thenExecute(() -> s.ask(false)).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")); }

    private static void run(Runnable task) { InnerWorld.level().owner().guard(task); }

    private static void remove(MinecraftServer server, Someone... all) {
        for (Someone s : all) server.getPlayerList().remove(s.outer);
        clean(server);
    }

    // ------------------------------------------------------------------ 棚と断り方

    private static CompoundTag dimension(CompoundTag root, String name) { return root.getCompound("Data").getCompound("WorldGenSettings").getCompound("dimensions").getCompound(name); }

    private static void version(CompoundTag root, int id, String name) {
        root.getCompound("Data").putInt("DataVersion", id);
        root.getCompound("Data").getCompound("Version").putInt("Id", id);
        root.getCompound("Data").getCompound("Version").putString("Name", name);
    }

    private static void mod(CompoundTag root, String id) {
        CompoundTag mod = new CompoundTag();
        mod.putString("ModId", id);
        mod.putString("ModVersion", "1");
        root.getCompound("fml").getList("LoadingModList", Tag.TAG_COMPOUND).add(mod);
    }

    @GameTest(template = "empty_floor", batch = "mcworld_shelf", timeoutTicks = 4_000)
    public static void theShelfSaysWhyAWorldCannotBeOpened(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        clean(server);
        int now = SharedConstants.getCurrentVersion().getDataVersion().getVersion();
        put(server, "plain", WorldPresets.NORMAL, t -> { });
        put(server, "old", WorldPresets.NORMAL, t -> version(t, OLD, "1.20.1"));
        put(server, "dim", WorldPresets.NORMAL, t -> t.getCompound("Data").getCompound("WorldGenSettings").getCompound("dimensions").put("ghost:moon", dimension(t, "minecraft:the_end").copy()));
        put(server, "pack", WorldPresets.NORMAL, t -> t.getCompound("Data").getCompound("DataPacks").getList("Enabled", Tag.TAG_STRING).add(StringTag.valueOf("file/mine.zip")));
        Map<String, String> refused = new LinkedHashMap<>();
        put(server, "mod", WorldPresets.NORMAL, t -> { mod(t, "ghostmod"); mod(t, "ghostlib"); });
        refused.put("mod", "ghostlib、ghostmod");
        put(server, "new", WorldPresets.NORMAL, t -> version(t, now + 1, "99.0"));
        refused.put("new", "今より新しい Minecraft（99.0）");
        put(server, "series", WorldPresets.NORMAL, t -> t.getCompound("Data").getCompound("Version").putString("Series", "ccpreview"));
        refused.put("series", "別の系統");
        put(server, "form", WorldPresets.NORMAL, t -> t.getCompound("Data").putInt("version", 19132));
        refused.put("form", "古すぎる形");
        put(server, "caves", WorldPresets.NORMAL, t -> dimension(t, "minecraft:overworld").getCompound("generator").putString("type", "ghost:caves"));
        refused.put("caves", "地形の作り方を使っています: minecraft:overworld");
        put(server, "nether", WorldPresets.NORMAL, t -> dimension(t, "minecraft:the_nether").getCompound("generator").getCompound("biome_source").putString("preset", "ghost:nether"));
        refused.put("nether", "地形の作り方を使っています: minecraft:the_nether");
        Path broken = put(server, "broken", WorldPresets.NORMAL, t -> { }), empty = Shelf.root(server).resolve(PREFIX + "empty"), locked = put(server, "locked", WorldPresets.NORMAL, t -> { });
        refused.put("broken", "level.dat を読めません");
        refused.put("locked", "ほかで開いています");
        DirectoryLock[] lock = {null};
        io(() -> {
            Files.write(broken.resolve("level.dat"), new byte[] {1, 2, 3});
            Files.createDirectories(empty);
            lock[0] = DirectoryLock.create(locked);
        });

        Someone a = new Someone(server, helper.getLevel(), "shelf-a", true), c = new Someone(server, helper.getLevel(), "shelf-c", false);
        for (Someone s : List.of(a, c)) Visits.look(s.outer);
        var q = helper.startSequence().thenWaitUntil(() -> {
            a.read();
            c.read();
            helper.assertTrue(a.rows != null && c.rows != null, "no list yet");
        }).thenExecute(() -> {
            helper.assertTrue(c.rows.isEmpty(), "a player without permission sees the worlds: " + c.rows);
            Map<String, Shelf.Row> rows = new TreeMap<>();
            for (Shelf.Row r : a.rows) if (r.id().startsWith(PREFIX)) rows.put(r.id().substring(PREFIX.length()), r);
            helper.assertTrue(rows.keySet().equals(new java.util.TreeSet<>(Stream.concat(refused.keySet().stream(), Stream.of("plain", "old", "dim", "pack")).toList())), "another list: " + rows.keySet());
            for (String k : List.of("plain", "old", "dim", "pack")) helper.assertTrue(rows.get(k).refusal().isEmpty() && !rows.get(k).copied(), k + " cannot be opened: " + rows.get(k));
            helper.assertTrue(rows.get("plain").name().equals("棚の plain") && !rows.get("plain").note().contains("データパック") && !rows.get("plain").note().contains("次元") && rows.get("plain").about().contains("サバイバル"), "the plain world: " + rows.get("plain"));
            helper.assertTrue(rows.get("dim").note().contains("ghost:moon") && rows.get("pack").note().contains("file/mine.zip") && rows.get("old").about().contains("1.20.1"), "a note is missing: " + rows);
            refused.forEach((k, why) -> helper.assertTrue(rows.get(k).refusal().contains(why), k + ": " + rows.get(k).refusal()));
            c.ask(pick("plain"));
            helper.assertTrue(c.shut.size() == 1 && c.shut.getFirst().contains("権限") && !Visits.waiting(c.outer.getUUID()), "a player without permission may enter: " + c.shut);
        });
        // 一覧に無い名前は、フォルダーが本当にあっても開かない
        for (String name : List.of("nope", PREFIX + "empty", "..", ".", "./" + PREFIX + "plain", PREFIX + "plain/", PREFIX + "plain/.", "../" + Shelf.FOLDER + "/" + PREFIX + "plain", (PREFIX + "plain").toUpperCase(java.util.Locale.ROOT),
                Shelf.root(server).resolve(PREFIX + "plain").toString(), "world", "\0", "CON")) refused(q, helper, a, new Pick(name, false, true), "一覧に無い");
        refused.forEach((k, why) -> refused(q, helper, a, new Pick(PREFIX + k, false, true), why));
        q.thenExecute(() -> {
            helper.assertTrue(!Files.exists(Shelf.copies(server).resolve(PREFIX + "mod")) && InnerWorld.level() == null, "a refused world was copied");
            io(lock[0]::close);
            remove(server, a, c);
        }).thenSucceed();
    }

    private static void refused(GameTestSequence q, GameTestHelper helper, Someone s, Pick pick, String why) {
        q.thenExecute(() -> s.ask(pick)).thenWaitUntil(() -> {
            s.read();
            helper.assertTrue(!s.shut.isEmpty() || s.inner() != null, pick.world() + ": no answer");
        }).thenExecute(() -> helper.assertTrue(s.inner() == null && s.shut.size() == 1 && s.shut.getFirst().contains(why) && !Visits.waiting(s.outer.getUUID()), pick.world() + ": " + s.shut));
    }

    // ------------------------------------------------------------------ コピーで開く

    /** 元のワールドの、自分の UUID の記録で遊べて、元のファイルは 1 つも変わらない。出て入ると、コピーの続きから開く。 */
    @GameTest(template = "empty_floor", batch = "mcworld_copy", timeoutTicks = 8_000)
    public static void aCopyGoesOnFromWhereTheWorldWasLeft(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        clean(server);
        Path first = put(server, "flat", WorldPresets.FLAT, t -> { }), second = Shelf.root(server).resolve(PREFIX + "played");
        Someone a = new Someone(server, helper.getLevel(), "copy-a", true);
        UUID me = a.outer.getUUID();
        var root = server.getAdvancements().get(ResourceLocation.withDefaultNamespace("story/root"));
        Map<String, String> before = files(first), played = new TreeMap<>();
        BlockPos[] at = {null};
        UUID[] wolf = {null};
        var q = in(helper.startSequence().thenExecute(() -> a.ask(pick("flat"))), helper, a).thenExecute(() -> {
            ServerPlayer p = a.inner();
            helper.assertTrue(p.getUUID().equals(me) && a.named != null && a.named.id().equals(me) && !p.getGameProfile().getName().equals(a.outer.getGameProfile().getName()), "another person: " + a.named);
            helper.assertTrue(server.getPlayerList().getPlayer(me) == a.outer && !server.getPlayerList().getPlayers().contains(p), "the server mistakes the guest for the player");
            helper.assertTrue(InnerWorld.level().isFlat() && InnerWorld.level().getChunkSource().getGenerator() instanceof FlatLevelSource && InnerWorld.level().getSeed() == 4242, "another terrain");
            helper.assertTrue(InnerWorld.level().getBlockState(new BlockPos(p.getBlockX(), -61, p.getBlockZ())).is(Blocks.GRASS_BLOCK), "the land is not flat");
            at[0] = p.blockPosition();
            run(() -> {
                p.moveTo(at[0].getX() + 3.25, -60, at[0].getZ() + 4.75, 30, 10);
                p.getInventory().setItem(4, new ItemStack(Items.DIAMOND, 7));
                p.getEnderChestInventory().setItem(5, new ItemStack(Items.EMERALD, 8));
                Wolf w = EntityType.WOLF.create(p.serverLevel());
                w.moveTo(p.position());
                w.tame(p);
                w.setOrderedToSit(true);
                p.serverLevel().addFreshEntity(w);
                wolf[0] = w.getUUID();
                p.awardStat(Stats.JUMP, 9);
                for (String c : root.value().criteria().keySet()) p.getAdvancements().award(root, c);
                p.serverLevel().setBlockAndUpdate(at[0], Blocks.GOLD_BLOCK.defaultBlockState());
            });
            helper.assertTrue(!a.outer.getAdvancements().getOrStartProgress(root).isDone() && a.outer.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP)) == 0, "the outer player got the advancement or the statistics");
        });
        // 遊んだコピーを、別のワールドとして棚に置く
        q = in(out(q, helper, a).thenExecute(() -> {
            helper.assertTrue(files(first).equals(before), "the original world was changed");
            io(() -> {
                Path from = Shelf.copies(server).resolve(PREFIX + "flat");
                try (Stream<Path> all = Files.walk(from)) {
                    for (Path p : all.toList()) if (!p.getFileName().toString().equals("session.lock")) Files.copy(p, second.resolve(from.relativize(p).toString()));
                }
            });
            played.putAll(files(second));
            helper.assertTrue(played.keySet().containsAll(List.of("level.dat", "playerdata" + java.io.File.separator + me + ".dat", "stats" + java.io.File.separator + me + ".json", "advancements" + java.io.File.separator + me + ".json")), "a record is missing: " + played.keySet());
            a.ask(pick("played"));
        }), helper, a).thenExecute(() -> same(helper, a, at[0], root)).thenWaitUntil(() -> {
            var near = InnerWorld.level().getEntitiesOfClass(Wolf.class, new AABB(at[0]).inflate(16), w -> w.getUUID().equals(wolf[0]));
            helper.assertTrue(near.size() == 1 && near.getFirst().isOwnedBy(a.inner()), "the wolf does not know its owner: " + near);
            run(() -> helper.assertTrue(near.getFirst().getOwner() == a.inner(), "the wolf finds another owner"));
        }).thenExecute(() -> run(() -> InnerWorld.level().setBlockAndUpdate(at[0].above(), Blocks.LAPIS_BLOCK.defaultBlockState())));
        q = in(out(q, helper, a).thenExecute(() -> {
            helper.assertTrue(files(second).equals(played), "the played world was changed");
            a.ask(pick("played"));
        }), helper, a).thenExecute(() -> {
            same(helper, a, at[0], root);
            helper.assertTrue(InnerWorld.level().getBlockState(at[0].above()).is(Blocks.LAPIS_BLOCK), "the copy did not go on");
        });
        // コピーし直すと、確かめてから、元のワールドの姿に戻る
        q = question(out(q, helper, a), helper, a, new Pick(PREFIX + "played", true, false), "遊んだ分は消えます").thenExecute(() -> helper.assertTrue(Files.isRegularFile(Shelf.copies(server).resolve(PREFIX + "played").resolve("level.dat")), "the copy is gone before the answer"));
        q = in(q.thenExecute(() -> a.ask(new Pick(PREFIX + "played", true, true))), helper, a).thenExecute(() -> {
            same(helper, a, at[0], root);
            helper.assertTrue(InnerWorld.level().getBlockState(at[0].above()).isAir(), "the old copy is still there");
        });
        out(q, helper, a).thenExecute(() -> remove(server, a)).thenSucceed();
    }

    /** 乗り物に乗ったまま出て入ると、同じ乗り物に乗っていて、乗り物は増えも減りもしない。 */
    @GameTest(template = "empty_floor", batch = "mcworld_copy_ride", timeoutTicks = 8_000)
    public static void aRiderComesBackOnTheSameBoat(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        clean(server);
        put(server, "ride", WorldPresets.FLAT, t -> { });
        Someone a = new Someone(server, helper.getLevel(), "copy-ride", true);
        UUID[] boat = {null};
        var q = in(helper.startSequence().thenExecute(() -> a.ask(pick("ride"))), helper, a).thenExecute(() -> run(() -> {
            Boat b = EntityType.BOAT.create(a.inner().serverLevel());
            b.moveTo(a.inner().position());
            a.inner().serverLevel().addFreshEntity(b);
            boat[0] = b.getUUID();
            helper.assertTrue(a.inner().startRiding(b, true), "the guest cannot ride");
        }));
        for (int k = 0; k < 2; k++) {
            q = in(out(q.thenIdle(5), helper, a).thenExecute(() -> a.ask(pick("ride"))), helper, a).thenWaitUntil(() -> {
                BlockPos at = a.inner().blockPosition(); // 塊の物を読み終える前に数えると、残った 2 隻目を見落とす
                helper.assertTrue(InnerWorld.level().isPositionEntityTicking(at) && InnerWorld.level().areEntitiesLoaded(ChunkPos.asLong(at)), "the chunk around the boat is not loaded");
            }).thenExecute(() -> {
                Entity mount = a.inner().getVehicle();
                helper.assertTrue(mount != null && mount.getUUID().equals(boat[0]), "the guest is not on the boat: " + mount);
                int boats = InnerWorld.level().getEntitiesOfClass(Boat.class, a.inner().getBoundingBox().inflate(16)).size();
                helper.assertTrue(boats == 1, "boats around the guest: " + boats);
            });
        }
        out(q, helper, a).thenExecute(() -> remove(server, a)).thenSucceed();
    }

    /** コピーしている最中（128 個のうち 64 個をコピーした所で止める）にやめると、コピーも、コピー途中の物も残らない。もう 1 度頼むと、初めからコピーして入れる。 */
    @GameTest(template = "empty_floor", batch = "mcworld_copy_stop", timeoutTicks = 40_000)
    public static void leavingWhileTheWorldIsCopiedLeavesNothing(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        clean(server);
        Path big = put(server, "big", WorldPresets.FLAT, t -> { }), copy = Shelf.copies(server).resolve(PREFIX + "big");
        io(() -> {
            Files.createDirectories(big.resolve("data"));
            for (int k = 0; k < 128; k++) Files.write(big.resolve("data").resolve("part" + k + ".bin"), new byte[1 << 10]);
        });
        Copying.turns = new Semaphore(64);
        Someone a = new Someone(server, helper.getLevel(), "copy-stop", true);
        var q = helper.startSequence().thenExecute(() -> a.ask(pick("big"))).thenWaitUntil(() -> {
            a.read();
            helper.assertTrue(a.said.stream().anyMatch(s -> s.text().contains("コピーしています")) && a.inner() == null && Copying.held(), "not copying yet: " + a.said); // 知らせは、64 個目で止まる前にも出る
        }).thenExecute(() -> {
            helper.assertTrue(Visits.waiting(a.outer.getUUID()) && !Files.exists(copy), "the copy is already over");
            a.ask(false);
            helper.assertTrue(!Visits.waiting(a.outer.getUUID()), "still waiting");
            go();
        }).thenWaitUntil(() -> helper.assertTrue(!Files.exists(Shelf.work(server)), "a part of the copy is left")).thenExecute(() -> {
            helper.assertTrue(!Files.exists(copy) && a.inner() == null && InnerWorld.level() == null, "a stopped copy was opened");
            a.ask(pick("big"));
        });
        q = in(q, helper, a).thenExecute(() -> helper.assertTrue(Files.isRegularFile(copy.resolve("data").resolve("part127.bin")), "the second copy is not whole"));
        out(q, helper, a).thenExecute(() -> remove(server, a)).thenSucceed();
    }

    private static void same(GameTestHelper helper, Someone a, BlockPos at, net.minecraft.advancements.AdvancementHolder root) {
        ServerPlayer p = a.inner();
        helper.assertTrue(p.position().equals(new net.minecraft.world.phys.Vec3(at.getX() + 3.25, -60, at.getZ() + 4.75)), "another place: " + p.position());
        helper.assertTrue(p.getInventory().getItem(4).is(Items.DIAMOND) && p.getInventory().getItem(4).getCount() == 7 && p.getEnderChestInventory().getItem(5).getCount() == 8, "other things: " + p.getInventory().items);
        helper.assertTrue(p.getAdvancements().getOrStartProgress(root).isDone() && p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP)) == 9, "the advancement or the statistics are lost");
        helper.assertTrue(InnerWorld.level().getBlockState(at).is(Blocks.GOLD_BLOCK), "the block is lost");
    }

    private static GameTestSequence question(GameTestSequence q, GameTestHelper helper, Someone a, Pick pick, String text) {
        return q.thenExecute(() -> a.ask(pick)).thenWaitUntil(() -> {
            a.read();
            helper.assertTrue(a.inner() != null || a.said.stream().anyMatch(Tunnel.Say::question), "no question yet: " + a.shut);
        }).thenExecute(() -> helper.assertTrue(a.inner() == null && a.said.getLast().question() && a.said.getLast().text().contains(text) && !Visits.waiting(a.outer.getUUID()), "another question: " + a.said));
    }

    // ------------------------------------------------------------------ 古い版

    /** 古い版で保存したワールドは、1 度だけ確かめてから開き、昔の形の持ち物も読める。 */
    @GameTest(template = "empty_floor", batch = "mcworld_old_copy", timeoutTicks = 8_000)
    public static void aWorldOfAnOlderVersionAsksOnce(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        clean(server);
        Someone a = new Someone(server, helper.getLevel(), "copy-old", true);
        Path folder = put(server, "old", WorldPresets.LARGE_BIOMES, t -> version(t, OLD, "1.20.1"));
        CompoundTag man = new CompoundTag(), item = new CompoundTag();
        man.putInt("DataVersion", OLD);
        man.putString("Dimension", "minecraft:overworld");
        man.put("Pos", doubles(20.5, 200, 30.5));
        man.putInt("playerGameType", 1);
        item.putString("id", "minecraft:diamond");
        item.putByte("Count", (byte) 3);
        item.putByte("Slot", (byte) 0);
        ListTag all = new ListTag();
        all.add(item);
        man.put("Inventory", all);
        io(() -> {
            Files.createDirectories(folder.resolve("playerdata"));
            NbtIo.writeCompressed(man, folder.resolve("playerdata").resolve(a.outer.getUUID() + ".dat"));
        });
        Map<String, String> before = files(folder);
        var q = question(helper.startSequence(), helper, a, pick("old"), "1.20.1").thenExecute(() -> helper.assertTrue(!Files.exists(Shelf.copies(server).resolve(PREFIX + "old")), "the world was copied before the answer"));
        q = in(q.thenExecute(() -> a.ask(pick("old").yes())), helper, a).thenExecute(() -> {
            ServerPlayer p = a.inner();
            helper.assertTrue(p.getInventory().getItem(0).is(Items.DIAMOND) && p.getInventory().getItem(0).getCount() == 3 && p.isCreative() && p.getX() == 20.5, "the old record was not read: " + p.getInventory().items.getFirst() + ", " + p.position());
            helper.assertTrue(InnerWorld.level().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator g && g.stable(NoiseGeneratorSettings.LARGE_BIOMES) && !InnerWorld.level().isFlat(), "another terrain");
            helper.assertTrue(InnerWorld.level().owner().file().creative, "nobody noticed that the guest is creative");
        });
        q = in(out(q, helper, a).thenExecute(() -> a.ask(pick("old"))), helper, a).thenExecute(() -> {
            helper.assertTrue(a.said.stream().noneMatch(Tunnel.Say::question), "it asked again: " + a.said);
            helper.assertTrue(a.inner().getInventory().getItem(0).getCount() == 3 && InnerWorld.level().getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator g && g.stable(NoiseGeneratorSettings.LARGE_BIOMES), "something was lost the second time");
        });
        out(q, helper, a).thenExecute(() -> {
            helper.assertTrue(files(folder).equals(before), "the original world was changed");
            remove(server, a);
        }).thenSucceed();
    }

    private static ListTag doubles(double... values) {
        ListTag out = new ListTag();
        for (double v : values) out.add(net.minecraft.nbt.DoubleTag.valueOf(v));
        return out;
    }

    // ------------------------------------------------------------------ 外との境

    /** 同じ UUID の外の人と取り違えない。コピーからは、アイテムも命令も外へ出ない。 */
    @GameTest(template = "empty_floor", batch = "mcworld_copy_bounds", timeoutTicks = 8_000)
    public static void aCopyDoesNotReachTheOuterWorld(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        clean(server);
        put(server, "bounds", WorldPresets.FLAT, t -> { });
        Someone a = new Someone(server, helper.getLevel(), "copy-b", true), b = new Someone(server, helper.getLevel(), "copy-c", true);
        Map<String, UUID> seen = new java.util.concurrent.ConcurrentHashMap<>();
        Consumer<PlayerTickEvent.Post> ear = e -> { if (e.getEntity() == a.inner()) seen.put("tick", e.getEntity().getUUID()); };
        NeoForge.EVENT_BUS.addListener(PlayerTickEvent.Post.class, ear);
        var ours = server.getWorldData().getGameRules();
        boolean fire = ours.getBoolean(GameRules.RULE_DOFIRETICK);
        BlockPos[] at = {null};
        var q = in(helper.startSequence().thenExecute(() -> a.ask(pick("bounds"))), helper, a).thenExecute(() -> {
            b.ask(true); // 別のワールドで遊んでいる人がいる間は、いつもの中のワールドも開けない
            helper.assertTrue(b.inner() == null && b.shut.size() == 1 && b.shut.getFirst().contains("別の中のワールド"), "two worlds at once: " + b.shut);
            at[0] = a.inner().blockPosition().offset(2, 0, 2);
            run(() -> {
                InnerWorld.level().setBlockAndUpdate(at[0], Gate.block.defaultBlockState());
                InnerWorld.level().setBlockAndUpdate(at[0].east(2), Blocks.COMMAND_BLOCK.defaultBlockState());
            });
            Gate g = (Gate) InnerWorld.level().getBlockEntity(at[0]);
            Gate.block.setPlacedBy(InnerWorld.level(), at[0], Gate.block.defaultBlockState(), a.inner(), ItemStack.EMPTY);
            helper.assertTrue(!g.canPlaceItem(0, new ItemStack(Items.DIRT)) && g.getDisplayName().getString().contains("取り出しだけ"), "a thing can leave the copy");
            var c = ((CommandBlockEntity) InnerWorld.level().getBlockEntity(at[0].east(2))).getCommandBlock();
            c.setCommand("gamerule doFireTick " + !fire);
            run(() -> c.performCommand(InnerWorld.level()));
            helper.assertTrue(ours.getBoolean(GameRules.RULE_DOFIRETICK) == fire && c.getSuccessCount() == 0, "a command block of the copy ran");
        }).thenWaitUntil(() -> helper.assertTrue(seen.containsKey("tick"), "the guest does not tick")).thenExecute(() -> {
            helper.assertTrue(seen.get("tick").equals(Tunnel.inner(a.outer.getGameProfile()).getId()), "another mod takes the guest for the outer player");
            helper.assertTrue(a.inner().getUUID().equals(a.outer.getUUID()), "the guest did not get its name back");
            helper.assertTrue(server.getPlayerList().getPlayers().containsAll(List.of(a.outer, b.outer)) && server.getPlayerList().getPlayer(a.outer.getUUID()) == a.outer, "the server's list is broken");
            BlockPos gold = a.inner().blockPosition().above(5);
            server.getCommands().performPrefixedCommand(a.outer.createCommandSourceStack().withPermission(4).withSuppressedOutput(), "mcworld run setblock " + gold.getX() + " " + gold.getY() + " " + gold.getZ() + " minecraft:gold_block");
            at[0] = gold;
        }).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level().getBlockState(at[0]).is(Blocks.GOLD_BLOCK), "the owner's own command did not run"));
        // コピーしている途中でやめると、何も残らない。続けて、いつもの中のワールドを開くと、いつもの人になる
        out(q, helper, a).thenExecute(() -> {
            a.ask(new Pick(PREFIX + "bounds", true, true));
            a.ask(false);
            helper.assertTrue(!Visits.waiting(a.outer.getUUID()), "still waiting");
        }).thenIdle(10).thenExecute(() -> {
            helper.assertTrue(InnerWorld.level() == null && a.inner() == null && Files.isRegularFile(Shelf.copies(server).resolve(PREFIX + "bounds").resolve("level.dat")), "a cancelled visit did something");
            a.ask(true);
            helper.assertTrue(a.inner() != null && a.inner().getUUID().equals(Tunnel.inner(a.outer.getGameProfile()).getId()) && !InnerWorld.level().owner().file().copied, "the usual inner world is another one");
            b.ask(pick("bounds"));
        }).thenWaitUntil(() -> {
            b.read();
            helper.assertTrue(!b.shut.isEmpty(), "no answer");
        }).thenExecute(() -> {
            helper.assertTrue(b.shut.getFirst().contains("別の中のワールド"), "two worlds at once: " + b.shut);
            a.ask(false);
            b.ask(pick("bounds")); // 閉じ切るのを待って、開く
        }).thenWaitUntil(() -> {
            b.read();
            helper.assertTrue(b.inner() != null && InnerWorld.level().owner().file().copied, "b does not get in: " + b.shut);
        }).thenExecute(() -> b.ask(false)).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")).thenExecute(() -> {
            NeoForge.EVENT_BUS.unregister(ear);
            remove(server, a, b);
        }).thenSucceed();
    }
}
