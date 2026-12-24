package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * ワールドに置いた画面とプレイヤーの距離（EF2-7）。閲覧と操作の検査が全てここを使う。
 * 距離は、画面が占める箱の最も近い点まで測る（画面は 16×16 ブロックまであるので、左下の 1 点では反対の端が遠くなる）。
 */
@ApiStatus.Internal
public final class ScreenReach {

    /** 閲覧を許す距離。ブロックエンティティを描く距離（64）に、カメラとプレイヤーの位置の差の分を足す。 */
    public static final double VIEW = 72.0;
    /** 操作を許す距離。プレイヤーの手の届く距離（約 5）に余裕を持たせる。 */
    public static final double INTERACT = 12.0;

    private ScreenReach() {}

    /** {@code player} から {@code level} の {@code pos} にある画面（画面でなければそのブロック）が {@code range} 以内か。読み込まれていない場所は届かない。 */
    public static boolean within(ServerPlayer player, @Nullable Level level, BlockPos pos, double range) {
        return distanceSqr(player, level, pos) <= range * range;
    }

    /** 最も近い点までの距離の 2 乗。別のディメンション・読み込まれていない場所は無限大。 */
    public static double distanceSqr(ServerPlayer player, @Nullable Level level, BlockPos pos) {
        if (level == null || player.level() != level || !level.isLoaded(pos)) return Double.POSITIVE_INFINITY;
        return box(level.getBlockEntity(pos), pos).distanceToSqr(player.position());
    }

    /** {@code pos} の画面の全体が占める箱。画面でなければブロック 1 つ。 */
    static AABB box(@Nullable BlockEntity be, BlockPos pos) {
        return be instanceof WebScreenBlockEntity screen && screen.isActive() ? screenBox(screen, pos) : new AABB(pos);
    }

    static AABB screenBox(WebScreenBlockEntity screen, BlockPos pos) {
        Direction facing = screen.getFacing();
        if (facing == null || facing.getAxis().isVertical()) return new AABB(pos);
        BlockPos master = screen.getScreenMasterPos() != null ? screen.getScreenMasterPos() : pos;
        BlockPos corner = master.relative(facing.getCounterClockWise(), Math.max(1, screen.getScreenWidth()) - 1)
                .above(Math.max(1, screen.getScreenHeight()) - 1);
        return AABB.encapsulatingFullBlocks(master, corner);
    }
}
