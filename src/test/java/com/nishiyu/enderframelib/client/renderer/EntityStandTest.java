package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.state.EntityPose;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** {@code <mc-entity>} のエンティティの立ち方（EF14-2）。エンティティは足元が原点で、正面が +Z。ページは右が +X、下が +Y、手前が +Z。 */
class EntityStandTest {
    private static final Vector3f FACE = new Vector3f(0, 0, 1), HEAD = new Vector3f(0, 1, 0);

    /** 足元から {@code way} へ 1 ブロックの向きが、ページではどちらか（長さは px）。 */
    private static Vector3f shown(EntityPose pose, Vector3f way, double now) {
        var matrix = EntityStand.matrix(pose, 100, 200, 2, now);
        return matrix.transformPosition(new Vector3f(way)).sub(matrix.transformPosition(new Vector3f()));
    }

    private static void points(float x, float y, float z, Vector3f got) {
        assertTrue(got.distance(x, y, z) < 1e-3, () -> "(" + x + ", " + y + ", " + z + ") でなく " + got);
    }

    @Test
    void itLooksWhereThePoseSays() {
        EntityPose front = EntityPose.facing(0).withPitch(0);
        float px = 36; // 幅 100 の 0.72 倍に、高さ 2 を収める
        points(0, 0, px, shown(front, FACE, 0));
        points(0, -px, 0, shown(front, HEAD, 0));
        points(px, 0, 0, shown(EntityPose.facing(90).withPitch(0), FACE, 0));
        points(0, 0, -px, shown(EntityPose.facing(180).withPitch(0), FACE, 0));
        points(0, 0, px, shown(front.withPitch(90), HEAD, 0)); // 真上から見ると、頭が手前
        points(0, 0, -px, shown(front.withPitch(-90), HEAD, 0));
        points(0, 0, 2 * px, shown(front.withScale(2), FACE, 0));
    }

    @Test
    void onlyATurningOneFollowsTheClock() {
        points(36, 0, 0, shown(EntityPose.TURNING.withPitch(0), FACE, 3_000));
        points(0, 0, 36, shown(EntityPose.TURNING.withPitch(0), FACE, 24_000));
        points(0, 0, 36, shown(EntityPose.TURNING.withPitch(0).asStill(), FACE, 3_000));
    }

    /** 足元は箱の中央の下寄り。小さいエンティティは、箱いっぱいには広げない。 */
    @Test
    void itStandsNearTheBottomOfTheBox() {
        Vector3f feet = EntityStand.matrix(EntityPose.TURNING, 100, 200, 2, 777).transformPosition(new Vector3f());
        assertEquals(50, feet.x, 1e-3);
        assertEquals(176, feet.y, 1e-3);
        assertEquals(EntityStand.matrix(EntityPose.TURNING, 100, 200, 0.8f, 0), EntityStand.matrix(EntityPose.TURNING, 100, 200, 0.3f, 0));
    }
}
