package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.client.ClientLocalEnvProvider;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.TrackerBoards;
import com.nishiyu.enderframelib.client.TrackerEntry;
import com.nishiyu.enderframelib.client.TrackerTemplateConfig;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * 追跡表示（{@code data-tracker}）を世界に描く（描画スレッド。EF3-3）。どの実体に板を出すかと、その値は tick ごとに 1 回だけ決め、
 * フレームごとの仕事は、板の位置を決めて 1 枚の絵から貼ることだけにする。
 */
final class TrackerRenderer {
    /** 1 CSS px が何ブロックか。 */
    private static final float SCALE = 0.008f;
    /** 板 1 枚が占めうる広さ（ブロック。板の升の幅の半分・高さより大きい）。 */
    private static final double REACH = 2.1;
    /** 板を出している実体は、この割合だけ近いとみなす。同じくらい離れた 2 体が、上限の境で入れ替わり続けないようにする。 */
    private static final double HELD_NEARER = 0.8;

    /** HUD のセッション → その板。 */
    private static final Map<String, Trackers> OPEN = new HashMap<>();

    private TrackerRenderer() {}

    /** 1 つの頁の追跡表示。 */
    private static final class Trackers {
        final TrackerBoards boards;
        TrackerEntry entry;
        /** この tick の、範囲の中の実体。 */
        List<LivingEntity> near = List.of();
        int tick = -1;
        boolean failed;

        Trackers(TrackerBoards boards, TrackerEntry entry) {
            this.boards = boards;
            this.entry = entry;
        }
    }

    /** 見えている頁 {@code visible} の追跡表示を描く。 */
    static void draw(RenderLevelStageEvent event, Minecraft mc, List<String> visible) {
        closeUnused();
        if (mc.player == null || mc.level == null) return;
        for (String id : visible) {
            SessionContext session = ClientWebManager.getSession(id);
            TrackerEntry entry = session != null ? session.trackerEntry() : null;
            if (entry == null) continue;
            Trackers open = OPEN.get(id);
            if (open != null && open.entry != entry) { // 頁を読み直した
                open.entry = entry;
                open.tick = -1;
                open.failed = false;
                open.boards.load(session, entry);
            }
            if (open == null) {
                if (session.stats().repaints() == 0) continue; // 頁のビューを作ったのと同じフレームでは、板のビューを作らない（1 つに約 20 ms）
                int around = mc.level.getEntitiesOfClass(entry.config.kind.type(), range(mc, entry), e -> e != mc.player).size();
                if (around == 0) continue;
                open = new Trackers(new TrackerBoards(session, entry, Math.min(around, EnderFrameBuiltInConfig.CURRENT.trackerLimit)), entry);
                OPEN.put(id, open);
            }
            if (open.failed) continue;
            try {
                if (open.tick != mc.gui.getGuiTicks()) {
                    open.tick = mc.gui.getGuiTicks();
                    choose(mc, open, event.getCamera(), event.getFrustum());
                }
                draw(event, mc, open);
            } catch (RuntimeException e) {
                open.failed = true; // 頁を読み直すまで描かない。毎フレーム失敗し続けない
                EnderFrameLib.LOGGER.error("[EnderFrameLib] failed to draw the trackers of '{}'", id, e);
            }
        }
    }

    private static AABB range(Minecraft mc, TrackerEntry entry) {
        return mc.player.getBoundingBox().inflate(entry.config.radius);
    }

    /** 板を出す実体と、その値を決める（tick ごとに 1 回）。 */
    private static void choose(Minecraft mc, Trackers open, Camera camera, Frustum frustum) {
        TrackerTemplateConfig config = open.entry.config;
        List<LivingEntity> near = new ArrayList<>(mc.level.getEntitiesOfClass(config.kind.type(), range(mc, open.entry), e -> e != mc.player));
        open.near = near;
        Vec3 eye = camera.getPosition();
        Set<UUID> kept = new HashSet<>();
        List<LivingEntity> inView = new ArrayList<>();
        for (LivingEntity entity : near) {
            Vec3 at = anchor(entity, entity.position(), config);
            if (inFront(camera, at) && frustum.isVisible(new AABB(at, at).inflate(REACH))) inView.add(entity);
            else kept.add(entity.getUUID()); // 振り向いたときにすぐ出せるよう、升に残す
        }
        Set<UUID> held = open.boards.shown().boards().keySet();
        List<TrackerBoards.Wanted> wanted = new ArrayList<>();
        for (LivingEntity entity : nearest(inView, e -> e.distanceToSqr(eye), e -> held.contains(e.getUUID()), EnderFrameBuiltInConfig.CURRENT.trackerLimit)) {
            kept.add(entity.getUUID()); // 画面に入っていて上限から外れた実体は、升にも残さない
            wanted.add(new TrackerBoards.Wanted(entity.getUUID(), HudValues.tracked(entity, config.use, config.requireNbt)));
        }
        open.boards.want(wanted, kept, () -> config.use.variables() ? ClientLocalEnvProvider.captureCurrentEnv() : Map.of());
    }

