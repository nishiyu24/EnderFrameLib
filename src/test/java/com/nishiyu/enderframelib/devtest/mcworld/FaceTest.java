package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** モニターの面: ページの大きさ・届く距離・向く先・カーソルが指す場所。 */
class FaceTest {
    /** ページは、縦横の比がブロックと同じで、広さはどれもほぼ 1280×720。細長くても小さすぎず、テクスチャの上限を超えない。 */
    @Test
    void theSheetHasTheShapeOfTheBlocks() {
        for (int w = 1; w <= 16; w++) for (int h = 1; h <= 16; h++) {
            Face f = new Face(BlockPos.ZERO, Direction.NORTH, w, h);
            int x = f.pagePixels() * w, y = f.pagePixels() * h;
            assertTrue(Math.max(x, y) <= 4096, w + "x" + h + ": " + x + "x" + y);
            assertTrue(Math.min(x, y) >= 256, w + "x" + h + ": " + x + "x" + y);
            if (Math.max(w, h) <= 5 * Math.min(w, h)) assertEquals(1280 * 720, x * y, 1280 * 720 * 0.05, w + "x" + h + ": " + x + "x" + y);
            assertEquals(0, f.pagePixels() % 2, "1 CSS px は 2 画素");
        }
        assertEquals(80, new Face(BlockPos.ZERO, Direction.NORTH, 16, 9).pagePixels());
    }

    /** 北を向いた 4×2 の面（左下が 10,64,5）は、見る人の右 = 西へ延びる。 */
    private static final Face NORTH = new Face(new BlockPos(10, 64, 5), Direction.NORTH, 4, 2);

    @Test
    void theBoxCoversEveryBlock() {
        assertEquals(new Vec3(7, 64, 5), new Vec3(NORTH.box().minX, NORTH.box().minY, NORTH.box().minZ));
        assertEquals(new Vec3(11, 66, 6), new Vec3(NORTH.box().maxX, NORTH.box().maxY, NORTH.box().maxZ));
        assertEquals(new Vec3(9, 65, 5), NORTH.center());
    }

    @Test
    void reachesOnlyFromNearAndInFront() {
        assertTrue(NORTH.reaches(new Vec3(9, 65, 2), 4.5));
        assertTrue(NORTH.reaches(new Vec3(7.5, 65, 1), 4.5), "大きな面は、端の近くに立てば届く");
        assertFalse(NORTH.reaches(new Vec3(9, 65, 0), 4.5));
        assertFalse(NORTH.reaches(new Vec3(9, 65, 7), 4.5), "裏からは届かない");
        assertFalse(NORTH.reaches(new Vec3(Double.NaN, 65, 2), 4.5), "数でない位置");
    }

    /** 面の上の点（照準が当たった所）の、ページの中の場所。左上が 0, 0。 */
    @Test
    void aPointOnTheFaceIsAPlaceOnTheSheet() {
        int px = NORTH.pagePixels();
        for (double[] p : new double[][] {{11, 66, 0, 0}, {7, 64, 4, 2}, {9, 65, 2, 1}, {10.25, 64.5, 0.75, 1.5}}) {
            Spot s = NORTH.at(new Vec3(p[0], p[1], 5));
            assertEquals(p[2] * px, s.x(), 1e-6);
            assertEquals(p[3] * px, s.y(), 1e-6);
        }
    }

    private static final Vector3f SOUTH = new Vector3f(0, 0, 1), UP = new Vector3f(0, 1, 0), EAST = new Vector3f(1, 0, 0);

    /** 正面を見ているとき: カーソルが指すページの場所と、その逆。 */
    @Test
    void theCursorPointsAtTheSheet() {
        Face.Lens lens = new Face.Lens(new Vec3(9, 65, 2), SOUTH, UP, EAST, 90, 2);
        int px = NORTH.pagePixels();
        Spot middle = NORTH.under(lens, 0, 0);
        assertEquals(2 * px, middle.x(), 1e-6);
        assertEquals(px, middle.y(), 1e-6);
        // 3 先の面は、縦に ±3・横に ±6 ブロック見える。画面の右（+x）は西
        Spot corner = NORTH.under(lens, 1 / 6.0, 1 / 3.0);
        assertEquals(3 * px, corner.x(), 1e-6);
        assertEquals(0, corner.y(), 1e-6);
        double[] back = NORTH.over(lens, corner);
        assertEquals(1 / 6.0, back[0], 1e-6);
        assertEquals(1 / 3.0, back[1], 1e-6);
        assertTrue(NORTH.under(lens, 0.9, 0).x() > 4 * px, "面の外も答える（引きずりは、外へ出ても続く）");
    }

    @Test
    void aCursorThatMissesThePlaneIsNowhere() {
        assertNull(NORTH.under(new Face.Lens(new Vec3(9, 65, 2), new Vector3f(0, 0, -1), UP, new Vector3f(-1, 0, 0), 90, 2), 0, 0), "背を向けている");
        assertNull(NORTH.under(new Face.Lens(new Vec3(9, 65, 8), SOUTH, UP, EAST, 90, 2), 0, 0), "裏にいる");
        assertNull(NORTH.over(new Face.Lens(new Vec3(9, 65, 2), new Vector3f(0, 0, -1), UP, new Vector3f(-1, 0, 0), 90, 2), new Spot(0, 0)), "見えない所へは動かせない");
    }

    /** 4 つの向きのどれでも、面の左上がページの左上になる。 */
    @Test
    void everyFacingStartsAtTheTopLeft() {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            Face f = new Face(new BlockPos(3, 70, -4), d, 3, 2);
            Direction right = d.getCounterClockWise();
            Vec3 eye = f.center().add(Vec3.atLowerCornerOf(d.getNormal()).scale(4));
            Vector3f look = new Vector3f(-d.getStepX(), 0, -d.getStepZ()), left = new Vector3f(-right.getStepX(), 0, -right.getStepZ());
            Vec3 topLeft = f.center().add(Vec3.atLowerCornerOf(right.getNormal()).scale(-1.5)).add(0, 1, 0);
            assertEquals(0, new Vec3(3.5, 72, -3.5).add(Vec3.atLowerCornerOf(d.getNormal()).scale(0.5)).add(Vec3.atLowerCornerOf(right.getNormal()).scale(-0.5)).distanceTo(topLeft), 1e-9, d + "");
            Spot s = f.under(new Face.Lens(eye, look, UP, left, 90, 1), -1.5 / 4, 1 / 4.0);
            assertEquals(0, s.x(), 1e-6, d + "");
            assertEquals(0, s.y(), 1e-6, d + "");
        }
    }
}
