package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Minecraft が掛ける揺れから、目の場所と向きを読む所。 */
class EyeTest {
    /** 揺れを掛けた行列で描いた絵と、読んだ目と向きだけで描いた絵が、同じになる。 */
    @Test
    void theSwayIsAnEyeThatMoves() {
        Vector3f thing = new Vector3f(3, -2, -7);
        for (float walked = 0; walked < 2; walked += 0.23f) for (float yaw : new float[] {0, 1.3f, -2.6f}) {
            float a = walked * (float) Math.PI, size = 0.1f;
            // 傷ついた傾き・GameRenderer#bobView の順
            Matrix4f sway = new Matrix4f().rotateZ(0.2f).translate((float) Math.sin(a) * size * 0.5f, -Math.abs((float) Math.cos(a) * size), 0).rotateZ((float) Math.sin(a) * size * 0.05f).rotateX(Math.abs((float) Math.cos(a - 0.2f)) * size * 0.09f);
            Quaternionf camera = new Quaternionf().rotationYXZ(yaw, 0.4f, 0), q = new Quaternionf(camera);
            Vector3f drawn = sway.transformPosition(new Quaternionf(camera).conjugate().transform(new Vector3f(thing)));
            Vector3f eye = EyeTracker.shift(q, sway), seen = new Quaternionf(q).conjugate().transform(new Vector3f(thing).sub(eye));
            assertEquals(0, seen.distance(drawn), 1e-5, walked + " " + yaw + ": " + seen + " " + drawn);
        }
    }
}
