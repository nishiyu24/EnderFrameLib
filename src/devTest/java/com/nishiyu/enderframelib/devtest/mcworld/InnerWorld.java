package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundChangeDifficultyPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundUpdateRecipesPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 中の世界（3 つの次元 {@link InnerLevels}）と、そこにいるプレイヤーの持ち主（サーバーのスレッドだけ）。人が入ると開き、全員が出ると保存して閉じる。
 *
 * <p>中のプレイヤーは本物の {@link ServerPlayer} だが、サーバーのプレイヤーの一覧には載せない（{@code /list}・タブ・外の保存に出ない）。Minecraft は
 * 音・ピストン・天気などを「一覧の中の、同じ名前の次元にいる人」に送り、門や復活の行き先を次元の表から引くので、中の処理の間だけ、一覧を中の人だけに、
 * 表を中の次元に替える（{@link #inside}）。逆に、中の死亡や進捗の知らせも外の人には届かない。</p>
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class InnerWorld {
    private static final Logger LOG = LoggerFactory.getLogger(McWorld.NAMESPACE);
    /** 1 人が 1 刻みに処理させてよいパケットの数と、処理を待たせてよい大きさ。 */
    private static final int PACKETS = 400, BACKLOG = 2 << 20;
    /** 1 人のパケットに 1 度に使ってよい時間（ns）。残りは次の刻みに回す。 */
    private static final long HANDLING = 10_000_000;
    /** 閉じるときに 1 刻みで使う時間と、外のワールドを終えるときに閉じ切るのを待つ長さ（ns）。 */
    private static final long CLOSING = 10_000_000, SHUT = 30_000_000_000L;
    private static final String REFUSED = "中の世界に入る権限がありません", TAKEN = "ほかの人が遊んでいます", ELSEWHERE = "別のモニターで遊んでいます", HURT = "傷ついたので、中の世界から出ました", UNFIT = "今は遊べません";
    /** モニターで続けられない理由（クライアントも同じ言葉を使う）。 */
    static final String BROKEN = "モニターが映っていません", FAR = "モニターから離れました";
    /** モニターで遊び始められる・続けられる遠さの、手の届く長さへの足し分（Minecraft の、ブロックを使うとき・容れ物を開いたままにするときと同じ）。 */
    static final double REACH = 1, STAY = 4;
    /** {@code level.dat} の、{@link #creative} の欄（{@code Data} の隣）。 */
    private static final String CREATIVE = "mcworldCreative";

    /** 計測: 中の世界に使った刻みの数と時間（ns）、刻みの合間にした塊の仕事の時間（ns）、送った・受けた大きさ。 */
    record Cost(long ticks, long nanos, long chunks, long down, long up) { }

    /** 遊んでいるモニター。 */
    private record Seat(ResourceKey<Level> level, Face face) {
        /** {@code p} がここで遊べない理由（遊べれば null）。サーバーが見えている物だけで決める。 */
        @Nullable
        String lost(ServerPlayer p, double slack) {
            if (!p.isAlive() || p.isSpectator()) return UNFIT;
            Monitor m = p.level().dimension() == level ? Monitor.at(p.level(), face.master()) : null;
            if (m == null || !m.face().equals(face)) return BROKEN;
            return face.reaches(p.getEyePosition(), p.blockInteractionRange() + slack) ? null : FAR;
        }
    }

    private static final class Guest {
        final UUID outer;
        /** 遊んでいるモニター（画面で遊んでいれば null）。 */
        @Nullable
        final Seat seat;
        final Wire wire;
        final GuestLink link;
        int handled;

        Guest(UUID outer, @Nullable Seat seat, Wire wire, GuestLink link) {
            this.outer = outer;
            this.seat = seat;
            this.wire = wire;
            this.link = link;
        }
    }

    @Nullable
    private static InnerWorld open;

    private final MinecraftServer server;
    private final PlayerList list;
    private final Path folder;
    private final InnerLevels levels;
    private final Map<UUID, Guest> guests = new LinkedHashMap<>();
    private boolean inside;
    /** この世界で、誰かが 1 度でもクリエイティブになったか（{@link Gate} が見る。サバイバルに戻しても消えない）。 */
    boolean creative;
    /** 誰かが出た後、受け渡しチェストの中身をまだ書いていないかもしれない。 */
    private boolean left;
    private long ticks, nanos, chunks;

    // ------------------------------------------------------------------ 開く

    private InnerWorld(MinecraftServer server) throws IOException {
        long t0 = System.nanoTime(), t1;
        this.server = server;
        this.list = server.getPlayerList();
        folder = folder(server);
        LevelStorageAccess storage = LevelStorageSource.createDefault(folder.getParent()).createAccess(folder.getFileName().toString());
        try {
            PrimaryLevelData data = readData();
            GameType type = data.getGameType();
            levels = new InnerLevels(this, server, storage, data);
            data.setGameType(type); // 専用サーバーでは、次元を作ると外の遊び方で上書きされる
            t1 = System.nanoTime();
            inside(() -> {
                levels.loaded();
                if (data.isInitialized()) return;
                ServerParts.spawn(levels.overworld(), data);
                data.setInitialized(true);
            });
        } catch (IOException | RuntimeException e) {
            storage.safeClose();
            throw e;
        }
        LOG.info("中の世界を開いた: 次元 {} ms、初めの場所 {} ms、種 {}", (t1 - t0) / 1_000_000, (System.nanoTime() - t1) / 1_000_000, data().worldGenOptions().seed());
    }

    /** 中の世界のフォルダー。並びは普通のセーブと同じ（ネザーは {@code DIM-1}、エンドは {@code DIM1}）。 */
    static Path folder(MinecraftServer server) {
        return DimensionType.getStorageFolder(ResourceKey.create(Registries.DIMENSION, OldName.NAME), server.getWorldPath(LevelResource.ROOT)).normalize();
    }

    private PrimaryLevelData data() { return levels.overworld().data(); }

    InnerLevels levels() { return levels; }

    /** 本物の {@code level.dat} と同じ形で、次元のフォルダーに置く。 */
    private PrimaryLevelData readData() throws IOException {
        var config = server.getWorldData().getDataConfiguration();
        Path file = folder.resolve("level.dat");
        if (!Files.isRegularFile(file)) {
            LevelSettings settings = new LevelSettings(McWorld.NAMESPACE, GameType.SURVIVAL, false, Difficulty.NORMAL, false, new GameRules(), config);
            return new PrimaryLevelData(settings, new WorldOptions(Long.getLong("mcworld.innerSeed", WorldOptions.randomSeed()), true, false), PrimaryLevelData.SpecialWorldProperty.NONE, Lifecycle.stable());
        }
        CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()), tag = root.getCompound("Data");
        creative = root.getBoolean(CREATIVE);
        Dynamic<?> d = DataFixTypes.LEVEL.updateToCurrentVersion(server.getFixerUpper(), new Dynamic<>(NbtOps.INSTANCE, tag), NbtUtils.getDataVersion(tag, -1));
        WorldOptions options = WorldOptions.CODEC.codec().parse(d.get("WorldGenSettings").orElseEmptyMap()).getOrThrow();
        return PrimaryLevelData.parse(d, LevelSettings.parse(d, config), PrimaryLevelData.SpecialWorldProperty.NONE, options, Lifecycle.stable());
    }

    boolean isEmpty() { return guests.isEmpty(); }

    boolean isInside() { return inside; }

    // ------------------------------------------------------------------ 中の処理の間だけの一覧

    /** 中の処理をする。その間だけ、サーバーのプレイヤーの一覧は中の人だけに、次元の表は中の 3 つの次元になる。 */
    private void inside(Runnable task) {
        if (inside) {
            task.run();
            return;
        }
        long t0 = System.nanoTime();
        List<ServerPlayer> roster = ServerParts.roster(list), outer = List.copyOf(roster);
        inside = true;
        roster.clear();
        for (Guest g : guests.values()) roster.add(g.link.player);
        levels.swap();
        try {
            task.run();
        } finally {
            levels.restore();
            for (ServerPlayer p : roster) if (p.level() instanceof InnerLevel) ServerParts.unlist(list, p.getUUID());
            roster.clear();
            for (ServerPlayer p : outer) if (!p.hasDisconnected()) roster.add(p);
            inside = false;
            nanos += System.nanoTime() - t0;
        }
    }

    /** {@link #inside} の処理が落ちたら、全員を出して中の世界だけを閉じる（外のサーバーは止めない）。 */
    private void safely(Runnable task) {
        try {
            inside(task);
        } catch (RuntimeException e) {
            LOG.error("中の世界が落ちた", e);
            for (Guest g : List.copyOf(guests.values())) leave(g, "中の世界の処理が落ちました（ログを見てください）");
        }
    }

    void guard(Runnable task) {
        safely(task);
        guests.values().forEach(this::flush);
    }

    /** 刻みの合間に、溜まった塊の仕事をする。時間が来て、まだ残っていれば true。 */
    boolean work(long until) {
        if (open != this) return false;
        boolean[] more = {false};
        long before = nanos;
        safely(() -> more[0] = levels.work(until));
        chunks += nanos - before;
        nanos = before;
        return more[0];
    }

    private void flush(Guest g) {
        ServerPlayer outer = list.getPlayer(g.outer);
        if (outer != null) g.wire.drain(b -> PacketDistributor.sendToPlayer(outer, new Tunnel.Down(b)));
    }

    // ------------------------------------------------------------------ 入る・出る

    /** 入ってよい人: 1 人遊びの持ち主か、命令を使える人。 */
    private static boolean allowed(ServerPlayer p) { return p.server.isSingleplayerOwner(p.getGameProfile()) || p.hasPermissions(2); }

    private static void refuse(ServerPlayer outer, String why) { PacketDistributor.sendToPlayer(outer, new Tunnel.Shut(why)); }

    /**
     * 中の世界へ入る・出る。
     *
     * @param at 遊ぶモニターの左下のブロック（画面で遊ぶなら null）。クライアントの申告なので、信じるのは「どれか」だけ
     */
    static void ask(ServerPlayer outer, boolean enter, @Nullable BlockPos at) {
        if (outer.connection instanceof GuestLink) return; // 中の中へは入れない
        Guest g = open == null ? null : open.guests.get(outer.getUUID());
        if (!enter) {
            if (g != null) open.leave(g, null);
            return;
        }
        if (g != null) {
            if (at != null && (g.seat == null || !g.seat.face.master().equals(at))) refuse(outer, ELSEWHERE);
            return;
        }
        Monitor monitor = at == null ? null : Monitor.at(outer.level(), at);
        Seat seat = monitor == null ? null : new Seat(outer.level().dimension(), monitor.face());
        String why = !allowed(outer) ? REFUSED : at == null ? null : seat == null ? BROKEN : seat.lost(outer, REACH);
        if (why == null && seat != null && open != null && open.guests.values().stream().anyMatch(o -> seat.equals(o.seat))) why = TAKEN;
        if (why != null) {
            refuse(outer, why);
            return;
        }
        try {
            if (open == null) open = new InnerWorld(outer.server);
            open.inside(() -> open.enter(outer, seat));
            open.flush(open.guests.get(outer.getUUID()));
            if (monitor != null) monitor.player(outer.getGameProfile().getName());
        } catch (IOException | RuntimeException e) {
            LOG.error("{} を中の世界に入れられない", outer.getScoreboardName(), e);
            refuse(outer, "中の世界を開けません: " + e.getMessage());
        }
    }

    /**
     * {@code PlayerList#placeNewPlayer} と同じ順で参加させる。あちらは、外のフォルダーから読み、外のオーバーワールドへ出し、外の全員へ知らせるので使えない。
     * 参加の催し（{@code PlayerLoggedInEvent}・{@code OnDatapackSyncEvent}）は送らない。
     */
    private void enter(ServerPlayer outer, @Nullable Seat seat) {
        long t0 = System.nanoTime();
        GameProfile name = Tunnel.inner(outer.getGameProfile());
        var type = outer.connection.getConnectionType();
        ServerPlayer p = new ServerPlayer(server, levels.overworld(), name, outer.clientInformation());
        CompoundTag saved = load(p);
        InnerLevel level = levels.overworld();
        if (saved == null) {
            saved = new CompoundTag();
            saved.putInt("playerGameType", data().getGameType().getId());
        } else {
            level = levels.get(DimensionType.parseLegacy(new Dynamic<>(NbtOps.INSTANCE, saved.get("Dimension"))).result().orElse(Level.OVERWORLD));
        }
        p.setServerLevel(level);
        p.loadGameTypes(saved);
        if (p.isCreative()) creative();
        Wire wire = new Wire(PacketFlow.SERVERBOUND, Tunnel.DOWN, server.registryAccess(), type, outer.connection.getConnection());
        Guest[] me = new Guest[1];
        GuestLink link = new GuestLink(server, wire, p, new CommonListenerCookie(name, 0, outer.clientInformation(), false, type), why -> leave(me[0], why));
        me[0] = new Guest(outer.getUUID(), seat, wire, link);
        GameRules rules = level.getGameRules();
        var data = level.getLevelData();
        link.send(new ClientboundLoginPacket(p.getId(), data.isHardcore(), server.levelKeys(), list.getMaxPlayers(), list.getViewDistance(), list.getSimulationDistance(),
                rules.getBoolean(GameRules.RULE_REDUCEDDEBUGINFO), !rules.getBoolean(GameRules.RULE_DO_IMMEDIATE_RESPAWN), rules.getBoolean(GameRules.RULE_LIMITED_CRAFTING),
                p.createCommonSpawnInfo(level), false));
        link.send(new ClientboundChangeDifficultyPacket(data.getDifficulty(), data.isDifficultyLocked()));
        link.send(new ClientboundPlayerAbilitiesPacket(p.getAbilities()));
        link.send(new ClientboundSetCarriedItemPacket(p.getInventory().selected));
        link.send(new ClientboundUpdateRecipesPacket(server.getRecipeManager().getOrderedRecipes()));
        list.sendPlayerPermissionLevel(p);
        p.getStats().markAllDirty();
        p.getRecipeBook().sendInitialRecipeBook(p);
        link.teleport(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
        List<ServerPlayer> roster = ServerParts.roster(list);
        link.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(roster));
        roster.add(p);
        guests.put(outer.getUUID(), me[0]);
        list.broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(p)));
        list.sendLevelInfo(p, level);
        level.addNewPlayer(p);
        list.sendActivePlayerEffects(p);
        p.initInventoryMenu();
        LOG.info("{} が中の世界に入った（{} ms）: {}", name.getName(), (System.nanoTime() - t0) / 1_000_000, p.position());
    }

    private void leave(Guest g, @Nullable String why) {
        if (guests.remove(g.outer) == null) return;
        ServerPlayer p = g.link.player;
        inside(() -> {
            p.doCloseContainer(); // つまんでいる物と、作る枠の物は、地面でなく持ち物へ戻す
            p.disconnect();
            p.stopRiding();
            write(p);
            p.serverLevel().removePlayerImmediately(p, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            p.getAdvancements().stopListening();
            list.broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(p.getUUID())));
        });
        left = true;
        ServerParts.forget(list, p.getUUID());
        g.wire.disconnect(Component.empty());
        var at = g.seat == null ? null : levels.outer(g.seat.level);
        Monitor monitor = at == null ? null : Monitor.at(at, g.seat.face.master());
        if (monitor != null) monitor.player(null);
        ServerPlayer outer = list.getPlayer(g.outer);
        if (outer != null && why != null) refuse(outer, why);
        LOG.info("{} が中の世界から出た: {}", p.getScoreboardName(), why == null ? "自分で" : why);
    }

    // ------------------------------------------------------------------ 届いた荷と、1 刻み

    /** クライアントから届いた荷。中身は信用せず、大きさと数を限って、本物の受け手に検査させる。 */
    static void up(ServerPlayer outer, byte[] bytes) {
        Guest g = open == null ? null : open.guests.get(outer.getUUID());
        if (g == null) return;
        if (g.wire.waiting() + bytes.length > BACKLOG) {
            open.leave(g, "送る量が多すぎます");
            return;
        }
        g.wire.receive(bytes);
        open.guard(() -> open.handle(g));
    }

    private void handle(Guest g) {
        try {
            g.handled += g.wire.deliver(PACKETS - g.handled, System.nanoTime() + HANDLING);
        } catch (RuntimeException e) {
            LOG.warn("{} から読めないパケットが届いた", g.link.player.getScoreboardName(), e);
            leave(g, "読めないパケットを送りました");
        }
    }

    private void tick(BooleanSupplier time) {
        for (Guest g : List.copyOf(guests.values())) {
            ServerPlayer outer = list.getPlayer(g.outer);
            String why = outer == null || !allowed(outer) ? REFUSED : g.seat == null ? null : g.seat.lost(outer, STAY); // 入った後に権限を取り上げられた人と、モニターから離れた人
            if (why != null) leave(g, why);
        }
        settle();
        if (guests.isEmpty()) {
            closing();
            return;
        }
        ticks++;
        guard(() -> {
            levels.tick(time);
            for (Guest g : List.copyOf(guests.values())) {
                g.handled = 0;
                handle(g);
                if (server.getTickCount() % 20 == 0) {
                    Level level = g.link.player.level();
                    g.link.send(new ClientboundSetTimePacket(level.getGameTime(), level.getDayTime(), level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)));
                }
                InnerLevel.stay(g.link.player);
                g.wire.tick();
                if (guests.containsKey(g.outer)) g.link.chunkSender.sendNextChunks(g.link.player);
            }
        });
    }

    /** 誰もいない: 塊を下ろし切るまで少しずつ進め、保存して閉じる。 */
    private void closing() {
        boolean[] done = {false};
        inside(() -> done[0] = levels.unload(System.nanoTime() + CLOSING));
        if (!done[0]) return;
        long t0 = System.nanoTime();
        inside(() -> {
            levels.save(true);
            writeData();
            try {
                levels.close();
            } catch (IOException e) {
                LOG.error("中の世界を閉じられない", e);
            }
        });
        open = null;
        LOG.info("中の世界を閉じた（{} ms）", (System.nanoTime() - t0) / 1_000_000);
    }

    // ------------------------------------------------------------------ 保存（中の世界のフォルダーの中だけ）

    private void save() {
        inside(() -> levels.save(false));
        writeData();
        for (Guest g : guests.values()) write(g.link.player);
    }

    private void writeData() {
        data().setWorldBorder(levels.overworld().getWorldBorder().createSettings());
        CompoundTag root = new CompoundTag();
        root.put("Data", data().createTag(server.registryAccess(), null));
        root.putBoolean(CREATIVE, creative);
        write(root, folder.resolve("level.dat"));
    }

    /**
     * 出た人の持ち物は、もう書いてある。受け渡しチェストの中身と、その向こうの外の世界が前の保存のままだと、ここでゲームが落ちたときに物が増えるか消えるので、
     * 自動保存と同じ手順で全てを書く（中身が前の保存から変わっていなければ、何もしない）。
     */
    private void settle() {
        if (!left) return;
        left = false;
        if (!Gate.Store.of(server).isDirty()) return;
        long t0 = System.nanoTime();
        server.saveEverything(true, false, false);
        LOG.info("受け渡しチェストの中身と、両方の世界を保存した（{} ms）", (System.nanoTime() - t0) / 1_000_000);
    }

    private void creative() {
        if (creative) return;
        creative = true;
        writeData(); // 人の持ち物だけが先に書かれると、落ちたときに印が無くなる
    }

    private Path file(ServerPlayer p) { return folder.resolve("playerdata").resolve(p.getStringUUID() + ".dat"); }

    private void write(ServerPlayer p) { write(p.saveWithoutId(new CompoundTag()), file(p)); }

    private static void write(CompoundTag tag, Path to) {
        try {
            Files.createDirectories(to.getParent());
            Path part = Files.createTempFile(to.getParent(), "mcworld", ".part");
            NbtIo.writeCompressed(tag, part);
            Util.safeReplaceFile(to, part, to.resolveSibling(to.getFileName() + "_old"));
        } catch (IOException e) {
            LOG.error("{} を保存できない", to, e);
        }
    }

    /** 保存した中のプレイヤーを読む。無ければ null。読めないファイルは上書きせず、入らせない。 */
    @Nullable
    private CompoundTag load(ServerPlayer p) {
        Path f = file(p);
        if (!Files.isRegularFile(f)) return null;
        try {
            CompoundTag t = OldName.fix(NbtIo.readCompressed(f, NbtAccounter.unlimitedHeap()));
            t = DataFixTypes.PLAYER.updateToCurrentVersion(server.getFixerUpper(), t, NbtUtils.getDataVersion(t, -1));
            p.load(t);
            return t;
        } catch (IOException e) {
            throw new IllegalStateException(f + " を読めません", e);
        }
    }

    // ------------------------------------------------------------------ 命令

    /** 中の世界の命令（{@link InnerCommand} が確かめた後に呼ぶ）。{@code source} が人なら、中のその人として、そうでなければ中の初めの場所で実行する。 */
    static void command(CommandSourceStack source, String line) {
        InnerWorld w = open;
        ServerPlayer outer = source.getPlayer(), me = outer == null ? null : player(outer.getUUID());
        if (w == null || outer != null && me == null) return; // 頼んだ後に出た
        CommandSourceStack weak = source.withPermission(InnerCommand.LEVEL);
        InnerLevel first = w.levels.overworld();
        CommandSourceStack as = me == null ? weak.withLevel(first).withPosition(first.getSharedSpawnPos().getBottomCenter())
                : weak.withEntity(me).withLevel(me.serverLevel()).withPosition(me.position()).withRotation(me.getRotationVector());
        w.guard(() -> w.server.getCommands().performPrefixedCommand(as, line));
    }

    // ------------------------------------------------------------------ 催し

    @SubscribeEvent static void onTick(ServerTickEvent.Post e) { if (open != null) open.tick(e::hasTime); }

    /** 外の世界が保存されるとき（自動保存・{@code /save-all}）に、中の世界も保存する。 */
    @SubscribeEvent static void onSave(LevelEvent.Save e) { if (open != null && !open.inside && e.getLevel() == open.server.overworld()) open.save(); }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        Guest g = open == null ? null : open.guests.get(e.getEntity().getUUID());
        if (g != null) open.leave(g, null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onGameMode(PlayerEvent.PlayerChangeGameModeEvent e) { if (e.getNewGameMode() == GameType.CREATIVE && e.getEntity().level() instanceof InnerLevel l) l.owner().creative(); }

    /** モニターで遊んでいる人は、外の体を守れない。傷ついたら出す。 */
    @SubscribeEvent
    static void onHurt(LivingDamageEvent.Post e) {
        Guest g = open == null ? null : open.guests.get(e.getEntity().getUUID());
        if (g != null && g.seat != null) open.leave(g, HURT);
    }

    @SubscribeEvent
    static void onStopping(ServerStoppingEvent e) { shut(); }

    /** 全員を出し、閉じ切る。Minecraft に任せると、時間を限らずに塊を下ろすので止まりうる（{@link #closing}）。 */
    static void shut() {
        InnerWorld w = open;
        if (w == null) return;
        for (Guest g : List.copyOf(w.guests.values())) w.leave(g, null);
        w.settle();
        long until = System.nanoTime() + SHUT;
        while (open == w && System.nanoTime() < until) {
            w.closing();
            w.work(System.nanoTime() + CLOSING);
            Thread.yield();
        }
        if (open == w) LOG.warn("中の世界を閉じ切れないまま、外のワールドを終える");
    }

    @SubscribeEvent static void onStopped(ServerStoppedEvent e) { open = null; }

    // ------------------------------------------------------------------ 引く・計測

    /** 中のプレイヤー {@code inner} の、外の人（中の世界にいる人でなければ null）。 */
    @Nullable
    static UUID outer(Player inner) {
        if (open != null) for (Guest g : open.guests.values()) if (g.link.player == inner) return g.outer;
        return null;
    }

    /** 開いている中の世界のオーバーワールド（無ければ null）。 */
    @Nullable static InnerLevel level() { return open == null ? null : open.levels.overworld(); }

    /** 外の世界のオーバーワールド（中の処理の間でも）。 */
    static ServerLevel outside(MinecraftServer server) { return open == null ? server.overworld() : open.levels.outer(Level.OVERWORLD); }

    /** 外のプレイヤー {@code outer} の、中のプレイヤー（いなければ null）。 */
    @Nullable
    static ServerPlayer player(UUID outer) {
        Guest g = open == null ? null : open.guests.get(outer);
        return g == null ? null : g.link.player;
    }

    /** 開いていなければ null。 */
    @Nullable
    static Cost cost() {
        if (open == null) return null;
        long down = 0, up = 0;
        for (Guest g : open.guests.values()) {
            down += g.wire.sentBytes();
            up += g.wire.receivedBytes();
        }
        return new Cost(open.ticks, open.nanos, open.chunks, down, up);
    }
}
