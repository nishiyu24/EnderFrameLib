package com.nishiyu.enderframelib.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;

/** ワールドに置いた画面が占める箱。描く側（クライアント）と、ページと操作の検査（サーバー）が同じ箱を使う。 */
@ApiStatus.Internal
public final class ScreenSpace {

    private ScreenSpace() {}

    /** {@code pos} のブロックが属す画面の全体が占める箱。左下（master）から、正面から見て右へ幅、上へ高さ。向きを答えない画面は、描くのと同じく北向き。 */
    public static AABB box(WebScreenBlockEntity screen, BlockPos pos) {
        Direction facing = screen.getFacing();
        if (facing == null || facing.getAxis().isVertical()) facing = Direction.NORTH;
        BlockPos master = screen.getScreenMasterPos() != null ? screen.getScreenMasterPos() : pos;
        BlockPos corner = master.relative(facing.getCounterClockWise(), Math.max(1, screen.getScreenWidth()) - 1)
                .above(Math.max(1, screen.getScreenHeight()) - 1);
        return AABB.encapsulatingFullBlocks(master, corner);
    }

    /** 画面の最も近い点までの距離の 2 乗（画面は 16×16 ブロックまであるので、左下の 1 点から測ると、反対の端の前に立つ人が遠くなる）。 */
    public static double distanceSqr(WebScreenBlockEntity screen, BlockPos pos, Vec3 from) {
        return box(screen, pos).distanceToSqr(from);
    }
}
