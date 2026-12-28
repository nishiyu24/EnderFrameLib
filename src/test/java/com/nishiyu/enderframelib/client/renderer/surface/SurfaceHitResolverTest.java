package com.nishiyu.enderframelib.client.renderer.surface;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/** 照準の先の画面のブロックを、頁として操作するか、ただのブロックとして扱うか（EF5-1）。 */
public class SurfaceHitResolverTest {

    private record Screen(boolean isActive, boolean isInteractive) implements WebScreenBlockEntity {
        @Override public boolean isMaster() { return true; }
        @Override public BlockPos getScreenMasterPos() { return BlockPos.ZERO; }
        @Override public Direction getFacing() { return Direction.NORTH; }
        @Override public int getScreenWidth() { return 1; }
        @Override public int getScreenHeight() { return 1; }
        @Override public String getSessionId() { return "s"; }
    }

    private static final Screen USED = new Screen(true, true), LOOKED_AT = new Screen(true, false), OFF = new Screen(false, true);

    @Test
    void onlyTheFrontOfADrawnScreenIsThePage() {
        assertTrue(SurfaceHitResolver.usable(USED, USED, Direction.NORTH));
        assertFalse(SurfaceHitResolver.usable(USED, USED, Direction.SOUTH), "裏");
        assertFalse(SurfaceHitResolver.usable(USED, USED, Direction.UP), "上の面");
        assertFalse(SurfaceHitResolver.usable(OFF, OFF, Direction.NORTH), "描いていない画面");
    }

    /** 機械の面の計器のような、見るだけの画面は、ブロックとして使える（右クリックで機械の画面が開く）。左下のブロックが全体の分を決める。 */
    @Test
    void aScreenThatIsOnlyLookedAtStaysABlock() {
        assertFalse(SurfaceHitResolver.usable(LOOKED_AT, LOOKED_AT, Direction.NORTH));
        assertFalse(SurfaceHitResolver.usable(USED, LOOKED_AT, Direction.NORTH));
        assertTrue(SurfaceHitResolver.usable(LOOKED_AT, USED, Direction.NORTH));
    }
}