    /** {@code all} のうち、近い順に {@code limit} 個まで。{@code held} のものは少し近いとみなす。 */
    static <T> List<T> nearest(List<T> all, ToDoubleFunction<T> distance, Predicate<T> held, int limit) {
        List<T> sorted = new ArrayList<>(all);
        sorted.sort(Comparator.comparingDouble(t -> distance.applyAsDouble(t) * (held.test(t) ? HELD_NEARER : 1)));
        return sorted.size() > limit ? sorted.subList(0, limit) : sorted;
    }

    /** できている板を、遠い方から貼る。 */
    private static void draw(RenderLevelStageEvent event, Minecraft mc, Trackers open) {
        TrackerTemplateConfig config = open.entry.config;
        Camera camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        TrackerBoards.Shown shown = open.boards.shown();
        record Placed(TrackerBoards.Board board, Vec3 at) {}
        List<Placed> placed = new ArrayList<>();
        for (LivingEntity entity : open.near) {
            TrackerBoards.Board board = shown.boards().get(entity.getUUID());
            if (board == null || entity.isRemoved()) continue;
            // 実体の絵と同じ、tick の間を補った位置
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(!mc.level.tickRateManager().isEntityFrozen(entity));
            Vec3 at = anchor(entity, entity.getPosition(partial), config);
            if (inFront(camera, at)) placed.add(new Placed(board, at.subtract(eye)));
        }
        open.boards.step(ClientFrameClock.now(), !placed.isEmpty());
        if (placed.isEmpty()) return;
        placed.sort(Comparator.comparingDouble((Placed p) -> p.at.lengthSqr()).reversed());

        PoseStack pose = event.getPoseStack();
        List<MinecraftHostSurface.Piece> pieces = new ArrayList<>(placed.size());
        for (Placed p : placed) {
            TrackerBoards.Board b = p.board;
            pose.pushPose();
            pose.translate(p.at.x, p.at.y, p.at.z);
            pose.mulPose(Axis.YP.rotationDegrees(-camera.getYRot()));
            pose.mulPose(Axis.XP.rotationDegrees(camera.getXRot()));
            pose.scale(-SCALE, -SCALE, SCALE);
            pose.translate(-b.width() / 2, -b.height(), 0);
            pieces.add(new MinecraftHostSurface.Piece(new org.joml.Matrix4f(pose.last().pose()), b.x(), b.y(), b.width(), b.height()));
            pose.popPose();
        }
        MinecraftHostSurface.drawPieces(open.boards.view(), shown.frame(), pieces, mc.renderBuffers().bufferSource());
    }

    /** 板の下の辺の中央（頭の上）。 */
    private static Vec3 anchor(LivingEntity entity, Vec3 feet, TrackerTemplateConfig config) {
        return feet.add(0, entity.getBbHeight() + config.yOffset, 0);
    }

    private static boolean inFront(Camera camera, Vec3 at) {
        Vector3f look = camera.getLookVector();
        return at.subtract(camera.getPosition()).dot(new Vec3(look.x(), look.y(), look.z())) > 0;
    }

    /** 閉じた頁と、追跡表示をやめた頁の板を閉じる。 */
    private static void closeUnused() {
        OPEN.entrySet().removeIf(e -> {
            SessionContext session = ClientWebManager.getSession(e.getKey());
            if (session != null && session.trackerEntry() != null) return false;
            e.getValue().boards.close();
            return true;
        });
    }

    static void leaveWorld() {
        OPEN.values().forEach(t -> t.boards.close());
        OPEN.clear();
    }

    /** 出している板の数。 */
    static int boards() {
        return OPEN.values().stream().mapToInt(t -> t.boards.shown().boards().size()).sum();
    }
}
