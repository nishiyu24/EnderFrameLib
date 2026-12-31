package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.api.ScreenSpace;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.config.ServerSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * ワールドに置いた画面とプレイヤーの距離（EF2-7）。閲覧と操作の検査が全てここを使う。
 * 距離は、画面が占める箱（{@link ScreenSpace#box}）の最も近い点まで測る。
 */
public final class ScreenReach {

    /** 何も確かめずに閲覧を許す距離。まだチャンクを送り終えていない、入ったばかりの人にも見せられる。 */
    private static final double NEAR = 72.0;

    private ScreenReach() {}

    /** 操作を許す距離（運営の設定）。プレイヤーの手の届く距離（約 5）に余裕を持たせる。 */
    public static double interact() {
        return ServerSettings.now().reach();
    }

    /** {@code player} から {@code level} の {@code pos} にある画面（画面でなければそのブロック）が {@code range} 以内か。読み込まれていない場所は届かない。 */
    public static boolean within(ServerPlayer player, @Nullable Level level, BlockPos pos, double range) {
        return distanceSqr(player, level, pos) <= range * range;
    }

    /**
     * {@code pos} の画面のページを {@code player} に渡してよいか。近くの人と、画面のあるチャンクを送ってある人（EF5-5）: 大きい画面と望遠鏡で覗いた
     * 画面は遠くからでも見えるが、どれだけ大きく映るかはクライアントしか知らない。チャンクを送ってあれば、画面のブロックは既に渡っている。
     */
    public static boolean canView(ServerPlayer player, @Nullable Level level, BlockPos pos) {
        double distance = distanceSqr(player, level, pos);
        return distance <= NEAR * NEAR || distance < Double.POSITIVE_INFINITY && player.getChunkTrackingView().contains(new ChunkPos(pos));
    }

    /** 最も近い点までの距離の 2 乗。別のディメンション・読み込まれていない場所は無限大。 */
    public static double distanceSqr(ServerPlayer player, @Nullable Level level, BlockPos pos) {
        if (level == null || player.level() != level || !level.isLoaded(pos)) return Double.POSITIVE_INFINITY;
        return box(level.getBlockEntity(pos), pos).distanceToSqr(player.position());
    }

    /** {@code pos} の画面の全体が占める箱。画面でなければブロック 1 つ。 */
    private static AABB box(@Nullable BlockEntity be, BlockPos pos) {
        return be instanceof WebScreenBlockEntity screen && screen.isActive() ? ScreenSpace.box(screen, pos) : new AABB(pos);
    }
}
