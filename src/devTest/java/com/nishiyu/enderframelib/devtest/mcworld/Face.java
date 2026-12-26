package com.nishiyu.enderframelib.devtest.mcworld;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * 世界に置いたモニターの、映る面。
 *
 * @param master 見る人から見て左下のブロック
 * @param facing 映る側の向き（水平）
 * @param width  幅と高さ（ブロック）
 */
record Face(BlockPos master, Direction facing, int width, int height) {
    /** 1 CSS px の画素（世界の面は 2 倍で描かれる）。 */
    static final int DENSITY = 2;
    /** 頁の広さの目安（CSS px。2 倍で 1280×720 画素）と、短い辺・長い辺の限り。 */
    private static final double AREA = 640 * 360, SHORT = 160, LONG = 2048;

    /** 見る人の目と画角（{@code look}・{@code up}・{@code left} は長さ 1。{@code fov} は縦の画角、{@code aspect} は幅 ÷ 高さ）。 */
    record Lens(Vec3 eye, Vector3f look, Vector3f up, Vector3f left, double fov, double aspect) {
        private double tall() { return Math.tan(Math.toRadians(fov) / 2); }
    }

    private Direction right() { return facing.getCounterClockWise(); }

    private static Vec3 step(Direction d, double by) { return new Vec3(d.getStepX() * by, d.getStepY() * by, d.getStepZ() * by); }

    // ------------------------------------------------------------------ 頁の大きさ

    /** 1 ブロックの辺を、頁の何 CSS px にするか。 */
    int pageUnits() {
        double wanted = Math.max(Math.sqrt(AREA / (width * height)), SHORT / Math.min(width, height));
        return (int) Math.round(Math.min(wanted, Math.floor(LONG / Math.max(width, height))));
    }

    /** 1 ブロックの辺の、頁の画素。 */
    int pagePixels() { return pageUnits() * DENSITY; }

    // ------------------------------------------------------------------ 場所

    /** 映る面の真ん中。 */
    Vec3 center() { return corner().add(step(right(), width / 2.0)).add(0, height / 2.0, 0); }

    /** 映る面の、見る人から見て左下の角。 */
    private Vec3 corner() { return Vec3.atCenterOf(master).add(step(facing, 0.5)).add(step(right(), -0.5)).add(0, -0.5, 0); }

    AABB box() { return new AABB(master).minmax(new AABB(master.relative(right(), width - 1).above(height - 1))); }

    /** 目 {@code eye} が映る側にいるか。 */
    boolean before(Vec3 eye) {
        Vec3 from = eye.subtract(corner());
        return from.x * facing.getStepX() + from.z * facing.getStepZ() > 0;
    }

    /** 目 {@code eye} が映る側にいて、一番近い所まで {@code most} ブロックより近いか。 */
    boolean reaches(Vec3 eye, double most) { return before(eye) && box().distanceToSqr(eye) < most * most; }

    /** 面の真ん中を見る向き（横・縦。度）。 */
    float[] gaze(Vec3 eye) {
        Vec3 to = center().subtract(eye);
        return new float[] {(float) Math.toDegrees(Math.atan2(-to.x, to.z)), (float) Math.toDegrees(-Math.atan2(to.y, Math.hypot(to.x, to.z)))};
    }

    // ------------------------------------------------------------------ カーソル

    /** 画面の場所（真ん中が 0、右と上が 1）が指す、頁の中の場所。面を正面の側から見ていなければ null。面の外も答える。 */
    @Nullable
    Spot under(Lens l, double x, double y) {
        if (!before(l.eye)) return null;
        double tall = l.tall(), side = -x * tall * l.aspect, rise = y * tall;
        double dx = l.look.x + l.left.x * side + l.up.x * rise, dy = l.look.y + l.left.y * side + l.up.y * rise, dz = l.look.z + l.left.z * side + l.up.z * rise;
        double toward = dx * facing.getStepX() + dz * facing.getStepZ();
        if (toward > -1e-6) return null;
        Vec3 from = l.eye.subtract(corner());
        double t = -(from.x * facing.getStepX() + from.z * facing.getStepZ()) / toward;
        double across = (from.x + dx * t) * right().getStepX() + (from.z + dz * t) * right().getStepZ();
        return new Spot(across * pagePixels(), (height - (from.y + dy * t)) * pagePixels());
    }

    /** 頁の中の場所が見える、画面の場所（{@link #under} の逆）。目の後ろなら null。 */
    double @Nullable [] over(Lens l, Spot at) {
        Vec3 to = corner().add(step(right(), at.x() / pagePixels())).add(0, height - at.y() / pagePixels(), 0).subtract(l.eye);
        double depth = to.x * l.look.x + to.y * l.look.y + to.z * l.look.z;
        if (depth < 1e-6) return null;
        double side = to.x * l.left.x + to.y * l.left.y + to.z * l.left.z, rise = to.x * l.up.x + to.y * l.up.y + to.z * l.up.z;
        return new double[] {-side / depth / l.tall() / l.aspect, rise / depth / l.tall()};
    }
}
