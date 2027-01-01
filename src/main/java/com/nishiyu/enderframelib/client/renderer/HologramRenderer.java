package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.SurfaceHit;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageRequests;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.WorldStage;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** 空中に浮かぶ画面（ホログラム）の描画。登録は {@link com.nishiyu.enderframelib.api.client.Surfaces#hologram}。クライアントだけの状態で、保存・同期はしない。 */
public final class HologramRenderer {

    private static final class Shown {
        final Hologram spec;
        /** サーバーが出したものか。サーバーは、自分が出したものだけを消せる（HUD の {@link HudList} と同じ）。 */
        final boolean byServer;
        /**
         * 最後に描いたときの姿（{@code center} はワールドの場所）。エンティティに付いて動くものは、相手がいなければ null。照準もこれで解く（tick の中で
         * 相手の場所を読み直すと、画面に出ている絵より 1 tick 先になり、押した所がずれる）。
         */
        volatile @Nullable Hologram placed;

        Shown(Hologram spec, boolean byServer) {
            this.spec = spec;
            this.byServer = byServer;
            placed = spec.follows() == null ? spec : null;
        }
    }

    private static final Map<String, Shown> HOLOGRAMS = new ConcurrentHashMap<>();
    private static final EntityFinder ENTITIES = new EntityFinder();

    private HologramRenderer() {}

    /** 描き始める（クライアントの起動が 1 度呼ぶ）。 */
    public static void register(ClientEvents events) { events.world(HologramRenderer::draw); }

    /** {@code id} のホログラムを出す（同じ {@code id} は置き換える）。ディメンションが書いてなければ、今いる所に置く。クライアントでだけ呼ぶこと。 */
    public static void show(String id, Hologram spec) {
        show(id, spec, false);
    }

    public static void showFromServer(String id, Hologram spec) {
        show(id, spec, true);
    }

    private static void show(String id, Hologram spec, boolean byServer) {
        Minecraft mc = Minecraft.getInstance();
        boolean here = spec.dimension() == null && spec.follows() == null && mc != null && mc.level != null;
        HOLOGRAMS.put(id, new Shown(here ? spec.in(mc.level.dimension()) : spec, byServer));
    }

    public static void hide(String id) {
        HOLOGRAMS.remove(id);
    }

    /** サーバーが、出したホログラムを消す（空なら、サーバーが出したもの全部）。クライアントの MOD のものには触らない。 */
    public static void clearFromServer(String id) {
        HOLOGRAMS.entrySet().removeIf(e -> e.getValue().byServer && (id.isEmpty() || id.equals(e.getKey())));
    }

    public static void clear() {
        HOLOGRAMS.clear();
        ENTITIES.clear();
    }

    /** {@code dimension} に今あるホログラム（ワールドに入る前に出したものは、どこにでもある。相手のいない、付いて動くものは無い）。 */
    static List<Hologram> in(ResourceKey<Level> dimension) {
        if (HOLOGRAMS.isEmpty()) return List.of();
        return HOLOGRAMS.values().stream().map(shown -> shown.placed).filter(h -> h != null && (h.dimension() == null || h.dimension() == dimension)).toList();
    }

    /** エンティティに付いて動くものを、相手の足元 {@code feet} に合わせて置き直す（フレームごと、描く前に）。 */
    static void follow(Function<UUID, @Nullable Vec3> feet) {
        for (Shown shown : HOLOGRAMS.values()) {
            if (shown.spec.follows() == null) continue;
            Vec3 at = feet.apply(shown.spec.follows());
            shown.placed = at != null ? shown.spec.centeredAt(at.add(shown.spec.center())) : null;
        }
    }

    private static void draw(WorldStage stage) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        follow(id -> {
            Entity entity = ENTITIES.find(mc.level, id);
            return entity != null ? entity.getPosition(stage.partialTick(entity)) : null;
        });
        List<Hologram> holograms = in(mc.level.dimension());
        if (holograms.isEmpty()) return;
        boolean drew = false;
        for (Hologram spec : holograms) {
            // 視錐台の外（背後・画面外）は描かない。ブロック画面は描画側（getRenderBoundingBox）で同じ判定を受けている
            if (!stage.sees(bounds(spec))) continue;
            drew |= render(spec, stage.poses(), stage.buffers(), stage.camera());
        }
        if (drew) stage.flush();
    }

    /**
     * 面の向き: 正面（局所の +Z）・右（+X）・上（+Y）を、ワールドの向きへ回す。描くときも、照準の点を求めるときも、これ 1 つを使う。
     *
     * @param cameraYaw カメラの向き（度）。いつも見る人の方を向くものだけが使う
     */
    static Quaterniond turn(Hologram spec, float cameraYaw) {
        // 見る人の方を向くものは、カメラの向きの逆へ回す（x を反転すると文字が裏向きになって消える）
        double yaw = spec.billboard() ? -cameraYaw - 180.0 : -spec.yawDegrees();
        return new Quaterniond().rotationY(Math.toRadians(yaw)).rotateX(Math.toRadians(spec.pitchDegrees())).rotateZ(Math.toRadians(-spec.rollDegrees()));
    }

    /**
     * ホログラムの面を必ず含む箱（ワールド座標）。見る人の方を向くものは中心を通る鉛直軸の回りに回るので、水平方向は、傾けた面の角が届く円を囲む。
     * 中身は {@link SurfaceRenderer#fit} で幅 × 高さの中に収まる。
     */
    static AABB bounds(Hologram spec) {
        Quaterniond tilt = turn(spec.withYaw(0), 0); // 鉛直軸の回りの向きは、円にも縦の幅にも関わらない
        double across = 0, up = 0;
        for (int side = -1; side <= 1; side += 2) { // 向かいの角は、符号が逆なだけ
            Vector3d corner = tilt.transform(new Vector3d(side * spec.widthBlocks() / 2.0, spec.heightBlocks() / 2.0, 0));
            across = Math.max(across, Math.hypot(corner.x, corner.z));
            up = Math.max(up, Math.abs(corner.y));
        }
        Vec3 c = spec.center();
        return new AABB(c.x - across, c.y - up, c.z - across, c.x + across, c.y + up, c.z + across).inflate(0.05);
    }

    /**
     * 照準が指す、インタラクティブなホログラムの点（一番手前のもの）。当たらなければ {@code null}。
     * 届く距離はブロックと同じ（{@code blockInteractionRange}）。
     */
    public static SurfaceHit pick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return null;
        Camera camera = mc.gameRenderer.getMainCamera();
        var look = camera.getLookVector();
        return nearest(mc, camera, new Vec3(look.x(), look.y(), look.z()), mc.player.blockInteractionRange(), false);
    }

    /** カーソルが指す、ホログラムの点（見るだけのものも。{@code reach} ブロックまで）。 */
    static @Nullable SurfaceHit pickUnderCursor(Minecraft mc, double guiX, double guiY, double reach) {
        Camera camera = mc.gameRenderer.getMainCamera();
        return nearest(mc, camera, SurfaceHitResolver.cursorRay(mc, camera, guiX, guiY), reach, true);
    }

    private static @Nullable SurfaceHit nearest(Minecraft mc, Camera camera, Vec3 dir, double reach, boolean all) {
        SurfaceHit best = null;
        for (Hologram spec : in(mc.level.dimension())) {
            if (!all && !spec.interactive() || spec.sessionId() == null) continue;
            SessionContext session = ClientWebManager.getSession(spec.sessionId());
            if (session == null) continue;
            SurfaceHit hit = pick(spec, camera.getPosition(), dir, camera.getYRot(), session, reach);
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
     * 裏側から・面の外・{@code reach} より遠くは {@code null}。{@link #render} の変換（{@link #turn} → 中心を原点）の逆。
     */
    static SurfaceHit pick(Hologram spec, Vec3 origin, Vec3 look, float cameraYaw, SessionContext session, double reach) {
        SurfaceHit hit = onPlane(spec, origin, look, cameraYaw, session, reach);
        if (hit == null || hit.pixelX() < 0 || hit.pixelY() < 0) return null;
        SurfaceGeometry geometry = SurfaceRenderer.fit(session, spec.widthBlocks(), spec.heightBlocks()).content();
        return hit.pixelX() > geometry.virtualW() || hit.pixelY() > geometry.virtualH() ? null : hit;
    }

    /** {@link #pick(Hologram, Vec3, Vec3, float, SessionContext, double)} の、面の外の点も返す形。 */
    static SurfaceHit onPlane(Hologram spec, Vec3 origin, Vec3 look, float cameraYaw, SessionContext session, double reach) {
        Quaterniond toFace = turn(spec, cameraYaw).conjugate();
        Vector3d from = toFace.transform(new Vector3d(origin.x - spec.center().x, origin.y - spec.center().y, origin.z - spec.center().z));
        Vector3d ray = toFace.transform(new Vector3d(look.x, look.y, look.z).normalize());
        if (ray.z > -1e-6) return null; // 裏から見ている
        double t = -from.z / ray.z;
        if (t <= 0 || t > Math.min(reach, spec.maxDistance())) return null;

        SurfaceGeometry geometry = SurfaceRenderer.fit(session, spec.widthBlocks(), spec.heightBlocks()).content();
        double pixelX = (from.x + ray.x * t) * geometry.pixelsPerBlock() + geometry.virtualW() / 2.0;
        double pixelY = geometry.virtualH() / 2.0 - (from.y + ray.y * t) * geometry.pixelsPerBlock();
        return new SurfaceHit(spec.sessionId(), pixelX, pixelY, null, t);
    }

    private static boolean render(Hologram spec, PoseStack poseStack, MultiBufferSource buffer, Camera camera) {
        String sessionId = spec.sessionId();
        if (sessionId == null || sessionId.isEmpty()) return false;

        Vec3 offset = spec.center().subtract(camera.getPosition());
        float presence = WorldPagePainter.presence(Math.max(spec.widthBlocks(), spec.heightBlocks()), offset.lengthSqr(), spec.maxDistance());
        if (presence <= 0) return false;

        SessionContext session = SurfaceRenderer.open(sessionId, new PageRequests.Blocks(spec.widthBlocks(), spec.heightBlocks()));
        // レイアウトの画面サイズはセッションを読み込んだときの解像度。幅 × 高さは、それを収める面の大きさ
        SurfaceGeometry geometry = SurfaceRenderer.fit(session, spec.widthBlocks(), spec.heightBlocks()).content();
        if (session == null || session.frame() == null || !session.frame().hasScene()) return false;

        poseStack.pushPose();
        poseStack.translate(offset.x, offset.y, offset.z);
        float scale = geometry.scale();
        poseStack.mulPose(new Quaternionf(turn(spec, camera.getYRot())));
        poseStack.scale(scale, -scale, scale);
        poseStack.translate(-geometry.virtualW() / 2.0, -geometry.virtualH() / 2.0, 0);

        // 発光で描く
        SurfaceStyle style = SurfaceStyle.world(0xF000F0).withOpacity(presence);
        // 表示専用ならホバーは無し。インタラクティブなら、照準から求めたセッションの現在値に任せる
        SurfaceRenderer.draw(sessionId, geometry, style, poseStack, buffer);
        poseStack.popPose();
        return true;
    }
}
