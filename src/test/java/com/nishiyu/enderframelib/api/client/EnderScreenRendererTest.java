package com.nishiyu.enderframelib.api.client;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.renderer.TestProjection;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.server.state.TestBlockEntityHelper;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ブロックの画面のレンダラー（EF8-4 で公開）が、描く範囲と、後ろから見たときを正しく決める。 */
class EnderScreenRendererTest {
    private static final BlockPos POS = new BlockPos(10, 64, 20);

    private static WebScreenBlockEntity screen(Direction facing, int width, int height, boolean master) {
        return new WebScreenBlockEntity() {
            @Override public boolean isMaster() { return master; }
            @Override public BlockPos getScreenMasterPos() { return POS; }
            @Override public Direction getFacing() { return facing; }
            @Override public int getScreenWidth() { return width; }
            @Override public int getScreenHeight() { return height; }
            @Override public String getSessionId() { return "none"; }
        };
    }

    @Test
    void theScreenIsDrawnOnlyFromItsFront() {
        WebScreenBlockEntity north = screen(Direction.NORTH, 1, 1, true), east = screen(Direction.EAST, 1, 1, true);
        assertTrue(EnderScreenRenderer.isInFront(north, POS, new Vec3(10.5, 64, 15)));
        assertFalse(EnderScreenRenderer.isInFront(north, POS, new Vec3(10.5, 64, 25)));
        assertFalse(EnderScreenRenderer.isInFront(north, POS, new Vec3(10.5, 64, 20.4)), "ブロックの中は、面の後ろ");
        assertTrue(EnderScreenRenderer.isInFront(east, POS, new Vec3(15, 64, 20.5)));
        assertFalse(EnderScreenRenderer.isInFront(east, POS, new Vec3(5, 64, 20.5)));
    }

    /** 大きく見えれば、Minecraft の既定の 64 ブロックより遠くても描く（EF5-5）。望遠鏡で覗いた 1×1 の画面も、近くの大きい画面も、同じ見かけの大きさ。 */
    @Test
    void aScreenThatLooksBigIsDrawnBeyond64Blocks() {
        Vec3 near = Vec3.atCenterOf(POS).add(0, 0, 60), far = Vec3.atCenterOf(POS).add(0, 0, 300);
        assertTrue(shown(near, 110), "64 ブロックまでは、レンダラーがページのほかにも描くので、いつも呼ぶ");
        assertTrue(shown(far, 7));
        assertFalse(shown(far, 70), "見分けられない大きさなら呼ばない");
    }

    /** プレイヤーが距離を縮めれば、大きく見えても描かない（EF5-2）。 */
    @Test
    void thePlayersDistanceEndsItSooner() {
        Vec3 far = Vec3.atCenterOf(POS).add(0, 0, 300);
        EnderFrameBuiltInConfig config = EnderFrameBuiltInConfig.CURRENT;
        int was = config.worldDistance;
        config.worldDistance = 56;
        try {
            assertFalse(shown(far, 7));
        } finally {
            config.worldDistance = was;
        }
        assertTrue(shown(far, 7));
    }

    /** 縦の視野角 {@code fov} 度で、{@code camera} から 1×1 の画面を描くか。 */
    private static boolean shown(Vec3 camera, double fov) {
        return TestProjection.with(fov, () -> draws(new EnderScreenRenderer<>(new BlockEntityRendererProvider.Context(null, null, null, null, null, null)), camera));
    }

    @SuppressWarnings("unchecked")
    private static <T extends BlockEntity & WebScreenBlockEntity> boolean draws(EnderScreenRenderer<T> renderer, Vec3 camera) {
        return renderer.shouldRender((T) TestBlockEntityHelper.createMockScreen(POS, "none"), camera);
    }

    @Test
    void theBoxCoversTheWholeScreen() {
        // 北を向く画面を正面から見ると、右は西
        AABB box = EnderScreenRenderer.bounds(screen(Direction.NORTH, 3, 2, true), POS);
        assertEquals(new AABB(8, 64, 20, 11, 66, 21).inflate(0.05), box);
        assertEquals(new AABB(POS), EnderScreenRenderer.bounds(screen(Direction.NORTH, 3, 2, false), POS), "master でないブロックは自分の分だけ");
    }
}
