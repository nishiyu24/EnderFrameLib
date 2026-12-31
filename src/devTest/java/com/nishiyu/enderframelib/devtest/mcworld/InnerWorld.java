package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Dynamic;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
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
 * 中のワールド（3 つの次元 {@link InnerLevels}）と、そこにいるプレイヤーの持ち主（サーバーのスレッドだけ）。人が入ると開き、全員が出ると保存して閉じる。
 *
 * <p>中のプレイヤーは本物の {@link ServerPlayer} だが、サーバーのプレイヤーの一覧には載せない（{@code /list}・タブ・外の保存に出ない）。Minecraft は
 * 音・ピストン・天気などを「一覧の中の、同じ名前の次元にいる人」に送り、ポータルや復活の行き先を次元の表から引くので、中の処理の間だけ、一覧を中の人だけに、
 * 表を中の次元に替える（{@link #inside}）。逆に、中の死亡や進捗の知らせも外の人には届かない。</p>
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class InnerWorld {
    private static final Logger LOG = LoggerFactory.getLogger(McWorld.NAMESPACE);
    /** 1 人が 1 刻みに処理させてよいパケットの数と、処理を待たせてよい大きさ。 */
    private static final int PACKETS = 400, BACKLOG = 2 << 20;
    /** 1 人のパケットに 1 度に使ってよい時間（ns）。残りは次の刻みに回す。 */
    private static final long HANDLING = 10_000_000;
    /** 1 刻みに使ってよい時間（ns）。本物のサーバーの 1 刻みと同じ。 */
    private static final long TICK = 50_000_000;
    /** 閉じるときに 1 刻みで使う時間と、外のワールドを終えるときに閉じ切るのを待つ長さ（ns）。 */
    private static final long CLOSING = 10_000_000, SHUT = 30_000_000_000L;
    private static final String REFUSED = "中のワールドに入る権限がありません", TAKEN = "ほかの人が遊んでいます", ELSEWHERE = "別のモニターで遊んでいます", SAME = "同じ人の記録で、ほかの人が遊んでいます", HURT = "傷ついたので、中のワールドから出ました", UNFIT = "今は遊べません";
    /** モニターで続けられない理由（クライアントも同じ言葉を使う）。 */
    static final String BROKEN = "モニターが映っていません", FAR = "モニターから離れました";
    /** モニターで遊び始められる・続けられる遠さの、手の届く長さへの足し分（Minecraft の、ブロックを使うとき・容れ物を開いたままにするときと同じ）。 */
    static final double REACH = 1, STAY = 4;

    /** 計測: 中のワールドに使った刻みの数と時間（ns）、刻みの合間にした塊の仕事の時間（ns）、送った・受けた大きさ。 */
    record Cost(long ticks, long nanos, long chunks, long down, long up) { }

    /** 遊んでいるモニター。 */
    record Seat(ResourceKey<Level> level, Face face) {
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
        /** 中のワールドでの UUID と、ほかの MOD に見せる UUID（{@link #alias}）。 */
        final UUID inner, alias;
        /** 遊んでいるモニター（画面で遊んでいれば null）。 */
        @Nullable
        final Seat seat;
        final Wire wire;
        final GuestLink link;
        int handled;

        Guest(ServerPlayer outer, @Nullable Seat seat, Wire wire, GuestLink link) {
            this.outer = outer.getUUID();
            inner = link.player.getUUID();
            alias = inner.equals(this.outer) ? Tunnel.inner(outer.getGameProfile()).getId() : inner;
            this.seat = seat;
            this.wire = wire;
            this.link = link;
        }
    }

    @Nullable
    private static InnerWorld open;

    private final MinecraftServer server;
    private final PlayerList list;
    private final WorldFile file;
    private final Records records;
    private final InnerLevels levels;
    private final Map<UUID, Guest> guests = new LinkedHashMap<>();
    private boolean inside;
    /** {@code /mcworld run} の命令を実行している間か。 */
    private boolean commanded;
    /** 誰かが出た後、受け渡しチェストの中身をまだ書いていないかもしれない。 */
    private boolean left;
    private long ticks, nanos, chunks;

    // ------------------------------------------------------------------ 開く

    /** @param folder いつもの中のワールド（{@link #folder(MinecraftServer)}）か、ほかのワールドのコピー */
    private InnerWorld(MinecraftServer server, Path folder) throws IOException {
        long t0 = System.nanoTime(), t1;
        this.server = server;
        this.list = server.getPlayerList();
        LevelStorageAccess storage = LevelStorageSource.createDefault(folder.getParent()).createAccess(folder.getFileName().toString());
        try {
            file = new WorldFile(server, folder, !folder.equals(folder(server)));
            records = new Records(server, file);
            GameType type = file.data.getGameType();
            levels = new InnerLevels(this, server, storage, file);
            file.data.setGameType(type); // 専用サーバーでは、次元を作ると外の遊び方で上書きされる
            t1 = System.nanoTime();
            inside(() -> {
                levels.loaded();
                if (file.data.isInitialized()) return;
                ServerParts.spawn(levels.overworld(), file.data);
                file.data.setInitialized(true);
            });
        } catch (IOException | RuntimeException e) {
            storage.safeClose();
            throw e;
        }
        LOG.info("中のワールドを開いた: {}、次元 {} ms、初めの場所 {} ms、種 {}", folder.getFileName(), (t1 - t0) / 1_000_000, (System.nanoTime() - t1) / 1_000_000, file.terrain.options().seed());
    }

    /** いつもの中のワールドのフォルダー。並びは普通のセーブと同じ（ネザーは {@code DIM-1}、エンドは {@code DIM1}）。 */
    static Path folder(MinecraftServer server) {
        return DimensionType.getStorageFolder(ResourceKey.create(Registries.DIMENSION, OldName.NAME), server.getWorldPath(LevelResource.ROOT)).normalize();
    }

    /** 開いている中のワールドのフォルダー（無ければ null）。 */
    @Nullable static Path opened() { return open == null ? null : open.file.folder; }

    /** 中のワールドが開いていて、人がいるか（いなければ、閉じている途中）。 */
    static boolean busy() { return open != null && !open.guests.isEmpty(); }

    InnerLevels levels() { return levels; }

    WorldFile file() { return file; }

    boolean commanded() { return commanded; }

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
        inside = true;
        records.swap(guests.values().stream().map(g -> g.link.player).toList());
        levels.swap();
        try {
            task.run();
        } finally {
            levels.restore();
            records.restore();
            inside = false;
            nanos += System.nanoTime() - t0;
        }
    }

    /** {@link #inside} の処理が落ちたら、全員を出して中のワールドだけを閉じる（外のサーバーは止めない）。 */
    private void safely(Runnable task) {
        try {
            inside(task);
        } catch (RuntimeException e) {
            LOG.error("中のワールドが落ちた", e);
            for (Guest g : List.copyOf(guests.values())) leave(g, "中のワールドの処理が落ちました（ログを見てください）");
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
        ServerPlayer outer = records.outer(g.outer);
        if (outer != null) g.wire.drain(b -> PacketDistributor.sendToPlayer(outer, new Tunnel.Down(b)));
    }

    // ------------------------------------------------------------------ 入る・出る

    /** 入ってよい人: 1 人遊びの持ち主か、命令を使える人。 */
    static boolean allowed(ServerPlayer p) { return p.server.isSingleplayerOwner(p.getGameProfile()) || p.hasPermissions(2); }

    static void refuse(ServerPlayer outer, String why) { PacketDistributor.sendToPlayer(outer, new Tunnel.Shut(why)); }

    /** まだ入っていない {@code outer} が、今ここで遊び始められない理由（始められれば null）。 */
    @Nullable
    static String barred(ServerPlayer outer, @Nullable Seat seat) {
        String why = !allowed(outer) ? REFUSED : seat == null ? null : seat.lost(outer, REACH);
        return why == null && seat != null && open != null && open.guests.values().stream().anyMatch(o -> seat.equals(o.seat)) ? TAKEN : why;
    }

    /**
     * 中のワールドへ入る・出る。
     *
     * @param at   遊ぶモニターの左下のブロック（画面で遊ぶなら null）。クライアントの申告なので、信じるのは「どれか」だけ
     * @param pick 開くワールド。これも申告なので、{@link Visits} が棚と照らす
     */
    static void ask(ServerPlayer outer, boolean enter, @Nullable BlockPos at, Tunnel.Pick pick) {
        if (outer.connection instanceof GuestLink) return; // 中の中へは入れない
        Visits.forget(outer.getUUID());
        Guest g = open == null ? null : open.guests.get(outer.getUUID());
        if (!enter) {
            if (g != null) open.leave(g, null);
            return;
        }
        if (g != null) {
            if (at != null && (g.seat == null || !g.seat.face.master().equals(at)) || !pick.usual()) refuse(outer, ELSEWHERE);
            return;
        }
        Monitor monitor = at == null ? null : Monitor.at(outer.level(), at);
        Seat seat = monitor == null ? null : new Seat(outer.level().dimension(), monitor.face());
        String why = !allowed(outer) || at == null || seat != null ? barred(outer, seat) : BROKEN;
        if (why != null) refuse(outer, why);
        else Visits.ask(outer, seat, pick);
    }

    /** {@code outer} を、{@code folder} の中のワールドに入れる。ほかのワールドが開いていないことは、呼ぶ側が確かめてある。 */
    static void admit(ServerPlayer outer, @Nullable Seat seat, Path folder) {
        try {
            if (open == null) open = new InnerWorld(outer.server, folder);
            open.inside(() -> open.enter(outer, seat));
            open.flush(open.guests.get(outer.getUUID()));
            Monitor monitor = seat == null ? null : Monitor.at(outer.level(), seat.face.master());
            if (monitor != null) monitor.player(outer.getGameProfile().getName());
        } catch (IOException | RuntimeException e) {
            LOG.error("{} を中のワールドに入れられない", outer.getScoreboardName(), e);
            refuse(outer, "中のワールドを開けません: " + e.getMessage());
        }
    }

    /**
     * {@code PlayerList#placeNewPlayer} と同じ順で参加させる。あちらは、外のフォルダーから読み、外のオーバーワールドへ出し、外の全員へ知らせるので使えない。
     * 参加の催し（{@code PlayerLoggedInEvent}・{@code OnDatapackSyncEvent}）は送らない。
     */
    private void enter(ServerPlayer outer, @Nullable Seat seat) {
        long t0 = System.nanoTime();
        GameProfile name = records.name(outer);
        if (guests.values().stream().anyMatch(g -> g.inner.equals(name.getId()))) {
            refuse(outer, SAME);
            return;
        }
        var type = outer.connection.getConnectionType();
        records.prepare(name.getId());
        ServerPlayer p = new ServerPlayer(server, levels.overworld(), name, outer.clientInformation());
        CompoundTag saved;
        try {
            saved = records.load(outer, p);
        } catch (RuntimeException e) {
            records.forget(name.getId());
            throw e;
        }
        InnerLevel level = levels.overworld();
        if (saved == null) {
            saved = new CompoundTag();
            saved.putInt("playerGameType", file.data.getGameType().getId());
        } else {
            var at = DimensionType.parseLegacy(new Dynamic<>(NbtOps.INSTANCE, saved.get("Dimension"))).result().orElse(Level.OVERWORLD);
            level = levels.get(at);
            if (level.dimension() != at) p.moveTo(level.getSharedSpawnPos().getBottomCenter()); // MOD の次元にいた人。そこの座標のまま出すと、地面に埋まる
        }
        p.setServerLevel(level);
        p.loadGameTypes(saved);
        if (p.isCreative()) crowned();
        Wire wire = new Wire(PacketFlow.SERVERBOUND, Tunnel.DOWN, server.registryAccess(), type, outer.connection.getConnection());
        Guest[] me = new Guest[1];
        GuestLink link = new GuestLink(server, wire, p, new CommonListenerCookie(name, 0, outer.clientInformation(), false, type), why -> leave(me[0], why));
        me[0] = new Guest(outer, seat, wire, link);
        PacketDistributor.sendToPlayer(outer, new Tunnel.Named(name.getId(), name.getName()));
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
        link.send(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(list.getPlayers()));
        records.list(p);
        guests.put(outer.getUUID(), me[0]);
        list.broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(p)));
        list.sendLevelInfo(p, level);
        level.addNewPlayer(p);
        list.sendActivePlayerEffects(p);
        ride(p, level, saved);
        p.initInventoryMenu();
        if (file.copied) p.sendSystemMessage(Component.literal("コピーで開いています。ここで遊んだ分は、元のワールドには残りません"));
        LOG.info("{} が中のワールドに入った（{} ms）: {}", name.getName(), (System.nanoTime() - t0) / 1_000_000, p.position());
    }

    /** 乗り物に乗ったまま保存した人は、乗り物が（ブロックの側でなく）その人の記録の中にある。{@code PlayerList#placeNewPlayer} と同じ。 */
    private static void ride(ServerPlayer p, InnerLevel level, CompoundTag saved) {
        if (!saved.contains("RootVehicle", Tag.TAG_COMPOUND)) return;
        CompoundTag t = saved.getCompound("RootVehicle");
        Entity root = EntityType.loadEntityRecursive(t.getCompound("Entity"), level, e -> level.addWithUUID(e) ? e : null);
        if (root == null) return;
        UUID seat = t.hasUUID("Attach") ? t.getUUID("Attach") : root.getUUID();
        root.getSelfAndPassengers().filter(e -> e.getUUID().equals(seat)).findFirst().ifPresent(e -> p.startRiding(e, true));
    }

    private void leave(Guest g, @Nullable String why) {
        if (guests.remove(g.outer) == null) return;
        ServerPlayer p = g.link.player;
        p.setUUID(g.inner); // ほかの MOD の催しの途中で落ちたとき
        inside(() -> {
            p.doCloseContainer(); // つまんでいる物と、作る枠の物は、地面でなく持ち物へ戻す
            p.disconnect();
            if (records.write(p)) file.write(levels.overworld());
            Entity mount = p.getRootVehicle(); // 1 人で乗っている乗り物は、上の記録と一緒に書かれた（PlayerList#remove と同じ）
            boolean alone = mount != p && mount.hasExactlyOnePlayerPassenger();
            p.stopRiding();
            if (alone) mount.getPassengersAndSelf().forEach(e -> e.setRemoved(Entity.RemovalReason.UNLOADED_WITH_PLAYER));
            p.serverLevel().removePlayerImmediately(p, Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            records.forget(p.getUUID());
            list.broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(p.getUUID())));
        });
        left = true;
        g.wire.disconnect(Component.empty());
        var at = g.seat == null ? null : levels.outer(g.seat.level);
        Monitor monitor = at == null ? null : Monitor.at(at, g.seat.face.master());
        if (monitor != null) monitor.player(null);
        ServerPlayer outer = records.outer(g.outer);
        if (outer != null && why != null) refuse(outer, why);
        LOG.info("{} が中のワールドから出た: {}", p.getScoreboardName(), why == null ? "自分で" : why);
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
            ServerPlayer outer = records.outer(g.outer);
            String why = outer == null || !allowed(outer) ? REFUSED : g.seat == null ? null : g.seat.lost(outer, STAY); // 入った後に権限を取り上げられた人と、モニターから離れた人
            if (why != null) leave(g, why);
        }
        settle();
        if (guests.isEmpty()) {
            closing();
            return;
        }
        ticks++;
        // 外の残り時間だけに任せない: 休まずに刻むサーバー（GameTest）では何十秒も溜まり、作られている途中の塊が下ろす列に並び直す間、戻って来ない
        long until = System.nanoTime() + TICK;
        guard(() -> {
            levels.tick(() -> time.getAsBoolean() && System.nanoTime() < until);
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
            file.write(levels.overworld());
            try {
                levels.close();
            } catch (IOException e) {
                LOG.error("中のワールドを閉じられない", e);
            }
        });
        open = null;
        LOG.info("中のワールドを閉じた（{} ms）", (System.nanoTime() - t0) / 1_000_000);
    }

    // ------------------------------------------------------------------ 保存（中のワールドのフォルダーの中だけ）

    private void save() {
        inside(() -> {
            levels.save(false);
            for (Guest g : guests.values()) records.write(g.link.player);
        });
        file.write(levels.overworld());
    }

    /**
     * 出た人の持ち物は、もう書いてある。受け渡しチェストの中身と、その向こうの外のワールドが前の保存のままだと、ここでゲームが落ちたときに物が増えるか消えるので、
     * 自動保存と同じ手順で全てを書く（中身が前の保存から変わっていなければ、何もしない）。
     */
    private void settle() {
        if (!left) return;
        left = false;
        if (!Gate.Store.of(server).isDirty()) return;
        long t0 = System.nanoTime();
        server.saveEverything(true, false, false);
        LOG.info("受け渡しチェストの中身と、両方のワールドを保存した（{} ms）", (System.nanoTime() - t0) / 1_000_000);
    }

    /** 誰かがクリエイティブになった。 */
    private void crowned() {
        if (file.creative) return;
        file.creative = true;
        file.write(levels.overworld()); // 人の持ち物だけが先に書かれると、落ちたときに印が無くなる
    }

    // ------------------------------------------------------------------ 命令

    /** 中のワールドの命令（{@link InnerCommand} が確かめた後に呼ぶ）。{@code source} が人なら、中のその人として、そうでなければ中の初めの場所で実行する。 */
    static void command(CommandSourceStack source, String line) {
        InnerWorld w = open;
        ServerPlayer outer = source.getPlayer(), me = outer == null ? null : player(outer.getUUID());
        if (w == null || outer != null && me == null) return; // 頼んだ後に出た
        CommandSourceStack weak = source.withPermission(InnerCommand.LEVEL);
        InnerLevel first = w.levels.overworld();
        CommandSourceStack as = me == null ? weak.withLevel(first).withPosition(first.getSharedSpawnPos().getBottomCenter())
                : weak.withEntity(me).withLevel(me.serverLevel()).withPosition(me.position()).withRotation(me.getRotationVector());
        w.commanded = true;
        try {
            w.guard(() -> w.server.getCommands().performPrefixedCommand(as, line));
        } finally {
            w.commanded = false;
        }
    }

    // ------------------------------------------------------------------ 催し

    @SubscribeEvent static void onTick(ServerTickEvent.Post e) { if (open != null) open.tick(e::hasTime); }

    /** 外のワールドが保存されるとき（自動保存・{@code /save-all}）に、中のワールドも保存する。 */
    @SubscribeEvent static void onSave(LevelEvent.Save e) { if (open != null && !open.inside && e.getLevel() == open.server.overworld()) open.save(); }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        Guest g = open == null ? null : open.guests.get(e.getEntity().getUUID());
        if (g != null) open.leave(g, null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onGameMode(PlayerEvent.PlayerChangeGameModeEvent e) { if (e.getNewGameMode() == GameType.CREATIVE && e.getEntity().level() instanceof InnerLevel l) l.owner().crowned(); }

    /** {@code /reload} の後（人が指していなければ、全員の分）。 */
    @SubscribeEvent static void onReload(OnDatapackSyncEvent e) { if (open != null && e.getPlayer() == null) open.records.reload(); }

    /** モニターで遊んでいる人は、外の体を守れない。傷ついたら出す。 */
    @SubscribeEvent
    static void onHurt(LivingDamageEvent.Post e) {
        Guest g = open == null || e.getEntity().level() instanceof InnerLevel ? null : open.guests.get(e.getEntity().getUUID()); // 中の人は、外の人と同じ UUID のことがある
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
        if (open == w) LOG.warn("中のワールドを閉じ切れないまま、外のワールドを終える");
    }

    @SubscribeEvent static void onStopped(ServerStoppedEvent e) { open = null; }

    // ------------------------------------------------------------------ 引く・計測

    @Nullable
    private static Guest guest(Player inner) {
        if (open != null) for (Guest g : open.guests.values()) if (g.link.player == inner) return g;
        return null;
    }

    /** 中のプレイヤー {@code inner} の、外の人（中のワールドにいる人でなければ null）。 */
    @Nullable
    static UUID outer(Player inner) {
        Guest g = guest(inner);
        return g == null ? null : g.outer;
    }

    /** 中の人 {@code p} が外の人と同じ UUID を使っていれば、別の UUID に見せる（{@code on}）・戻す。{@link InnerBounds} が、ほかの MOD の催しの間だけ使う。 */
    static void alias(Player p, boolean on) {
        Guest g = p.level() instanceof InnerLevel ? guest(p) : null;
        if (g != null && !g.alias.equals(g.inner)) p.setUUID(on ? g.alias : g.inner);
    }

    /** 開いている中のワールドのオーバーワールド（無ければ null）。 */
    @Nullable static InnerLevel level() { return open == null ? null : open.levels.overworld(); }

    /** 外のワールドのオーバーワールド（中の処理の間でも）。 */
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
