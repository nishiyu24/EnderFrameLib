package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.ModCode;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.state.PlacedScreens;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * テンプレートで動くワールド内の面（{@link WebScreenBlockEntity#getTemplateId()} を返すブロックエンティティ）の閲覧者管理。
 * 画面を「開く」操作は無いので、そのチャンクを追跡しているプレイヤーを閲覧者にする。
 * チャンクを送られたら足し、追跡をやめたら外す。画面の形が変わったときは {@link #show} で送り直す。
 */
final class SurfaceViewers {

    private SurfaceViewers() {}

    /**
     * 画面の形かセッションが変わった。映しているセッションを覚え直し、テンプレートの面なら、そのチャンクを追跡している
     * 全プレイヤーに（送り直して）見せる。
     */
    static void show(BlockEntity be) {
        PlacedScreens.refresh(be);
        if (!(be.getLevel() instanceof ServerLevel level)) return;
        if (surfaceOf(be) == null) {
            // 画面でなくなった（閉じた・master でなくなった）。見ていたプレイヤーのセッションを捨てさせる
            UIState state = UIStateManager.findState(Ui.Template.blockInstanceId(be));
            if (state != null && be instanceof WebScreenBlockEntity) {
                for (ServerPlayer player : new java.util.ArrayList<>(state.viewers())) state.hideFrom(player);
            }
            return;
        }
        for (ServerPlayer player : level.getChunkSource().chunkMap.getPlayers(new ChunkPos(be.getBlockPos()), false)) {
            showTo(player, be);
        }
    }

    /** チャンクがプレイヤーに送られた。中の面を見せる。 */
    static void onChunkSent(ServerPlayer player, LevelChunk chunk) {
        eachScreen(chunk, be -> {
            if (be instanceof EnderScreenBlockEntity screen) screen.settle();
            PlacedScreens.refresh(be);
            makePage(be);
            showTo(player, be);
        });
    }

    /**
     * {@code chunk} の中の画面ごとに {@code work} をする。ほかの MOD の上書きが例外を投げたら、その画面だけを飛ばす: チャンクを送る途中から抜けると、
     * サーバーが落ちる（EF1-18）。
     */
    private static void eachScreen(LevelChunk chunk, Consumer<BlockEntity> work) {
        for (BlockEntity be : List.copyOf(chunk.getBlockEntities().values())) { // 整えると、ブロックの状態が変わることがある
            if (!(be instanceof WebScreenBlockEntity)) continue;
            try {
                work.accept(be);
            } catch (RuntimeException | LinkageError e) {
                ModCode.failed(be, "the screen", "it is not shown", e);
            }
        }
    }

    /** ページを映す画面に、そのページが（まだ、またはもう）無ければ作る。 */
    static void makePage(BlockEntity be) {
        if (be.isRemoved() || !(be instanceof EnderScreenBlockEntity screen) || !screen.isMaster() || !screen.isActive() || screen.getTemplateId() != null) return;
        if (screen.getDatapackUiId() != null) BlockScreens.ensurePage(screen);
        else if (UIStateManager.find(screen.getSessionId()) == null) screen.formScreenAgain();
    }

    /** プレイヤーがチャンクの追跡をやめた。中の面のセッションを捨てさせる。 */
    static void onChunkUnwatched(ServerPlayer player, ServerLevel level, ChunkPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
        if (chunk == null) return;
        eachScreen(chunk, be -> {
            UIState state = surfaceOf(be) == null ? null : UIStateManager.findState(Ui.Template.blockInstanceId(be));
            if (state != null) state.hideFrom(player);
        });
    }

    private static void showTo(ServerPlayer player, BlockEntity be) {
        WebScreenBlockEntity surface = surfaceOf(be);
        if (surface == null) return;
        UIState state = UIStateManager.getOrCreateBlockEntityState(surface.getTemplateId(), be);
        int ppb = surface.getPixelsPerBlock();
        state.addSurfaceViewer(player, surface.getScreenWidth() * ppb, surface.getScreenHeight() * ppb);
    }

    /** テンプレートで動く面の、画面の持ち主（master）だけ。 */
    private static @Nullable WebScreenBlockEntity surfaceOf(BlockEntity be) {
        if (be.isRemoved() || !(be instanceof WebScreenBlockEntity surface)) return null;
        return surface.isMaster() && surface.getTemplateId() != null ? surface : null;
    }
}
