package com.nishiyu.enderframelib.devtest.mcworld;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/**
 * 遊ぶのをやめた後の、モニターを窓とみなした見え方（中のワールドの座標）。カメラは窓の面へまっすぐ向き、斜めから見た分は、目を動かない点として場面をせん断する
 * （奥の物ほど横へずれる）。3D の要素はページの大きさのままでよく、窓の四隅は、いつもページの四隅に来る。
 *
 * <p>せん断は、回す・軸ごとに伸ばす・回す の 3 つに分けられるので、入れ子の 2 つの物で作れる（{@code outer} = 回す・伸ばす、{@code inner} = 回す）。</p>
 */
record Pane(double x, double y, double z, Quaternionf rotation, double fov, double near, Quaternionf outer, double long1, double long2, Quaternionf inner, double fog, Window window) {
    /** いつもの見る人の、窓からの遠さ。 */
    private static final double SEAT = 2.4;

    /** 窓の、中のワールドでの場所: 真ん中・奥の向き・切り口・広さ（ブロック）・ページの高さ（画素）。 */
    record Window(Vec3 at, Cut cut, int width, int height, int pixels) {
        /** 中の人がいた所を、マス目にそろえた窓にする（下の縁が床、手前の面が、いたマスの後ろの面）。 */
        static Window of(Face face, Entity in) {
            var into = in.getDirection();
            var p = in.blockPosition();
            boolean x = into.getAxis() == Direction.Axis.X;
            int plane = (x ? p.getX() : p.getZ()) + (into.getAxisDirection().getStep() > 0 ? 0 : 1), w = face.width(), h = face.height();
            double across = Math.round((x ? in.getZ() : in.getX()) - w / 2.0) + w / 2.0;
            return new Window(new Vec3(x ? plane : across, p.getY() + h / 2.0, x ? across : plane), new Cut(into, plane), w, h, h * face.pagePixels());
        }

        /** 窓の面から奥を見る向き（-Z が奥、+X が右、+Y が上）。 */
        Quaternionf rotation() { return new Quaternionf().rotationY((float) (Math.PI - Math.toRadians(cut.into().toYRot()))); }

        /** 窓の正面に置いた、いつもの見る人（見通し・段・並び順を決める）。 */
        Eye seat(Eye e) {
            double d = SEAT;
            var f = cut.into();
            return new Eye(at.x - f.getStepX() * d, at.y, at.z - f.getStepZ() * d, rotation(), (float) Math.toDegrees(2 * Math.atan(height / 2.0 / d)), pixels, (float) width / height, e.tick(), e.light(), e.fog(), e.sky(), false, e.water());
        }
    }

    /**
     * @param eye  外の目（{@link EyeTracker#outer}。枠を描く目と少しでも違うと、奥が枠と一緒に揺れて、貼った絵に見える）
     * @param from 直前まで見ていた中の目（{@code k} が 1 になるまで、そこから動く）
     */
    static Pane of(Face face, Window w, Vec3 eye, Eye from, double k) {
        Vec3 to = eye.subtract(face.center());
        var out = face.facing();
        var side = out.getCounterClockWise();
        double a = to.x * side.getStepX() + to.z * side.getStepZ(), b = to.y;
        double d = Math.max(0.2, to.x * out.getStepX() + to.z * out.getStepZ());
        var f = w.cut.into();
        Vector3d into = new Vector3d(f.getStepX(), 0, f.getStepZ()), right = new Vector3d(-into.z, 0, into.x);
        double x = w.at.x + right.x * a - into.x * d, y = w.at.y + b, z = w.at.z + right.z * a - into.z * d, fov = Math.toDegrees(2 * Math.atan(w.height / 2.0 / d)), near = Math.max(0.02, d - 0.01);
        Quaternionf turn = w.rotation();
        double sx = a / d, sy = b / d;
        if (k < 1) {
            x = Mth.lerp(k, from.x(), x);
            y = Mth.lerp(k, from.y(), y);
            z = Mth.lerp(k, from.z(), z);
            fov = Mth.lerp(k, from.fov(), fov);
            near = Mth.lerp(k, WorldScene.NEAR, near);
            turn = new Quaternionf(from.rotation()).slerp(turn, (float) k);
            sx *= k;
            sy *= k;
        }
        double m = Math.hypot(sx, sy);
        if (m < 1e-9) return new Pane(x, y, z, turn, fov, near, new Quaternionf(), 1, 1, new Quaternionf(), 1, w);
        // ずれる向き e と奥の向きの平面で [[1, m], [0, 1]]。その特異値分解
        Vector3d e = new Vector3d(right).mul(sx).add(0, sy, 0).div(m);
        double t = 0.5 * Math.atan2(2 * m, -m * m), c = Math.cos(t), s = Math.sin(t);
        double ax = c + m * s, ay = s, bx = m * c - s, by = c, p = Math.hypot(ax, ay), q = Math.hypot(bx, by);
        return new Pane(x, y, z, turn, fov, near, basis(e, into, ax / p, ay / p, bx / q, by / q), p, q, basis(e, into, c, s, -s, c).conjugate(), 1 / Math.sqrt(1 + m * m), w);
    }

    /** 目から、窓の上の点（左上が 0, 0・右下が 1, 1）へ向かい、窓までの {@code k} 倍だけ進んだ所（試し）。どの {@code k} でも、ページの同じ所に映るはず。 */
    Vec3 beyond(double across, double down, double k) {
        Direction f = window.cut.into();
        double a = (across - 0.5) * window.width, b = (0.5 - down) * window.height;
        Vec3 eye = new Vec3(x, y, z);
        return eye.add(window.at.add(-f.getStepZ() * a, b, f.getStepX() * a).subtract(eye).scale(k));
    }

    private static Quaternionf basis(Vector3d e, Vector3d f, double ax, double ay, double bx, double by) {
        Vector3d u = new Vector3d(e).mul(ax).add(f.x * ay, f.y * ay, f.z * ay), v = new Vector3d(e).mul(bx).add(f.x * by, f.y * by, f.z * by), n = new Vector3d(u).cross(v);
        return new Quaternionf(new Quaterniond().setFromNormalized(new Matrix3d(u, v, n)));
    }
}
