package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.client.Hologram;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceDetail;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ワールドの画面とホログラムを描くかを、距離ではなく見かけの大きさで決める（EF5-5）。 */
class WorldPagePresenceTest {
    private static final double ANY = Double.POSITIVE_INFINITY, NORMAL = SurfaceDetail.scale(70);

    /** 長い辺が {@code blocks} の画面を、{@code distance} 離れて見る。 */
    private static float seen(double blocks, double distance, double limit, double scale) {
        return WorldPagePainter.presence(blocks, distance * distance, limit, scale, SurfaceDetail.FAINTEST);
    }

    @Test
    @DisplayName("大きい画面は、どれだけ離れても見えている限り鮮明。小さい画面は、その前に溶けて消える")
    void aLargeScreenIsSeenFromAfar() {
        assertEquals(1f, seen(16, 384, ANY, NORMAL), "16×16 の看板。描画距離 24 チャンクの端");
        assertEquals(1f, seen(3, 140, ANY, NORMAL));
        assertEquals(1f, seen(1, 45, ANY, NORMAL), "以前は 24 ブロックで 1 色になった");
        assertEquals(0f, seen(1, 72, ANY, NORMAL));
        assertEquals(0f, seen(3, 215, ANY, NORMAL));
    }

    @Test
    @DisplayName("望遠鏡で覗くと、離れて消えた画面がまた見える。広い視野では早く消える")
    void aSpyglassBringsItBack() {
        assertEquals(1f, seen(1, 300, ANY, SurfaceDetail.scale(7)));
        assertEquals(0f, seen(1, 45, ANY, SurfaceDetail.scale(110)));
        assertEquals(1f, seen(1, 45, ANY, -NORMAL), "上下が逆の射影でも同じ");
    }

    @Test
    @DisplayName("設定やホログラムが決めた距離より先は、大きく映っても描かない")
    void aLimitWinsOverTheSize() {
        assertEquals(1f, seen(16, 32, 32, NORMAL));
        assertEquals(0f, seen(16, 32.1, 32, NORMAL));
        assertEquals(ANY, Hologram.at("s", Vec3.ZERO, 1, 1).maxDistance(), "MOD が決めなければ、距離では消えない（以前は 32 ブロックで急に消えた）");
    }

    /**
     * ページは、ブロックの面より深度の刻み 2 つ以上手前にある（丸めても負けない）。間は 0.001 ブロックだが、Minecraft の深度の刻みは距離の 2 乗で
     * 粗くなり、100 ブロック先で約 0.012 ブロックある。実機では、250 ブロック先のページがブロックの面に隠れた。
     */
    @Test
    @DisplayName("どれだけ離れても、斜めから見ても、ページがブロックの面に隠れない")
    void thePageStaysInFrontOfItsBlock() {
        for (int distance : new int[] {3, 16, 48, 100, 180, 250, 384}) for (int turn : new int[] {0, 25, 60}) {
            Matrix4f view = new Matrix4f().perspective((float) Math.toRadians(70), 16 / 9f, GameRenderer.PROJECTION_Z_NEAR, 24 * 16 * 4)
                    .rotateY((float) Math.toRadians(turn));
            PoseStack pose = new PoseStack();
            pose.translate(-0.3, -1.6, -distance - 1); // 南を向いた画面の角。面は distance 先
            WorldPagePainter.toFace(pose, Direction.SOUTH, distance + 16);
            for (int x = 0; x <= 16; x += 4) for (int y = 0; y <= 16; y += 4) {
                Vector3f page = pose.last().pose().transformPosition(x, y, 0, new Vector3f());
                Vector3f block = page.mul(-distance / page.z, new Vector3f()); // 同じ画素に映る、ブロックの面の点
                Vector4f front = view.transform(new Vector4f(page, 1)), back = view.transform(new Vector4f(block, 1));
                if (front.w < 1) continue; // 視野の後ろ
                double steps = (back.z / back.w - front.z / front.w) / 2 * (1 << 24);
                assertTrue(steps >= 2, distance + " ブロック先・" + turn + " 度・(" + x + ", " + y + "): 刻み " + steps + " 個");
                assertEquals((x - 0.3) / (distance - 0.001), page.x / -page.z, 1e-5, "画面の上での位置は、ずれない");
            }
        }
    }

    @Test
    @DisplayName("画素のメモリが足りない間は、もっと大きく映るものから溶ける")
    void theThresholdCanRise() {
        assertEquals(1f, WorldPagePainter.presence(1, 30 * 30, ANY, NORMAL, SurfaceDetail.FAINTEST));
        assertEquals(0f, WorldPagePainter.presence(1, 30 * 30, ANY, NORMAL, 0.03));
        assertTrue(WorldPagePainter.presence(3, 9, ANY, NORMAL, SurfaceDetail.KEPT) == 1f, "目の前の画面は、いつも描く");
    }
}
