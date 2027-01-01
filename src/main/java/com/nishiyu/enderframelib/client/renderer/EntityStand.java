package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.state.EntityPose;
import org.joml.Matrix4f;

/** ページの箱の中に、エンティティをどう立たせるか（計算だけ）。 */
final class EntityStand {
    /** 1 回りの時間（ミリ秒）。 */
    private static final double TURN_MS = 12_000;
    /** 箱の辺に対する、背の高さ。 */
    private static final float FILL = 0.72f;
    /** これより低いものは、この高さとして拡大する（小さい生き物が箱いっぱいにならないように）。 */
    private static final float LEAST_HEIGHT = 0.8f;
    /** ページの絵の手前から奥までの、真ん中あたり。 */
    private static final float DEPTH = 100f;

    private EntityStand() {}

    /**
     * 足元が原点で南（+Z）を向いて立つエンティティを、左上が原点の {@code w × h}（CSS px。y は下、z は手前が正）へ置く変換。足元は、箱の下寄り。
     *
     * @param now ページの時刻（ミリ秒。回っているものだけが使う）
     */
    static Matrix4f matrix(EntityPose pose, float w, float h, float height, double now) {
        float scale = Math.min(w, h) * FILL / Math.max(LEAST_HEIGHT, height) * pose.scale();
        double yaw = pose.turning() ? now % TURN_MS / TURN_MS * 360 : pose.yawDegrees();
        return new Matrix4f().translation(w * 0.5f, h * 0.88f, DEPTH).scale(scale, -scale, scale)
                .rotateX((float) Math.toRadians(pose.pitchDegrees())).rotateY((float) Math.toRadians(yaw));
    }
}
