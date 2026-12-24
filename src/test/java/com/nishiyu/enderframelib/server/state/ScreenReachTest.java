package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 画面が占める箱（EF2-7）。master は正面から見て左下。 */
class ScreenReachTest {

    private static final BlockPos AT = new BlockPos(10, 64, 20);

    private record Screen(BlockPos getScreenMasterPos, Direction getFacing, int getScreenWidth, int getScreenHeight)
            implements WebScreenBlockEntity {
        @Override public boolean isMaster() { return true; }
        @Override public String getSessionId() { return "s"; }
    }

    private static AABB box(Direction facing, int w, int h) {
        return ScreenReach.screenBox(new Screen(AT, facing, w, h), AT);
    }

    @Test
    @DisplayName("右と上へ広がる画面の全体を含む（4 方向）")
    void theBoxCoversTheWholeScreen() {
        assertEquals(new AABB(10, 64, 20, 26, 80, 21), box(Direction.SOUTH, 16, 16));
        assertEquals(new AABB(8, 64, 20, 11, 66, 21), box(Direction.NORTH, 3, 2));
        assertEquals(new AABB(10, 64, 18, 11, 66, 21), box(Direction.EAST, 3, 2));
        assertEquals(new AABB(10, 64, 20, 11, 66, 23), box(Direction.WEST, 3, 2));
    }

    @Test
    @DisplayName("向きや大きさを答えない画面は 1 ブロックとして扱う")
    void incompleteScreensAreOneBlock() {
        assertEquals(new AABB(AT), box(null, 3, 2));
        assertEquals(new AABB(AT), box(Direction.UP, 3, 2));
        assertEquals(new AABB(AT), box(Direction.SOUTH, 0, 0));
    }
}
