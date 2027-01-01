package com.nishiyu.enderframelib.loader;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** ゲームの間に起きることの、サーバーの側の知らせ（統合サーバーも）。状態を持たないので、要る所で作ってよい。 */
public final class ServerEvents {
    /** プレイヤーがチャンクを追わなくなった。 */
    public interface ChunkUnwatched {
        void accept(ServerPlayer player, ServerLevel level, ChunkPos pos);
    }

    private final IEventBus bus;

    /** 今のゲームの知らせ。 */
    public ServerEvents() { this(NeoForge.EVENT_BUS); }

    public ServerEvents(IEventBus bus) { this.bus = bus; }

    // ------------------------------------------------------------------ サーバー

    public void started(Consumer<MinecraftServer> run) { bus.addListener((ServerStartedEvent e) -> run.accept(e.getServer())); }

    public void stopping(Runnable run) { bus.addListener((ServerStoppingEvent e) -> run.run()); }

    public void stopped(Runnable run) { bus.addListener((ServerStoppedEvent e) -> run.run()); }

    /** 1 tick の終わり。 */
    public void tickEnd(Consumer<MinecraftServer> run) { bus.addListener((ServerTickEvent.Post e) -> run.accept(e.getServer())); }

    /** コマンドを登録する時（サーバーを始めるときと {@code /reload} のたび）。 */
    public void commands(BiConsumer<CommandDispatcher<CommandSourceStack>, CommandBuildContext> add) {
        bus.addListener((RegisterCommandsEvent e) -> add.accept(e.getDispatcher(), e.getBuildContext()));
    }

    // ------------------------------------------------------------------ データパック

    /** データパックを読む（読み直す）ときに、一緒に読むもの。 */
    public void datapackReader(ResourceLocation id, Supplier<PreparableReloadListener> listener) {
        bus.addListener((AddReloadListenerEvent event) -> event.addListener(listener.get()));
    }

    /** {@code /reload} が、全ての MOD の分まで済んだ（人がサーバーに入ったときには呼ばれない）。 */
    public void datapacksReloaded(Runnable run) { bus.addListener((OnDatapackSyncEvent e) -> { if (e.getPlayer() == null) run.run(); }); }

    // ------------------------------------------------------------------ エンティティ

    /** エンティティが、死ぬか消されて、もう戻らない（チャンクと一緒に読み込みから外れただけ・別のディメンションへ移っただけのときは呼ばれない）。 */
    public void entityGone(BiConsumer<ServerLevel, Entity> run) {
        bus.addListener((EntityLeaveLevelEvent e) -> {
            Entity.RemovalReason why = e.getEntity().getRemovalReason();
            if (e.getLevel() instanceof ServerLevel level && why != null && why.shouldDestroy()) run.accept(level, e.getEntity());
        });
    }

    // ------------------------------------------------------------------ プレイヤー

    public void loggedIn(Consumer<ServerPlayer> run) { player(PlayerEvent.PlayerLoggedInEvent.class, run); }

    public void loggedOut(Consumer<ServerPlayer> run) { player(PlayerEvent.PlayerLoggedOutEvent.class, run); }

    public void changedDimension(Consumer<ServerPlayer> run) { player(PlayerEvent.PlayerChangedDimensionEvent.class, run); }

    /** 復活した（死んだ後と、エンドからの帰還）。 */
    public void respawned(Consumer<ServerPlayer> run) { player(PlayerEvent.PlayerRespawnEvent.class, run); }

    private <E extends PlayerEvent> void player(Class<E> type, Consumer<ServerPlayer> run) {
        bus.addListener(type, e -> { if (e.getEntity() instanceof ServerPlayer player) run.accept(player); });
    }

    /** チャンクがプレイヤーに送られた。 */
    public void chunkSent(BiConsumer<ServerPlayer, LevelChunk> run) { bus.addListener((ChunkWatchEvent.Sent e) -> run.accept(e.getPlayer(), e.getChunk())); }

    public void chunkUnwatched(ChunkUnwatched run) { bus.addListener((ChunkWatchEvent.UnWatch e) -> run.accept(e.getPlayer(), e.getLevel(), e.getPos())); }
}
