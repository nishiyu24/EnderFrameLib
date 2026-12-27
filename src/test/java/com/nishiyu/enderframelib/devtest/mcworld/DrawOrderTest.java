package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.github.bulixengine.extension.scene3d.BufferAttribute;
import io.github.bulixengine.extension.scene3d.BufferGeometry;
import io.github.bulixengine.extension.scene3d.PerspectiveCamera;
import io.github.bulixengine.extension.scene3d.Scene;
import io.github.bulixengine.extension.scene3d.Scene3D;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.OfficialExtensions;
import io.github.bulixengine.host.View;
import java.util.Map;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/**
 * 同じ所に重なる面は、Minecraft と同じく、後に描いた方が見える（草ブロックの側面の色の付いた面・村人の服）。エンジンで実際に描いて確かめるので、エンジンの奥行きの
 * 比べ方の既定が変わっても気づく。
 */
class DrawOrderTest {
    private static final int SIZE = 40, RED = 0xFFFF0000, BLUE = 0xFF0000FF;
    /** z = 0 の、+z を向く四角形。 */
    private static final float[][] CORNERS = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};

    /** 絵の無いアトラス。 */
    private static BlockAtlas empty() {
        return new BlockAtlas(16, 16, new int[256], 16, 16, 1, 0, new BlockAtlas.Sprite[0], new AnimatedSprites.Builder().build(), new short[1], 16);
    }

    private static void quad(VertexConsumer to, float z, int argb) {
        for (float[] c : CORNERS) to.addVertex(c[0], c[1], z).setColor(argb).setUv(0, 0).setUv2(0, 0).setNormal(0, 0, 1);
    }

    /** {@code fill} が置いた物を、z = 5 の目から見た、真ん中の画素。 */
    private static int seen(Consumer<Scene> fill) {
        try (View v = BulixEngine.html("<body style='margin:0'><viewport-3d id='w' style='display:block;width:40px;height:40px'></viewport-3d></body>")
                .size(SIZE, SIZE).extension(OfficialExtensions.scene3d()).build()) {
            v.post(w -> {
                Scene3D api = v.extensions().require(Scene3D.class);
                Scene scene = api.createScene();
                scene.setBackground(0xFF000000);
                PerspectiveCamera camera = scene.createPerspectiveCamera(45, 0.1, 100);
                camera.setPosition(0, 0, 5);
                scene.add(camera);
                fill.accept(scene);
                var window = api.viewport("w").orElseThrow();
                window.setScene(scene);
                window.setCamera(camera);
            }).join();
            v.frame(0, true);
            v.frame(16, true);
            int[] px = v.pixels();
            return px[px.length / 2 + (int) Math.sqrt(px.length) / 2];
        }
    }

    /** 組み立てが {@code colors} の順に出した、同じ所の四角形（{@code RenderType} は試験の JVM では使えないので、受け口は通さない）。 */
    private static QuadSink.Grown laid(int... colors) {
        QuadSink.Grown g = new QuadSink.Grown();
        for (int argb : colors) {
            g.room();
            int n = g.n++;
            for (int k = 0; k < 4; k++) {
                g.position[n * 12 + k * 3] = CORNERS[k][0];
                g.position[n * 12 + k * 3 + 1] = CORNERS[k][1];
                g.color[n * 4 + k] = argb;
            }
        }
        return g;
    }

    @Test
    void theLaterOfTwoFacesInABlockIsSeen() {
        for (int[] order : new int[][] {{RED, BLUE}, {BLUE, RED}}) {
            SectionMesh.Quads q = laid(order).trimmed(false);
            assertEquals(2, q.count());
            assertNull(q.behind, "向こうの色は、透ける組だけが持つ");
            assertEquals(order[1], seen(scene -> {
                int n = q.count();
                float[] color = new float[n * 16], up = new float[n * 12];
                int[] index = new int[n * 6];
                for (int i = 0; i < n * 4; i++) for (int j = 0; j < 4; j++) color[i * 4 + j] = (q.color[i] >> (j == 3 ? 24 : 16 - j * 8) & 255) / 255f;
                for (int i = 1; i < up.length; i += 3) up[i] = 1;
                for (int i = 0; i < n; i++) MeshFiller.quad(index, i * 6, i * 4); // WorldScene と同じ、四角形の順のまま
                BufferGeometry shape = scene.createBufferGeometry();
                shape.setAttribute("position", new BufferAttribute(q.position, 3)).setAttribute("normal", new BufferAttribute(up, 3)).setAttribute("color", new BufferAttribute(color, 4)).setIndex(index);
                scene.add(scene.createMesh(shape, scene.createMaterial().setUnlit(true)));
            }));
        }
    }

    /** 透ける組は、向こうの色を持つ。 */
    @Test
    void onlyClearFacesKnowWhatIsBehind() {
        SectionMesh.Quads q = laid(RED, BLUE).trimmed(true);
        assertNotNull(q.behind);
        assertEquals(8, q.behind.length);
        assertEquals(RED, q.color[0]);
        assertEquals(BLUE, q.color[4]);
    }

    @Test
    void theLaterOfTwoFacesOfAThingIsSeen() {
        Paint plain = new Paint(0, false, false, Paint.Blend.NONE, false, false, false, 0, 1, 0, false, 0);
        for (int[] order : new int[][] {{RED, BLUE}, {BLUE, RED}}) {
            Catcher to = new Catcher(null, t -> { throw new AssertionError(); }, t -> new Matrix4f(), (paint, uv) -> true);
            to.begin(new Vector3f(), new Vector3f(), new Vector3f(0, 0, -1), 0.1f);
            for (int argb : order) quad(to.pen(plain, () -> new Paint.Reading(plain, VertexFormat.Mode.QUADS, false), Matrix4f::new), 0, argb);
            var drawn = new Things.Drawn(0, 0, 0, to.end(), Map.of(), null, null, new Vector3f(), new Vector3f());
            var eye = new Eye(0, 0, 5, new Quaternionf(), 45, SIZE, 1, 0, null, new float[5], null, false, false);
            assertEquals(order[1], seen(scene -> {
                BlockAtlas atlas = empty();
                new ThingScene(scene, scene, atlas, scene.createTexture(16, 16, atlas.page)).update(drawn, eye, 0, 0, null, new double[] {1, 1, 1});
            }));
        }
    }
}
