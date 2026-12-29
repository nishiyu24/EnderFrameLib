package com.nishiyu.enderframelib.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 画面が占める箱（EF2-7・EF5-5）。master は正面から見て左下。 */
class ScreenSpaceTest {
    private static final BlockPos AT = new BlockPos(10, 64, 20);

    private record Screen(BlockPos getScreenMasterPos, Direction getFacing, int getScreenWidth, int getScreenHeight) implements WebScreenBlockEntity {
        @Override public boolean isMaster() { return true; }
        @Override public String getSessionId() { return "s"; }
    }

    private static AABB box(Direction facing, int w, int h) { return ScreenSpace.box(new Screen(AT, facing, w, h), AT); }

    @Test
    @DisplayName("右と上へ広がる画面の全体を含む（4 方向）。master でないブロックから聞いても同じ")
    void theBoxCoversTheWholeScreen() {
        assertEquals(new AABB(10, 64, 20, 26, 80, 21), box(Direction.SOUTH, 16, 16));
        assertEquals(new AABB(8, 64, 20, 11, 66, 21), box(Direction.NORTH, 3, 2));
        assertEquals(new AABB(10, 64, 18, 11, 66, 21), box(Direction.EAST, 3, 2));
        assertEquals(new AABB(10, 64, 20, 11, 66, 23), box(Direction.WEST, 3, 2));
        assertEquals(box(Direction.SOUTH, 16, 16), ScreenSpace.box(new Screen(AT, Direction.SOUTH, 16, 16), AT.offset(5, 5, 0)));
        assertEquals(new AABB(AT), ScreenSpace.box(new Screen(null, Direction.SOUTH, 1, 1), AT), "master の場所を答えない画面は、聞いた場所");
    }

    @Test
    @DisplayName("向きを答えない画面は、描くのと同じ北向き。大きさを答えない画面は 1 ブロック")
    void incompleteScreensHaveABoxToo() {
        assertEquals(box(Direction.NORTH, 3, 2), box(null, 3, 2));
        assertEquals(box(Direction.NORTH, 3, 2), box(Direction.UP, 3, 2));
        assertEquals(new AABB(AT), box(Direction.SOUTH, 0, 0));
    }

    @Test
    @DisplayName("距離は、画面の最も近い点まで測る")
    void theDistanceIsToTheNearestPoint() {
        assertEquals(9, ScreenSpace.distanceSqr(new Screen(AT, Direction.SOUTH, 16, 16), AT, new Vec3(25.5, 79.5, 24)), "右上の端の前。左下の 1 点からは 22 ブロック");
    }
}
