package com.nishiyu.enderframelib.devtest.mcworld;

import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.result;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.server;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.command;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.doing;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.frames;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.on;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.shot;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.sleep;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.until;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 実機の確認（{@code -Dmcworld.check=shelf}）: Minecraft でふつうに遊んで保存した 3 つのワールド（普通・平ら・大きなバイオーム）を、選ぶ画面から本物のマウスで開き、
 * 場所・持ち物・エンダーチェスト・手なずけた動物・進捗・統計が同じか、コピーで初めて作った地形が、元のワールドを Minecraft で開いて作った物と同じかを見る。
 * {@code mcworld.only} の {@code normal}・{@code flat}・{@code large} は、別の {@code -PefDir} で並べて回せる。
 */
final class ShelfCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String PREFIX = "mcworld-src-", OUTER = "mcworld-check";
    /** 比べる塊: 人のいる塊から東へ、保存してある所の中から外まで。 */
    private static final int NEAR = 8, FAR = 24;

    private ShelfCheck() {}

    /** 人とその持ち物。 */
    private record Man(UUID id, Vec3 at, float turn, String things, String chest, List<String> done, int jumps, int levels, String ride) {
        static Man of(ServerPlayer p) {
            var registries = p.server.registryAccess();
            List<String> done = p.server.getAdvancements().getAllAdvancements().stream().filter(a -> p.getAdvancements().getOrStartProgress(a).isDone()).map(a -> a.id().toString()).sorted().toList();
            return new Man(p.getUUID(), p.position(), p.getYRot(), p.getInventory().save(new ListTag()).toString(), p.getEnderChestInventory().createTag(registries).toString(), done, p.getStats().getValue(Stats.CUSTOM.get(Stats.JUMP)), p.experienceLevel,
                    p.getVehicle() == null ? "" : p.getVehicle().getType() + " " + p.getVehicle().getUUID());
        }
    }

    private record Saved(String name, ResourceKey<WorldPreset> terrain, Man man, UUID wolf, Map<String, String> files) {
        String kind() { return name.substring(PREFIX.length()); }
    }

    static void run() throws Exception {
        InnerCheck.bad = 0;
        clean();
        if (InnerCheck.only("ride") || InnerCheck.only("rideback")) {
            ride(InnerCheck.only("rideback"));
            clean();
            return;
        }
        List<Saved> worlds = new ArrayList<>();
        if (InnerCheck.asked("normal")) worlds.add(make("normal", WorldPresets.NORMAL, 3));
        if (InnerCheck.asked("large")) worlds.add(make("large", WorldPresets.LARGE_BIOMES, 0));
        Saved flat = InnerCheck.asked("flat") ? make("flat", WorldPresets.FLAT, 0) : null;
        if (flat != null) worlds.add(flat);
        UUID other = UUID.nameUUIDFromBytes("another".getBytes());
        if (flat != null) fakes(flat, other);
        McWorldCheck.world(OUTER, WorldPresets.NORMAL);
        InnerCheck.begin();
        if (flat != null) look();
        List<int[]> ground = new ArrayList<>();
        for (Saved s : worlds) ground.add(play(s));
        if (flat != null) {
            asOther(other, flat);
            old();
            monitor(flat);
        }
        McWorldCheck.leave();
        for (int i = 0; i < worlds.size(); i++) {
            Saved s = worlds.get(i);
            result(ShelfGameTest.files(Path.of("saves", s.name)).equals(s.files), s.name + ": 元のワールドのファイルは、日付も中身も変わらない");
            int[] theirs = vanilla(s.name, s), again = vanilla(PREFIX + "again-" + s.kind(), s);
            int differ = differ(s.name + " のコピーと Minecraft", ground.get(i), theirs), same = differ(s.name + " の Minecraft どうし", again, theirs);
            result(differ <= theirs.length / 1000, s.name + ": コピーで作った地形と、Minecraft が作った地形が同じ（違うブロック・Minecraft が 2 度作った物どうしで違うブロック・全て）", differ, same, theirs.length);
        }
        clean();
        McWorld.LOG.info("[inner] 終わり: 否 {} 件", InnerCheck.bad);
    }

    /** 開けないワールドと、確かめてから開くワールド。 */
    private static void fakes(Saved flat, UUID other) throws IOException {
        fake("moved", flat.name, t -> t.getCompound("Data").getCompound("Player").putUUID("UUID", other)); // 別の人が遊んでいた 1 人遊びのワールド
        fake("mod", null, t -> {
            CompoundTag mod = new CompoundTag();
            mod.putString("ModId", "ghostmod");
            t.getCompound("fml").getList("LoadingModList", CompoundTag.TAG_COMPOUND).add(mod);
        });
        fake("old", null, t -> {
            t.getCompound("Data").putInt("DataVersion", 3465);
            t.getCompound("Data").getCompound("Version").putInt("Id", 3465);
            t.getCompound("Data").getCompound("Version").putString("Name", "1.20.1");
        });
    }

    /** {@code name} を Minecraft で開いて（無ければ、同じ種と地形で作って）、同じ所の地形を読む。 */
    private static int[] vanilla(String name, Saved s) {
        McWorldCheck.world(name, s.terrain);
        int[] out = server(() -> ground(MC.getSingleplayerServer().overworld(), BlockPos.containing(s.man.at)));
        McWorldCheck.leave();
        return out;
    }

    /** 違うブロックの数。何が違うかもログに出す（鉱石や木は、隣り合う塊を作る順で変わる）。 */
    private static int differ(String what, int[] a, int[] b) {
        int n = 0;
        Map<String, Integer> kinds = new TreeMap<>();
        for (int k = 0; k < a.length; k++) {
            if (a[k] == b[k]) continue;
            n++;
            for (int id : new int[] {a[k], b[k]}) kinds.merge(BuiltInRegistries.BLOCK.getKey(Block.stateById(id).getBlock()).getPath(), 1, Integer::sum);
        }
        McWorld.LOG.info("[inner] {}: {} 個違う {}", what, n, kinds);
        return n;
    }

    /**
     * 名指しのときだけ。乗り物に乗って保存した人は、乗り物が動き始めるまで、刻みごとに速さを増して落ち、刻みの終わりに元へ戻る（{@code ServerGamePacketListenerImpl#tick}）。
     * その間に足場の下の水へ触れると進捗が付く。中のワールドだけの事でないことを、同じワールドを両方で開いて見る（起動して初めの 1 回が遅いので、{@code rideback} は逆の順）。
     */
    private static void ride(boolean back) throws Exception {
        Saved w = make("normal", WorldPresets.NORMAL, 1);
        double[] low = {0};
        int[] late = {0};
        NeoForge.EVENT_BUS.addListener(PlayerTickEvent.Post.class, e -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || p.getVehicle() == null) return;
            low[0] = Math.min(low[0], p.getY() - w.man.at.y);
            if (p.getVehicle().tickCount == 0) late[0]++;
        });
        for (int k = 0; k < 4; k++) {
            boolean ours = (k % 2 == 0) != back;
            String kind = "ride" + k;
            fake(kind, w.name, t -> { });
            low[0] = late[0] = 0;
            McWorldCheck.world(ours ? OUTER : PREFIX + kind, WorldPresets.NORMAL);
            if (ours) {
                InnerCheck.begin();
                click(open(), row(kind));
                until(() -> server(() -> InnerWorld.level() != null && InnerCheck.me() != null), 20_000, "入る");
                sleep(1500);
            }
            boolean wet = server(() -> Man.of(ours ? InnerCheck.me() : MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst())).done.contains("minecraft:recipes/transportation/oak_boat");
            McWorld.LOG.info("[inner] {} {}: 乗り物が動くまで {} 刻み、落ちた深さ {}、水に触れた {}", k, ours ? "コピー" : "Minecraft", late[0], low[0], wet);
            if (ours) close();
            McWorldCheck.leave();
        }
    }

    // ------------------------------------------------------------------ 試すワールド（このスクリプトが作った物だけを消す）

    private static void clean() throws IOException {
        for (Path root : List.of(Path.of("saves"), Path.of("saves", OUTER, "dimensions", "mcworld", "copies"))) {
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> all = Files.list(root)) {
                all.filter(p -> p.getFileName().toString().startsWith(PREFIX)).toList().forEach(Copying::wipe);
            }
        }
    }

    /** Minecraft でふつうに開き、持ち物などを揃えて、保存して出る。{@code floor} が 0 でなければ、その厚さの足場の上でボートに乗る（薄いと、落ちた拍子に下の水に触れる。{@link #ride}）。 */
    private static Saved make(String kind, ResourceKey<WorldPreset> terrain, int floor) {
        String name = PREFIX + kind;
        McWorldCheck.world(name, terrain);
        BlockPos at = server(() -> {
            ServerLevel level = MC.getSingleplayerServer().overworld();
            level.getChunk(6, 6);
            return new BlockPos(100, level.getHeight(Heightmap.Types.MOTION_BLOCKING, 100, 100), 100);
        });
        command("fill 97 " + (at.getY() - Math.max(1, floor)) + " 97 103 " + (at.getY() - 1) + " 103 minecraft:stone_bricks", "fill 97 " + at.getY() + " 97 103 " + (at.getY() + 3) + " 103 minecraft:air", "tp @a 100.5 " + at.getY() + " 100.5 35 12", "gamemode survival @a",
                "item replace entity @a hotbar.3 with minecraft:diamond_sword[enchantments={levels:{\"minecraft:sharpness\":5}},damage=7]", "item replace entity @a armor.head with minecraft:golden_helmet", "item replace entity @a inventory.10 with minecraft:cobblestone 33",
                "item replace entity @a enderchest.4 with minecraft:emerald 8", "advancement grant @a only minecraft:story/mine_stone", "advancement grant @a only minecraft:nether/root", "experience set @a 17 levels");
        McWorldCheck.settled();
        UUID wolf = server(() -> {
            ServerPlayer p = MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
            Wolf w = EntityType.WOLF.create(p.serverLevel());
            w.moveTo(p.getX() + 2, p.getY(), p.getZ() + 1);
            w.tame(p);
            w.setOrderedToSit(true);
            p.serverLevel().addFreshEntity(w);
            p.awardStat(Stats.JUMP, 41);
            if (floor > 0) {
                Entity boat = EntityType.BOAT.create(p.serverLevel());
                boat.moveTo(p.position());
                p.serverLevel().addFreshEntity(boat);
                p.startRiding(boat, true);
            }
            return w.getUUID();
        });
        sleep(1500);
        shot("shelf-" + kind + "-real");
        Man man = server(() -> Man.of(MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst()));
        McWorldCheck.leave();
        until(() -> MC.getSingleplayerServer() == null, 60_000, "保存");
        return new Saved(name, terrain, man, wolf, ShelfGameTest.files(Path.of("saves", name)));
    }

    /** {@code from} のコピー（無ければ、{@code level.dat} だけ）に、{@code change} を加えたワールドを置く。 */
    private static void fake(String kind, @Nullable String from, Consumer<CompoundTag> change) throws IOException {
        Path source = Path.of("saves", from == null ? PREFIX + "flat" : from), to = Path.of("saves", PREFIX + kind);
        try (Stream<Path> all = Files.walk(source)) {
            for (Path p : all.toList()) if (from != null || p.equals(source) || p.endsWith("level.dat")) Files.copy(p, to.resolve(source.relativize(p).toString()));
        }
        CompoundTag t = WorldFile.read(to);
        change.accept(t);
        t.getCompound("Data").putString("LevelName", kind);
        NbtIo.writeCompressed(t, to.resolve(WorldFile.NAME));
    }

    /** 人のいる塊から東へ並ぶ塊の、全てのブロック。 */
    private static int[] ground(ServerLevel level, BlockPos from) {
        int low = level.getMinBuildHeight(), tall = level.getHeight(), k = 0;
        int[] out = new int[(FAR - NEAR) * 256 * tall];
        for (int c = NEAR; c < FAR; c++) {
            ChunkAccess chunk = level.getChunk((from.getX() >> 4) + c, from.getZ() >> 4);
            for (int y = low; y < low + tall; y++) for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) out[k++] = Block.getId(chunk.getBlockState(new BlockPos(chunk.getPos().getMinBlockX() + x, y, chunk.getPos().getMinBlockZ() + z)));
        }
        return out;
    }

    // ------------------------------------------------------------------ 選ぶ画面

    private static McWorldScreen open() {
        return on(() -> {
            McWorldScreen w = new McWorldScreen(true);
            if (!McWorldCheck.WINDOWED) w.full();
            MC.setScreen(w);
            return w;
        });
    }

    private static String row(String kind) { return ".world[data-id=\"" + (kind.isEmpty() ? "" : PREFIX + kind) + "\"]"; }

    /** ページの要素の真ん中（出るまで待つ）。 */
    private static Spot find(Playing s, String selector) {
        Spot[] at = {null};
        if (!until(() -> {
            Chooser c = on(() -> chooser(s));
            at[0] = c == null ? null : c.find(selector).join();
            return at[0] != null;
        }, 20_000, selector)) throw new IllegalStateException(selector + " が出ない: " + on(() -> s.client() == null ? "-" : s.client().why()));
        return at[0];
    }

    @Nullable
    private static Chooser chooser(Playing s) { return s instanceof McWorldScreen w ? w.chooser() : ((MonitorView) s).play.chooser(); }

    /** 本物の画面の口から、要素の真ん中を押して放す。 */
    private static void click(Playing s, String selector) {
        find(s, selector);
        sleep(100);
        Spot at = find(s, selector);
        double[] p = s instanceof MonitorView v ? on(() -> v.over(at)) : new double[] {at.x() / MC.getWindow().getWidth(), at.y() / MC.getWindow().getHeight()};
        doing(() -> MC.screen.mouseClicked(p[0] * MC.screen.width, p[1] * MC.screen.height, 0));
        sleep(60);
        doing(() -> MC.screen.mouseReleased(p[0] * MC.screen.width, p[1] * MC.screen.height, 0));
    }

    private static boolean asks(Playing s) { return on(() -> s.client() != null && s.client().question() != null); }

    /** 選んだ後、中に入って形が揃うまで待つ。 */
    private static void ready(Playing s) {
        until(() -> on(() -> s.client() != null || s instanceof McWorldScreen w && MC.screen != w), 10_000, "選んだ物が届く");
        doing(() -> s.script(Body.Keys.NONE)); // ここからはスクリプトで動かす
        InnerCheck.ready(s);
    }

    private static void close() {
        doing(() -> MC.setScreen(null));
        until(() -> server(() -> InnerWorld.level() == null), 60_000, "中のワールドを閉じる");
    }

    /** 一覧・断る行・やめるとき。 */
    private static void look() {
        McWorldScreen s = open();
        find(s, row("flat"));
        sleep(500);
        shot("shelf-list");
        click(s, row("mod"));
        sleep(500);
        result(on(() -> s.client() == null && s.chooser() != null), "開けないワールドの行は、押しても何も起きない");
        doing(() -> MC.screen.mouseScrolled(MC.screen.width / 2.0, MC.screen.height / 2.0, 0, -30));
        sleep(500);
        shot("shelf-list-end");
        McWorldCheck.press(GLFW.GLFW_KEY_ESCAPE);
        sleep(300);
        result(on(() -> MC.screen == null) && server(() -> InnerWorld.level() == null) && on(McWorldScreen::pages) == 0, "選ぶ画面は、Esc で閉じる");
    }

    // ------------------------------------------------------------------ 開いて比べる

    private static int[] play(Saved w) {
        String kind = w.kind();
        McWorldScreen s = open();
        long t0 = System.currentTimeMillis();
        click(s, row(kind));
        ready(s);
        McWorld.LOG.info("[inner] {}: 選んでから形が揃うまで {} ms", w.name, System.currentTimeMillis() - t0);
        frames(10);
        shot("shelf-" + kind);
        Man now = server(() -> Man.of(InnerCheck.me()));
        result(now.equals(w.man), w.name + ": 場所・向き・持ち物・エンダーチェスト・進捗・統計・経験・乗り物が同じ", now.equals(w.man) ? "" : now + " ≠ " + w.man);
        result(server(() -> {
            boolean[] ok = {false};
            InnerWorld.level().owner().guard(() -> ok[0] = InnerWorld.level().getEntity(w.wolf) instanceof Wolf d && d.getOwner() == InnerCheck.me() && d.isInSittingPose());
            return ok[0];
        }), w.name + ": 手なずけた狼の飼い主が自分");
        result(on(() -> s.client().player().getUUID()).equals(w.man.id) && on(() -> MC.player.getUUID()).equals(w.man.id) && server(() -> MC.getSingleplayerServer().getPlayerList().getPlayers().size() == 1), w.name + ": 外の人と同じ UUID で、互いに混ざらない");
        Vec3 dog = server(() -> InnerWorld.level().getEntity(w.wolf).position());
        InnerCheck.look(s, BlockPos.containing(dog), 0, 0, 0);
        frames(5);
        shot("shelf-" + kind + "-wolf");
        result(on(() -> s.client().player().getArmorValue()) == 2 && on(() -> s.client().world().getEntitiesOfClass(Wolf.class, s.client().player().getBoundingBox().inflate(8)).stream().anyMatch(d -> d.getUUID().equals(w.wolf) && d.isTame())), w.name + ": クライアントにも、防具と狼が届いている", dog);
        doing(() -> s.client().player().setYRot(w.man.turn)); // /tp で戻すと、乗り物から降りる
        command("reload");
        sleep(2500);
        result(server(() -> Man.of(InnerCheck.me())).done.equals(w.man.done), w.name + ": /reload の後も進捗が残る");
        int[] ground = server(() -> {
            int[][] g = {null};
            InnerWorld.level().owner().guard(() -> g[0] = ground(InnerWorld.level(), BlockPos.containing(w.man.at)));
            return g[0];
        });
        InnerCheck.as("setblock 101 " + (int) w.man.at.y + " 98 minecraft:gold_block");
        sleep(300);
        close();
        McWorldScreen again = open();
        find(again, row(kind));
        sleep(300);
        if (kind.equals("normal")) shot("shelf-list-copied");
        click(again, row(kind));
        ready(again);
        Man then = server(() -> Man.of(InnerCheck.me()));
        result(then.equals(w.man) && server(() -> InnerWorld.level().getBlockState(new BlockPos(101, (int) w.man.at.y, 98)).is(net.minecraft.world.level.block.Blocks.GOLD_BLOCK)), w.name + ": 2 度目は、コピーの続きから開く", then.equals(w.man) ? "" : then + " ≠ " + w.man);
        close();
        return ground;
    }

    /** 別の人が遊んでいた 1 人遊びのワールドでは、その人の UUID を継ぐ。 */
    private static void asOther(UUID other, Saved flat) {
        McWorldScreen s = open();
        click(s, row("moved"));
        ready(s);
        Man now = server(() -> Man.of(InnerCheck.me()));
        result(now.id.equals(other) && now.things.equals(flat.man.things) && now.chest.equals(flat.man.chest) && now.at.equals(flat.man.at) && on(() -> s.client().player().getUUID()).equals(other), "level.dat の人の UUID を継ぐ", now.id);
        InnerCheck.as("give @s minecraft:apple 3");
        sleep(300);
        close();
        McWorldScreen again = open();
        click(again, row("moved"));
        ready(again);
        result(server(() -> InnerCheck.me().getUUID().equals(other) && InnerCheck.me().getInventory().countItem(net.minecraft.world.item.Items.APPLE) == 3), "継いだ人の持ち物も、続きから");
        close();
    }

    /** 古い版の確認で「やめる」と選び直しに戻り、「はい」で開く。コピーし直すときも確かめる。 */
    private static void old() {
        McWorldScreen s = open();
        click(s, row("old"));
        until(() -> asks(s), 20_000, "確認");
        find(s, "#ask .yes");
        sleep(300);
        shot("shelf-ask");
        click(s, "#ask .no");
        result(until(() -> on(() -> s.client() == null && s.chooser() != null), 5_000, "選び直し"), "「やめる」と、一覧へ戻る");
        click(s, row("old"));
        until(() -> asks(s), 20_000, "確認");
        click(s, "#ask .yes");
        until(() -> !asks(s), 5_000, "答え");
        ready(s);
        result(server(() -> InnerWorld.level() != null && InnerWorld.level().owner().file().copied), "「はい」で、古い版のワールドが開く");
        close();
        McWorldScreen again = open();
        click(again, row("old") + " .again");
        result(until(() -> asks(again), 20_000, "確認") && on(() -> again.client().question()).contains("遊んだ分は消えます"), "「コピーし直す」は、確かめてから");
        doing(() -> MC.setScreen(null));
        until(() -> server(() -> InnerWorld.level() == null), 60_000, "閉じる");
    }

    /** 専用サーバーの棚（{@code mcworld-worlds}）に置いた {@code served} を、クライアントの側だけで開く（{@code mcworld.check=remote,mcworld.only=served}）。 */
    static void served() {
        McWorldScreen s = open();
        find(s, ".world[data-id=\"served\"]");
        sleep(300);
        shot("shelf-served-list");
        click(s, ".world[data-id=\"served\"]");
        ready(s);
        frames(10);
        shot("shelf-served");
        result(on(() -> s.client().player().getUUID().equals(MC.player.getUUID())), "専用サーバー: 棚のワールドを、自分の UUID で開く", on(() -> s.client().player().position()));
        doing(() -> MC.setScreen(null));
        sleep(3000);
        McWorldScreen again = open();
        find(again, ".world[data-id=\"served\"] .again");
        result(true, "専用サーバー: 次は、コピーの続きになる");
        doing(() -> MC.setScreen(null));
        sleep(500);
    }

    // ------------------------------------------------------------------ モニター

    private static void monitor(Saved flat) {
        MonitorCheck.room();
        MonitorView v = MonitorCheck.click();
        find(v, row("flat"));
        sleep(700);
        shot("shelf-monitor");
        click(v, row("flat"));
        ready(v);
        result(server(() -> InnerCheck.me().getUUID()).equals(flat.man.id), "モニターでも、選んで開ける");
        frames(5);
        shot("shelf-monitor-play");
        McWorldCheck.press(GLFW.GLFW_KEY_ESCAPE);
        until(() -> on(v::still), 20_000, "景色が残る");
        until(() -> server(() -> InnerWorld.level() == null), 60_000, "中のワールドを閉じる");
        MonitorView again = MonitorCheck.click();
        ready(again);
        result(on(() -> again.play.chooser() == null && again.play.picked().world().equals(PREFIX + "flat")) && server(() -> InnerCheck.me().getUUID()).equals(flat.man.id), "残した景色を押すと、選ばずに同じワールドの続きが開く", String.format(Locale.ROOT, "%s", on(() -> again.play.picked())));
        doing(again::close);
        until(() -> server(() -> InnerWorld.level() == null), 60_000, "中のワールドを閉じる");
    }
}
