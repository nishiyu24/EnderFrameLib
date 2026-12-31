package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.serialization.Dynamic;
import io.netty.buffer.ByteBuf;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelVersion;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.LoggerFactory;

/**
 * 中のワールドとして開けるワールドの棚（サーバー。どのスレッドからでも）。1 人遊びでは自分のセーブ、専用サーバーではサーバーのフォルダーの {@link #FOLDER} の中。
 * 開いてよいかは {@code level.dat} だけを読んで決める。元のワールドには何も書かない。
 */
final class Shelf {
    /** 専用サーバーで、開けるワールドを置くフォルダー。 */
    static final String FOLDER = "mcworld-worlds";
    /** 一覧に載せる数の上限。 */
    static final int MOST = 200;
    private static final int LONGEST = 80;
    /** {@code level.dat} の形の番号（1.2 からずっと同じ。前の物は、別の変換が要る）。 */
    private static final int ANVIL = 19133;
    /** MOD の一覧に載るが、ブロックを足さない物（Minecraft と、MOD を動かす土台）。 */
    private static final List<String> LOADERS = List.of("minecraft", "neoforge", "forge", "FML", "fml", "mcp");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.ROOT);

    /**
     * 一覧の 1 行。画面に出す言葉は、サーバーが作る。
     *
     * @param id      フォルダーの名前（選ぶときに送り返す）
     * @param about   遊び方・版・最後に遊んだとき
     * @param note    開けるが、元と違う所（無ければ空）
     * @param refusal 開けない理由（開ければ空）
     * @param copied  もうコピーしてあり、選ぶとコピーの続きになる
     */
    record Row(String id, String name, String about, String note, String refusal, boolean copied) {
        static final StreamCodec<ByteBuf, Row> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Row::id, ByteBufCodecs.STRING_UTF8, Row::name, ByteBufCodecs.STRING_UTF8, Row::about,
                ByteBufCodecs.STRING_UTF8, Row::note, ByteBufCodecs.STRING_UTF8, Row::refusal, ByteBufCodecs.BOOL, Row::copied, Row::new);
    }

    /**
     * {@code level.dat} を見て決めたこと。
     *
     * @param refusal 開けない理由（開ければ null）
     * @param older   今より古い版で保存した。開くと今の版に変わり、戻せない
     */
    record Look(String name, String version, String about, String note, @Nullable String refusal, boolean older, long played) {
        private static Look bad(String name, String why) { return new Look(name, "", "", "", why, false, 0); }

        private Look refuse(String why) { return new Look(name, version, about, note, why, older, played); }
    }

    private Shelf() {}

    // ------------------------------------------------------------------ 置き場所

    /** 今のワールドのフォルダー。 */
    private static Path here(MinecraftServer server) { return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize(); }

    static Path root(MinecraftServer server) { return server.isSingleplayer() ? here(server).getParent() : server.getServerDirectory().toAbsolutePath().normalize().resolve(FOLDER); }

    /** コピーの置き場所（今のワールドの中。いつもの中のワールドの隣）。 */
    static Path copies(MinecraftServer server) { return InnerWorld.folder(server).resolveSibling("copies"); }

    /** コピー途中の物の置き場所（{@link #copies} と同じディスクの中。名前を替えるだけで移せる）。 */
    static Path work(MinecraftServer server) { return InnerWorld.folder(server).resolveSibling("copying"); }

    /** 棚にあるワールドのフォルダー（遊んでいるワールド自身は除く）。 */
    private static List<Path> folders(MinecraftServer server) throws IOException {
        Path root = root(server), here = here(server);
        if (!Files.isDirectory(root)) return List.of();
        try (Stream<Path> all = Files.list(root)) {
            return all.filter(p -> Files.isRegularFile(p.resolve(WorldFile.NAME)) && !same(p, here)).toList();
        }
    }

    private static boolean same(Path a, Path b) {
        try {
            return Files.isSameFile(a, b);
        } catch (IOException e) {
            return true; // 確かめられない物は載せない
        }
    }

    /** 一覧の中の、名前が {@code id} の物（無ければ null）。{@code id} はクライアントの申告なので、パスには使わず、棚にある名前と比べるだけにする。 */
    @Nullable
    static Path find(MinecraftServer server, String id) throws IOException {
        for (Path p : folders(server)) if (p.getFileName().toString().equals(id)) return p;
        return null;
    }

    /** 一覧。最後に遊んだ順。 */
    static List<Row> rows(MinecraftServer server) throws IOException {
        record Seen(Path at, Look look) { }
        List<Seen> all = new ArrayList<>();
        for (Path p : folders(server)) all.add(new Seen(p, look(p, server)));
        all.sort(Comparator.comparingLong((Seen s) -> s.look.played).reversed().thenComparing(s -> s.at.getFileName().toString()));
        return all.stream().limit(MOST).map(s -> {
            String id = s.at.getFileName().toString();
            return new Row(id, s.look.name, s.look.about, s.look.note, s.look.refusal == null ? "" : s.look.refusal, Files.isRegularFile(copies(server).resolve(id).resolve(WorldFile.NAME)));
        }).toList();
    }

    // ------------------------------------------------------------------ 開いてよいか

    /** {@code folder} のワールドを見る。 */
    static Look look(Path folder, MinecraftServer server) {
        String id = folder.getFileName().toString();
        try {
            if (Files.isSymbolicLink(folder) || Files.isSymbolicLink(folder.resolve(WorldFile.NAME))) return Look.bad(id, "リンクなので開けません");
            Look l = look(id, WorldFile.read(folder), server, k -> ModList.get().isLoaded(k));
            return l.refusal == null && locked(folder) ? l.refuse("ほかで開いています") : l;
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger(McWorld.NAMESPACE).warn("{} の level.dat を読めない", folder, e);
            return Look.bad(id, "level.dat を読めません");
        }
    }

    /** @param loaded その ID の MOD が、今入っているか */
    static Look look(String id, CompoundTag root, MinecraftServer server, Predicate<String> loaded) {
        CompoundTag raw = root.getCompound("Data");
        LevelVersion v = LevelVersion.parse(new Dynamic<>(net.minecraft.nbt.NbtOps.INSTANCE, raw));
        var now = SharedConstants.getCurrentVersion().getDataVersion();
        int saved = Math.max(NbtUtils.getDataVersion(raw, -1), v.minecraftVersion().getVersion()); // 1.9 より前は、どちらも書いていない
        String name = cut(raw.getString("LevelName").isBlank() ? id : raw.getString("LevelName")), version = v.minecraftVersionName().isEmpty() ? "1.8 以前" : cut(v.minecraftVersionName());
        String mode = raw.getBoolean("hardcore") ? "ハードコア" : switch (GameType.byId(raw.getInt("GameType"))) {
            case SURVIVAL -> "サバイバル";
            case CREATIVE -> "クリエイティブ";
            case ADVENTURE -> "アドベンチャー";
            case SPECTATOR -> "スペクテイター";
        };
        String about = mode + " ・ " + version + (v.lastPlayed() > 0 ? " ・ " + DATE.format(Instant.ofEpochMilli(v.lastPlayed()).atZone(ZoneId.systemDefault())) : "");
        Look l = new Look(name, version, about, "", null, saved < now.getVersion(), v.lastPlayed());
        if (saved > now.getVersion()) return l.refuse("今より新しい Minecraft（" + version + "）で保存したワールドです");
        if (!now.isCompatible(v.minecraftVersion())) return l.refuse("別の系統の Minecraft（" + version + "）で保存したワールドです");
        if (v.levelDataVersion() != ANVIL) return l.refuse("古すぎる形のワールドです。一度、ふつうに開いて変換してください");
        List<String> missing = missing(root, loaded);
        if (!missing.isEmpty()) return l.refuse("今入っていない MOD を使っています: " + names(missing));
        Dynamic<?> d = WorldFile.fixed(root, server.getFixerUpper());
        Terrain t = Terrain.read(d, server.registryAccess());
        if (!t.unknown().isEmpty()) return l.refuse("今のワールドに無い地形の作り方を使っています: " + names(t.unknown()));
        return new Look(name, version, about, note(d, t, server), null, l.older, l.played);
    }

    /** {@code root} の MOD の一覧（{@code fml} の {@code LoadingModList}。1.12 までは {@code FML} の {@code ModList}）のうち、入っていない物。 */
    static List<String> missing(CompoundTag root, Predicate<String> loaded) {
        return Stream.concat(root.getCompound("fml").getList("LoadingModList", Tag.TAG_COMPOUND).stream(), root.getCompound("FML").getList("ModList", Tag.TAG_COMPOUND).stream())
                .map(t -> ((CompoundTag) t).getString("ModId")).filter(k -> !k.isEmpty() && !LOADERS.contains(k) && !loaded.test(k)).distinct().sorted().toList();
    }

    /** 開けるが、元と違う所。 */
    private static String note(Dynamic<?> d, Terrain t, MinecraftServer server) {
        List<String> all = new ArrayList<>(), packs = packs(LevelStorageSource.readDataConfig(d).dataPacks().getEnabled(), server.getWorldData().getDataConfiguration().dataPacks().getEnabled());
        if (!packs.isEmpty()) all.add("データパックは読みません（レシピと戦利品は、今のワールドの物になります）: " + names(packs));
        List<String> more = d.get("WorldGenSettings").get("dimensions").asMapOpt().result().stream().flatMap(m -> m).map(e -> e.getFirst().asString("")).filter(k -> Terrain.THREE.stream().noneMatch(x -> x.location().toString().equals(k))).sorted().toList();
        if (!more.isEmpty()) all.add("この次元へは行けません: " + names(more));
        if (t.options().generateStructures() && !server.getWorldData().worldGenOptions().generateStructures()) all.add("新しい所には、村などの構造物が出ません（今のワールドが、作らない設定のため）");
        return String.join("。", all);
    }

    /** {@code theirs} のデータパックのうち、{@code ours} で働いていない物。MOD が持つ物は、MOD の一覧で見ているので数えない。 */
    static List<String> packs(List<String> theirs, List<String> ours) { return theirs.stream().filter(k -> !ours.contains(k) && !k.equals("vanilla") && !k.startsWith("mod_") && !k.startsWith("mod/") && !k.startsWith("mod:")).toList(); }

    /** ほかの Minecraft が開いているか。 */
    private static boolean locked(Path folder) throws IOException {
        try {
            return DirectoryLock.isLocked(folder);
        } catch (IllegalStateException e) { // この Minecraft が開いている
            return true;
        }
    }

    private static String names(List<String> all) { return cut(String.join("、", all.subList(0, Math.min(5, all.size())))) + (all.size() > 5 ? " ほか " + (all.size() - 5) : ""); }

    private static String cut(String s) { return s.length() <= LONGEST ? s : s.substring(0, LONGEST) + "…"; }
}
