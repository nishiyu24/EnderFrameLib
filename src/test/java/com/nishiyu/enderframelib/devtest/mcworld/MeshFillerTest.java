package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

/** 縮小版の並べ方。 */
class MeshFillerTest {
    /** 段どうしが 1 枚の中で重ならない。 */
    @Test
    void theLevelsDoNotOverlap() {
        for (int[] size : new int[][] {{1024, 512}, {2048, 1024}, {64, 128}}) {
            int w = size[0], h = size[1], levels = 5;
            boolean[] used = new boolean[BlockAtlas.pageWidth(w, levels) * h];
            for (int k = 0; k < levels; k++) {
                int x0 = BlockAtlas.originX(w, k), y0 = BlockAtlas.originY(h, k);
                for (int y = y0; y < y0 + (h >> k); y++) for (int x = x0; x < x0 + (w >> k); x++) {
                    int at = y * BlockAtlas.pageWidth(w, levels) + x;
                    assertFalse(used[at], "段 " + k + " の " + x + ", " + y);
                    used[at] = true;
                }
            }
        }
    }

    @Test
    void splitsAQuadLikeMinecraft() {
        int[] out = new int[6];
        MeshFiller.quad(out, 0, 4);
        assertArrayEquals(new int[] {4, 5, 6, 6, 7, 4}, out);
    }
}
