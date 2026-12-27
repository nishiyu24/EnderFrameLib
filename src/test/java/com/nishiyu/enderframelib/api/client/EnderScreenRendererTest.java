package com.nishiyu.enderframelib.api.client;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ブロックの画面の描き手（EF8-4 で公開）が、描く範囲と、後ろから見たときを正しく決める。 */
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

    @Test
    void theBoxCoversTheWholeScreen() {
        // 北を向く画面を正面から見ると、右は西
        AABB box = EnderScreenRenderer.bounds(screen(Direction.NORTH, 3, 2, true), POS);
        assertEquals(new AABB(8, 64, 20, 11, 66, 21).inflate(0.05), box);
        assertEquals(new AABB(POS), EnderScreenRenderer.bounds(screen(Direction.NORTH, 3, 2, false), POS), "master でないブロックは自分の分だけ");
    }
}
