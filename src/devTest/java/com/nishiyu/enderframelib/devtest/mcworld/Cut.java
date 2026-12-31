package com.nishiyu.enderframelib.devtest.mcworld;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * 遊ぶのをやめた後の、窓の面（マス目に沿う）。手前のブロックは無いものとして、切り口に面を作らせる。
 *
 * @param into  窓の奥の向き（水平）
 * @param plane 奥の側の最初のブロックの、手前の面の座標
 */
record Cut(Direction into, int plane) {
    private boolean x() { return into.getAxis() == Direction.Axis.X; }

    int sign() { return into.getAxisDirection().getStep(); }

    /** 窓より手前のブロックか。 */
    boolean front(int x, int z) { return sign() > 0 ? (x() ? x : z) < plane : (x() ? x : z) >= plane; }

    /** 窓より奥の点か。 */
    boolean behind(Vec3 at) { return ((x() ? at.x : at.z) - plane) * sign() > 0; }

    /** 区画の全部が、窓より手前か。 */
    boolean frontSection(int sx, int sz) {
        int s = x() ? sx : sz;
        return sign() > 0 ? (s << 4) + 15 < plane : s << 4 >= plane;
    }

    /** 奥の側の最初の区画。 */
    int first() { return (sign() > 0 ? plane : plane - 1) >> 4; }

    /** 切ったときに形が変わる区画か（奥の側の最初と、そのすぐ手前）。 */
    boolean touches(int sx, int sz) {
        int s = x() ? sx : sz;
        return s == first() || s == first() - sign();
    }
}
