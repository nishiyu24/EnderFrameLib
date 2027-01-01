package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.api.state.EntityPose;
import org.jetbrains.annotations.Nullable;

/**
 * ページのエンティティの向き（{@link EntityPose}）を、ページの値として運ぶ形（EF14-2）。値と同じに運ぶので、後から見る人・差分だけを送ること・ブロックと
 * 一緒の保存・画面を開き直したときの引き継ぎは、値の仕組みがそのまま受け持つ。
 */
public final class EntityPoses {
    /** ページの変数（{@code {{@…}}}）の頭の字で始め、ページを作る人の鍵と重ならないようにする。 */
    private static final String PREFIX = "@entity:";

    private EntityPoses() {}

    /** {@code id} の要素の向きを入れる鍵。 */
    public static String key(String elementId) {
        if (elementId.isEmpty()) throw new IllegalArgumentException("the element needs an id");
        return PREFIX + elementId;
    }

    /** 値にする文字（null なら null。値を消す）。 */
    public static @Nullable String text(@Nullable EntityPose pose) {
        if (pose == null) return null;
        return pose.yawDegrees() + " " + pose.pitchDegrees() + " " + pose.scale() + " " + (pose.still() ? "still" : pose.turning() ? "turning" : "facing");
    }

    /** {@link #text} の逆。無い・読めないなら、何も決めていないときの姿。 */
    public static EntityPose read(@Nullable String text) {
        String[] parts = text != null ? text.split(" ") : new String[0];
        if (parts.length != 4) return EntityPose.TURNING;
        try {
            return new EntityPose(Float.parseFloat(parts[0]), Float.parseFloat(parts[1]), Float.parseFloat(parts[2]), parts[3].equals("turning"), parts[3].equals("still"));
        } catch (IllegalArgumentException e) { // 数でないときも（NumberFormatException）
            return EntityPose.TURNING;
        }
    }
}
