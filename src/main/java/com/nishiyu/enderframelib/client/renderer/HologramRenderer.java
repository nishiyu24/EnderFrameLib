package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.SurfaceHit;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageRequests;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceHitResolver;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import com.nishiyu.enderframelib.api.client.Hologram;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 空中に浮かぶ画面（ホログラム）の描画。登録は {@link com.nishiyu.enderframelib.api.client.Surfaces#hologram}。クライアントだけの状態で、保存・同期はしない。 */
public final class HologramRenderer {

    /** @param byServer サーバーが出したものか。サーバーは、自分が出したものだけを消せる（HUD の {@link HudList} と同じ） */
    private record Shown(Hologram spec, boolean byServer) {}

    private static final Map<String, Shown> HOLOGRAMS = new ConcurrentHashMap<>();
    private static boolean registered;

    private HologramRenderer() {}

    /** {@code id} のホログラムを出す（同じ {@code id} は置き換える）。ディメンションが書いてなければ、今いる所に置く。クライアントでだけ呼ぶこと。 */
    public static void show(String id, Hologram spec) {
        show(id, spec, false);
    }

    public static void showFromServer(String id, Hologram spec) {
        show(id, spec, true);
    }

    private static synchronized void show(String id, Hologram spec, boolean byServer) {
        if (!registered) {
            NeoForge.EVENT_BUS.addListener(HologramRenderer::onRenderLevelStage);
            registered = true;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean here = spec.dimension() == null && mc != null && mc.level != null;
        HOLOGRAMS.put(id, new Shown(here ? spec.in(mc.level.dimension()) : spec, byServer));
    }

    public static void hide(String id) {
        HOLOGRAMS.remove(id);
    }

    /** サーバーが、出したホログラムを消す（空なら、サーバーが出したもの全部）。クライアントの MOD のものには触らない。 */
    public static void clearFromServer(String id) {
        HOLOGRAMS.entrySet().removeIf(e -> e.getValue().byServer() && (id.isEmpty() || id.equals(e.getKey())));
    }

    public static void clear() {
        HOLOGRAMS.clear();
    }

    /** {@code dimension} に置いたホログラム（ワールドに入る前に出したものは、どこにでもある）。 */
    static List<Hologram> in(ResourceKey<Level> dimension) {
        if (HOLOGRAMS.isEmpty()) return List.of();
        return HOLOGRAMS.values().stream().map(Shown::spec).filter(h -> h.dimension() == null || h.dimension() == dimension).toList();
    }

    private static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        List<Hologram> holograms = in(mc.level.dimension());
        if (holograms.isEmpty()) return;
        Camera camera = mc.gameRenderer.getMainCamera();
        MultiBufferSource.BufferSource buffer = mc.renderBuffers().bufferSource();

        Frustum frustum = event.getFrustum();
        boolean drew = false;
        for (Hologram spec : holograms) {
            // 視錐台の外（背後・画面外）は描かない。ブロック画面は描画側（getRenderBoundingBox）で同じ判定を受けている
            if (frustum != null && !frustum.isVisible(bounds(spec))) continue;
            drew |= render(spec, event.getPoseStack(), buffer, camera, mc);
        }
        if (drew) buffer.endBatch();
    }

    /**
     * ホログラムの面を必ず含む箱（ワールド座標）。面は中心を通る鉛直軸の回りに回る（ビルボードはカメラへ、
     * そうでなければ {@code yawDegrees} へ）ので、水平方向は幅の半分を半径とする円を囲む。中身は
     * {@code SurfaceGeometry.fit} で幅 × 高さの中に収まる。
     */
    static AABB bounds(Hologram spec) {
        double hw = spec.widthBlocks() / 2.0, hh = spec.heightBlocks() / 2.0;
        Vec3 c = spec.center();
        return new AABB(c.x - hw, c.y - hh, c.z - hw, c.x + hw, c.y + hh, c.z + hw).inflate(0.05);
    }

    /**
     * 照準が指す、インタラクティブなホログラムの点（一番手前のもの）。当たらなければ {@code null}。
     * 届く距離はブロックと同じ（{@code blockInteractionRange}）。
     */
    public static SurfaceHit pick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return null;
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 origin = camera.getPosition();
        var look = camera.getLookVector();
        Vec3 dir = new Vec3(look.x(), look.y(), look.z());
        SurfaceHit best = null;
        for (Hologram spec : in(mc.level.dimension())) {
            if (!spec.interactive() || spec.sessionId() == null) continue;
            SessionContext session = ClientWebManager.getSession(spec.sessionId());
            if (session == null) continue;
            SurfaceHit hit = pick(spec, origin, dir, camera.getYRot(), session,
                    mc.player.blockInteractionRange());
            if (hit != null && (best == null || hit.distance() < best.distance())) best = hit;
        }
        return best;
    }

    /** {@code dimension} に置いた、{@code sessionId} を映すインタラクティブなホログラム。無ければ {@code null}。 */
    public static Hologram find(ResourceKey<Level> dimension, String sessionId) {
        for (Hologram spec : in(dimension)) {
            if (spec.interactive() && sessionId.equals(spec.sessionId())) return spec;
        }
        return null;
    }

    /**
     * GUI を開いてカーソルが自由なときの、{@code sessionId} のホログラム上の点（{@link #pick(Minecraft)} のカーソル版）。ブロックの面
     * （{@link SurfaceHitResolver#fromCursor}）と同じに、面の外でも座標は返す（どの要素にも当たらないだけ）。
     */
    public static SurfaceHit pickAtCursor(Minecraft mc, String sessionId, double guiX, double guiY) {
        if (mc.player == null || mc.level == null) return null;
        Hologram spec = find(mc.level.dimension(), sessionId);
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (spec == null || session == null) return null;
        Camera camera = mc.gameRenderer.getMainCamera();
        // 入力中は画面から多少離れてもよいので、届く距離は maxDistance まで
        return onPlane(spec, camera.getPosition(), SurfaceHitResolver.cursorRay(mc, camera, guiX, guiY), camera.getYRot(),
                session, spec.maxDistance());
    }

    /**
     * 視線（{@code origin} から {@code look} 向きの直線）とホログラムの面の交点を、セッションのピクセル座標で返す。
     * 裏側から・面の外・{@code reach} より遠くは {@code null}。{@link #render} の変換（Y 軸回り → 中心を原点）の逆。
     */
    static SurfaceHit pick(Hologram spec, Vec3 origin, Vec3 look, float cameraYaw, SessionContext session, double reach) {
        SurfaceHit hit = onPlane(spec, origin, look, cameraYaw, session, reach);
        if (hit == null || hit.pixelX() < 0 || hit.pixelY() < 0) return null;
        SurfaceGeometry geometry = SurfaceGeometry.fit(session, spec.widthBlocks(), spec.heightBlocks()).content();
        return hit.pixelX() > geometry.virtualW() || hit.pixelY() > geometry.virtualH() ? null : hit;
    }

    /** {@link #pick(Hologram, Vec3, Vec3, float, SessionContext, double)} の、面の外の点も返す形。 */
    static SurfaceHit onPlane(Hologram spec, Vec3 origin, Vec3 look, float cameraYaw, SessionContext session, double reach) {
        look = look.normalize();
        double theta = Math.toRadians(spec.billboard() ? -cameraYaw - 180f : -spec.yawDegrees());
        // 面の正面（局所の +Z）と右（局所の +X）を、回した後のワールドの向きにしたもの
        double nx = Math.sin(theta), nz = Math.cos(theta);
        double ex = Math.cos(theta), ez = -Math.sin(theta);
        double denom = look.x * nx + look.z * nz;
        if (denom > -1e-6) return null;
        Vec3 toCenter = spec.center().subtract(origin);
        double t = (toCenter.x * nx + toCenter.z * nz) / denom;
        if (t <= 0 || t > Math.min(reach, spec.maxDistance())) return null;

        double relX = origin.x + look.x * t - spec.center().x;
        double relY = origin.y + look.y * t - spec.center().y;
        double relZ = origin.z + look.z * t - spec.center().z;
        SurfaceGeometry geometry = SurfaceGeometry.fit(session, spec.widthBlocks(), spec.heightBlocks()).content();
        double u = relX * ex + relZ * ez;
        double pixelX = u * geometry.pixelsPerBlock() + geometry.virtualW() / 2.0;
        double pixelY = geometry.virtualH() / 2.0 - relY * geometry.pixelsPerBlock();
        return new SurfaceHit(spec.sessionId(), pixelX, pixelY, null, t * look.length());
    }

    private static boolean render(Hologram spec, PoseStack poseStack, MultiBufferSource buffer, Camera camera, Minecraft mc) {
        String sessionId = spec.sessionId();
        if (sessionId == null || sessionId.isEmpty()) return false;

        Vec3 offset = spec.center().subtract(camera.getPosition());
        double distSqr = offset.lengthSqr();
        double far = EnderFrameBuiltInConfig.CURRENT.drawDistance(spec.maxDistance());
        if (distSqr > far * far) return false;

        SessionContext session = SurfaceRenderer.open(sessionId, new PageRequests.Blocks(spec.widthBlocks(), spec.heightBlocks()));
        // レイアウトの画面サイズはセッションを読み込んだときの解像度。幅 × 高さは、それを収める面の大きさ
        SurfaceGeometry geometry = SurfaceGeometry.fit(session, spec.widthBlocks(), spec.heightBlocks()).content();
        if (session == null || session.frame() == null || !session.frame().hasScene()) return false;

        poseStack.pushPose();
        poseStack.translate(offset.x, offset.y, offset.z);
        float scale = geometry.scale();
        if (spec.billboard()) {
            // 正面（+Z）がカメラの方を向くように、カメラの向きの逆へ回す（x を反転すると文字が裏向きになって消える）
            poseStack.mulPose(Axis.YP.rotationDegrees(-camera.getYRot() - 180f));
        } else {
            poseStack.mulPose(Axis.YP.rotationDegrees(-spec.yawDegrees()));
        }
        poseStack.scale(scale, -scale, scale);
        poseStack.translate(-geometry.virtualW() / 2.0, -geometry.virtualH() / 2.0, 0);

        // 発光で描く
        SurfaceStyle style = SurfaceStyle.world(0xF000F0);
        // 表示専用ならホバーは無し。インタラクティブなら、照準から求めたセッションの現在値に任せる
        SurfaceRenderer.draw(sessionId, geometry, style, poseStack, buffer);
        poseStack.popPose();
        return true;
    }
}
