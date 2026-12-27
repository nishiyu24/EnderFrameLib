package com.nishiyu.enderframelib.devtest.mcworld;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.BorderChangeListener;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource.LevelStorageAccess;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * 中の世界の 3 つの次元（オーバーワールド・ネザー・エンド）と、その保存先（サーバーのスレッドだけ）。時刻・天気・ゲームルール・得点・地図・世界の境界は 3 つで分け合う。
 *
 * <p>次元の名前は本物と同じにする。門・復活・竜などは、行き先を {@code server.getLevel(名前)} で引くので、中の処理の間だけサーバーの次元の表を中の物に替えれば
 * （{@link #swap}）、Minecraft の処理のまま中でつながる。それ以外のときは表に載せない: 名前で次元を選ぶ外の処理（時刻の知らせ・命令・音）が、中と外を取り違える。</p>
 *
 * <p>表に載らない次元には、サーバーは何もしない。刻み・塊の仕事・保存・閉じるのは、全てここでする。</p>
 */
final class InnerLevels {
    /** 塊の仕事に続けて使ってよい時間（ns）。残りは、サーバーの手が空いたら続ける。 */
    private static final long WORK = 2_000_000;

    /** 3 つで分け合う得点。 */
    final ServerScoreboard scores;
    private final InnerWorld owner;
    private final MinecraftServer server;
    private final LevelStorageAccess storage;
    private final Map<ResourceKey<Level>, InnerLevel> levels = new LinkedHashMap<>();
    /** 表を入れ替えている間の、外の次元。 */
    private final Map<ResourceKey<Level>, ServerLevel> outside = new LinkedHashMap<>();
    /** 塊の仕事を、もうサーバーに頼んである。 */
    private final AtomicBoolean asked = new AtomicBoolean();
    private int view;

    InnerLevels(InnerWorld owner, MinecraftServer server, LevelStorageAccess storage, PrimaryLevelData data) {
        this.owner = owner;
        this.server = server;
        this.storage = storage;
        scores = new ServerScoreboard(server);
        view = server.getPlayerList().getViewDistance();
        // 光と地形の仕事が別のスレッドで終わるたびに、続きをサーバーのスレッドへ頼む
        Executor workers = task -> Util.backgroundExecutor().execute(() -> {
            try {
                task.run();
            } finally {
                call();
            }
        });
        var stems = WorldPresets.createNormalWorldDimensions(server.registryAccess()).dimensions();
        InnerLevel first = null;
        for (ResourceKey<LevelStem> stem : List.of(LevelStem.OVERWORLD, LevelStem.NETHER, LevelStem.END)) {
            InnerLevel l = new InnerLevel(server, workers, storage, data, Registries.levelStemToLevel(stem), stems.get(stem), first);
            ServerParts.onTask(l.getChunkSource(), this::call);
            if (first == null) first = l;
            else first.getWorldBorder().addListener(new BorderChangeListener.DelegateBorderChangeListener(l.getWorldBorder()));
            levels.put(l.dimension(), l);
        }
        first.getWorldBorder().applySettings(data.getWorldBorder());
        server.getPlayerList().addWorldborderListener(first);
    }

    InnerLevel overworld() { return levels.get(Level.OVERWORLD); }

    /** 中の次元（この 3 つでなければオーバーワールド）。 */
    InnerLevel get(ResourceKey<Level> name) { return levels.getOrDefault(name, overworld()); }

    // ------------------------------------------------------------------ サーバーの次元の表

    /** 表の値だけを中の物に替える（鍵を足し引きすると、サーバーが表を回している途中で落ちる）。外に無い名前は、中でも引けないままにする。 */
    void swap() {
        var table = server.forgeGetWorldMap();
        levels.forEach((name, level) -> {
            ServerLevel was = table.replace(name, level);
            if (was != null) outside.put(name, was);
        });
    }

    void restore() { outside.forEach(server.forgeGetWorldMap()::replace); }

    /** 外の次元。中の処理の間でも引ける（無ければ null）。 */
    ServerLevel outer(ResourceKey<Level> name) { return owner.isInside() && outside.containsKey(name) ? outside.get(name) : server.getLevel(name); }

    // ------------------------------------------------------------------ サーバーの代わりにする仕事（どれも中の処理の間に呼ぶ）

    /** 3 つとも作り終えた後に、1 度だけ。 */
    void loaded() {
        for (InnerLevel l : levels.values()) l.owner(owner);
        for (InnerLevel l : levels.values()) NeoForge.EVENT_BUS.post(new LevelEvent.Load(l));
    }

    /** {@code MinecraftServer#tickChildren} と同じ順で、1 刻み進める。描画距離と {@code /save-off} は、外に合わせる。 */
    void tick(BooleanSupplier time) {
        var list = server.getPlayerList();
        if (view != list.getViewDistance()) list.broadcastAll(new ClientboundSetChunkCacheRadiusPacket(view = list.getViewDistance()));
        for (InnerLevel l : levels.values()) {
            l.noSave = outside.get(Level.OVERWORLD).noSave;
            l.getChunkSource().setViewDistance(view);
            l.getChunkSource().setSimulationDistance(list.getSimulationDistance());
            EventHooks.fireLevelTickPre(l, time);
            l.tick(time);
            EventHooks.fireLevelTickPost(l, time);
        }
    }

    /** 塊の仕事が 1 つ来た（どのスレッドからでも）。サーバーの手が空いたら進めるよう、1 度だけ頼む。 */
    private void call() { if (asked.compareAndSet(false, true)) server.tell(new TickTask(server.getTickCount(), this::answer)); }

    private void answer() {
        asked.set(false);
        if (owner.work(System.nanoTime() + WORK)) call();
    }

    /** 溜まった塊の仕事をする。時間が来て、まだ残っていれば true。 */
    boolean work(long until) {
        for (InnerLevel l : levels.values()) while (l.getChunkSource().pollTask()) if (System.nanoTime() > until) return true;
        return false;
    }

    void save(boolean flush) { for (InnerLevel l : levels.values()) l.save(null, flush, false); }

    /**
     * 誰もいない世界の塊を、{@code until} まで下ろす（{@code MinecraftServer#stopServer} と同じ手順）。時間を限るのは、下ろすと決めた後に人が戻って地形を作り始めた塊が、
     * 作り終わるまで同じ列に並び直すため。列が空くまで回すと、作るのを進める番が来ず、サーバーが止まる。
     *
     * @return 3 つとも下ろし切ったか
     */
    boolean unload(long until) {
        boolean done = true;
        for (InnerLevel l : levels.values()) {
            var chunks = l.getChunkSource();
            l.noSave = false; // /save-off の間は、塊を下ろせない
            chunks.removeTicketsOnClosing();
            chunks.tick(() -> System.nanoTime() < until, false);
            done &= !chunks.chunkMap.hasWork();
        }
        return done;
    }

    /** 保存し終えた後に閉じる。1 つが閉じられなくても、残りと保存先の鍵は閉じる。 */
    void close() throws IOException {
        try (storage) {
            IOException bad = null;
            for (InnerLevel l : levels.values()) {
                NeoForge.EVENT_BUS.post(new LevelEvent.Unload(l));
                try {
                    l.close();
                } catch (IOException e) {
                    if (bad == null) bad = e;
                    else bad.addSuppressed(e);
                }
            }
            if (bad != null) throw bad;
        }
    }
}
