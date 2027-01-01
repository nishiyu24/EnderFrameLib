package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SurfaceHit;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 照準とホログラムの面の交点が、描画の変換の逆でセッションのピクセルに直ること。 */
public class HologramPickTest {

    private static SessionContext session() {
        SessionContext s = new SessionContext("holo");
        s.requestResize(640, 360);
        com.nishiyu.enderframelib.client.SessionTesting.step(s); // 照準の逆写像は確定したフレームの大きさで解く（M3f-9b）
        return s;
    }

    private static final Hologram HOLO = Hologram.at("holo", new Vec3(0, 64, 0), 2f, 1.125f).asInteractive();

    @Test
    void centerAndOffsetMapToPixels() {
        SurfaceHit center = HologramRenderer.pick(HOLO, new Vec3(0, 64, 5), new Vec3(0, 0, -1), 0f, session(), 6);
        assertNotNull(center);
        assertEquals(320, center.pixelX(), 1e-6);
        assertEquals(180, center.pixelY(), 1e-6);
        assertEquals(5, center.distance(), 1e-6);
        assertNull(center.masterPos());

        // 正面から見て右へ 0.5、上へ 0.28125 ブロック
        SurfaceHit offset = HologramRenderer.pick(HOLO, new Vec3(0.5, 64.28125, 5), new Vec3(0, 0, -1), 0f, session(), 6);
        assertEquals(480, offset.pixelX(), 1e-6);
        assertEquals(90, offset.pixelY(), 1e-6);
    }

    @Test
    void backSideOutsideAndOutOfReachMiss() {
        assertNull(HologramRenderer.pick(HOLO, new Vec3(0, 64, -5), new Vec3(0, 0, 1), 0f, session(), 6), "裏側");
        assertNull(HologramRenderer.pick(HOLO, new Vec3(1.5, 64, 5), new Vec3(0, 0, -1), 0f, session(), 6), "面の外");
        assertNull(HologramRenderer.pick(HOLO, new Vec3(0, 64, 9), new Vec3(0, 0, -1), 0f, session(), 6), "届かない");
    }

    /** 書いている間・押している間は、面の外の点も要る（外を押して閉じる・外で離す。EF5-1）。 */
    @Test
    void beyondTheEdgeThePlaneStillHasAPoint() {
        SurfaceHit beyond = HologramRenderer.onPlane(HOLO, new Vec3(1.5, 64, 5), new Vec3(0, 0, -1), 0f, session(), 6);
        assertEquals(800, beyond.pixelX(), 1e-6);
        assertEquals(180, beyond.pixelY(), 1e-6);
        assertNull(HologramRenderer.onPlane(HOLO, new Vec3(0, 64, -5), new Vec3(0, 0, 1), 0f, session(), 6), "裏側");
    }

    private static void hits(double pixelX, double pixelY, Hologram holo, Vec3 from, Vec3 look, float cameraYaw) {
        SurfaceHit hit = HologramRenderer.pick(holo, from, look, cameraYaw, session(), 6);
        assertNotNull(hit, holo.toString());
        assertEquals(pixelX, hit.pixelX(), 1e-4, holo.toString());
        assertEquals(pixelY, hit.pixelY(), 1e-4, holo.toString());
    }

    /** 机（上向き）・天井（下向き）・右へ寝かせた面で、押した所がページの座標に合う（EF14-2）。右へ 0.5、ページの上へ 0.28125 ブロックの点。 */
    @Test
    void aTiltedFaceIsHitWhereItIsDrawn() {
        // 上を向く机: 南に立って見下ろすと、ページの上は向こう（北、-Z）
        hits(480, 90, HOLO.withTilt(-90, 0), new Vec3(0.5, 69, -0.28125), new Vec3(0, -1, 0), 0f);
        // 下を向く天井: 南に立って見上げると、ページの上は手前（南、+Z）
        hits(480, 90, HOLO.withTilt(90, 0), new Vec3(0.5, 59, 0.28125), new Vec3(0, 1, 0), 0f);
        // 時計回りに 90 度: ページの上は、見る人の右
        hits(480, 90, HOLO.withTilt(0, 90), new Vec3(0.28125, 63.5, 5), new Vec3(0, 0, -1), 0f);
        // 西（-X）向きの机: ページの上は東、右は南
        hits(480, 90, HOLO.withYaw(90).withTilt(-90, 0), new Vec3(0.28125, 69, 0.5), new Vec3(0, -1, 0), 0f);
        // いつも見る人の方を向くものも、傾きは残る。東（+X）を見るカメラ（yaw -90）には、西を向く
        hits(480, 90, HOLO.asBillboard().withTilt(-90, 0), new Vec3(0.28125, 69, 0.5), new Vec3(0, -1, 0), -90f);
        assertNull(HologramRenderer.pick(HOLO.withTilt(-90, 0), new Vec3(0, 59, 0), new Vec3(0, 1, 0), 0f, session(), 6), "机の裏（下から）");
    }

    /** どの傾きでも、描く変換で置いたページの点を、斜めから狙うと、その点に戻る。変換は、描く側と別に、Minecraft の回し方で組む。 */
    @Test
    void everyTiltRoundTrips() {
        SessionContext session = session();
        for (float yaw = -150; yaw <= 180; yaw += 55) for (float pitch = -90; pitch <= 90; pitch += 36) for (float roll = -170; roll <= 170; roll += 68) {
            Hologram holo = HOLO.withYaw(yaw).withTilt(pitch, roll);
            org.joml.Matrix4f drawn = new org.joml.Matrix4f().translate(0, 64, 0).rotate(com.mojang.math.Axis.YP.rotationDegrees(-yaw))
                    .rotate(com.mojang.math.Axis.XP.rotationDegrees(pitch)).rotate(com.mojang.math.Axis.ZP.rotationDegrees(-roll));
            org.joml.Vector3f at = drawn.transformPosition(new org.joml.Vector3f(0.7f, -0.3f, 0));
            org.joml.Vector3f eye = drawn.transformPosition(new org.joml.Vector3f(-0.9f, 1.2f, 2.5f));
            SurfaceHit hit = HologramRenderer.pick(holo, new Vec3(eye), new Vec3(at).subtract(new Vec3(eye)), 0f, session, 6);
            assertNotNull(hit, holo.toString());
            assertEquals(320 + 0.7 * 320, hit.pixelX(), 0.02, holo.toString());
            assertEquals(180 + 0.3 * 320, hit.pixelY(), 0.02, holo.toString());
        }
    }

    @Test
    void yawRotatesTheFace() {
        // yaw 90 度: 描画は Y 軸回りに -90 度回すので、正面は -X 側を向く。-X 側から +X 向きに見て中心に当たる
        SurfaceHit hit = HologramRenderer.pick(HOLO.withYaw(90f).asInteractive(), new Vec3(-5, 64, 0), new Vec3(1, 0, 0), 0f, session(), 6);
        assertNotNull(hit);
        assertEquals(320, hit.pixelX(), 1e-6);
        assertNull(HologramRenderer.pick(HOLO.withYaw(90f).asInteractive(), new Vec3(0, 64, 5), new Vec3(0, 0, -1), 0f, session(), 6));
    }
}
