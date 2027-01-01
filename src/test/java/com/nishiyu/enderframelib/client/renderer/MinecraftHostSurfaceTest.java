package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.EntitySpecs;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceFog;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Minecraft の中の面をコアだけで描くための振り分け（M3a）: Minecraft だけが描ける中身はエンジンの公開の拡張の口（{@link McContent}。
 * アイテム・頭は画像の口、エンティティ・場面は要素のレンダラー、Minecraft の書体は書体の口。M6f-7F）で渡し、それ以外（画像・動画・キャンバス・流体・効果の
 * アイコン・システムの書体の文字）はコアが描く。ここが漏れると、その中身は黙って消える（旧レンダラへ落とす経路はもう無い）。
 */
class MinecraftHostSurfaceTest {

    /**
     * セッションのビューに {@code body} を読み（白の地）、{@code act} の後に描いた画素（公開の {@code View#pixels}。行の順の ARGB）。
     */
    private static int[] drawn(String body, java.util.function.Consumer<com.nishiyu.enderframelib.client.SessionContext> act) {
        String id = "host_content_pixels";
        try {
            com.nishiyu.enderframelib.client.SessionContext s = com.nishiyu.enderframelib.client.ClientWebManager.getOrCreateSession(id);
            s.loadLocalHtml("<body style='margin:0;background:#fff'>" + body + "</body>", 200, 100);
            com.nishiyu.enderframelib.client.SessionTesting.step(s, 1000);
            act.accept(s);
            com.nishiyu.enderframelib.client.SessionFrame f = com.nishiyu.enderframelib.client.SessionTesting.step(s, 1016);
            s.view().render(f.committed(), 1016, List.of());
            return s.view().pixels();
        } finally {
            com.nishiyu.enderframelib.client.ClientWebManager.clearSession(id);
        }
    }

    /** セッションのビューに {@code body} を読み、要素 {@code ids} の外形を測る。 */
    private static java.util.Map<String, io.github.bulixengine.web.DOMRect> rects(String body, String... ids) {
        String id = "host_content_view";
        try {
            com.nishiyu.enderframelib.client.SessionContext s = com.nishiyu.enderframelib.client.ClientWebManager.getOrCreateSession(id);
            s.loadLocalHtml("<body style='margin:0'>" + body + "</body>", 300, 200);
            com.nishiyu.enderframelib.client.SessionTesting.step(s, 1000);
            java.util.Map<String, io.github.bulixengine.web.DOMRect> out = new java.util.LinkedHashMap<>();
            for (String e : ids) out.put(e, com.nishiyu.enderframelib.client.SessionTesting.read(s, () -> s.element(e).getBoundingClientRect()));
            return out;
        } finally {
            com.nishiyu.enderframelib.client.ClientWebManager.clearSession(id);
        }
    }

    @Test
    void gameModelsAreHandedToTheEngineThroughThePublicExtension() {
        // アイテム・頭は画像のスキーム（固有の大きさ 16・8）、エンティティはレンダラーを持つ置換要素（48 x 48）。以前は内部の口でフレームごとに集めた
        var r = rects("<img id=i src='item:minecraft:stone*3' style='display:block'>"
                + "<img id=p src='player:Steve' style='display:block'>"
                + "<mc-entity id=e entity='minecraft:pig' style='display:block'></mc-entity>"
                + "<img id=u src='unknownscheme:x' style='display:block'>", "i", "p", "e", "u");
        assertEquals(16, r.get("i").getWidth(), 0.01, "item: はアイテムの大きさ");
        assertEquals(16, r.get("i").getHeight(), 0.01);
        assertEquals(8, r.get("p").getWidth(), 0.01, "player: は顔の大きさ");
        assertEquals(48, r.get("e").getWidth(), 0.01, "<mc-entity> は固有の大きさを持つ");
        assertEquals(48, r.get("e").getHeight(), 0.01);
    }

    @Test
    void minecraftFontsMeasureThroughTheHostFontAndOthersStayOutline() {
        // Minecraft が無い試験: Minecraft の書体は既定の送り幅（1 字 6、太字 7）で測る。書体の口が効いていなければ輪郭の書体の幅になる
        var r = rects("<span id=m style='font-family:minecraft;font-size:9px'>abcd</span><br>"
                + "<b id=b style='font-family:minecraft;font-size:18px'>abcd</b><br>"
                + "<span id=o style='font-family:monospace;font-size:9px'>abcd</span>", "m", "b", "o");
        assertEquals(24, r.get("m").getWidth(), 0.01, "1 em = 9 単位で 1 字 6 単位");
        assertEquals(56, r.get("b").getWidth(), 0.01, "太字は 1 字 7 単位、18px は 2 倍");
        assertNotEquals(24, r.get("o").getWidth(), 0.01, "ほかの書体はエンジンの輪郭の書体");
    }

    @Test
    void entitySpecReadsTheAttributeThenSrcAndDefaultsToSelf() {
        assertEquals("minecraft:pig", EntitySpecs.of(java.util.Map.of("entity", "minecraft:pig", "src", "entity:minecraft:cow")::get));
        assertEquals("minecraft:cow", EntitySpecs.of(java.util.Map.of("src", "entity:minecraft:cow")::get));
        assertEquals("@self", EntitySpecs.of(java.util.Map.<String, String>of()::get));
    }

    @Test
    void mcSceneWithoutMinecraftDrawsNothingOfItsOwn() {
        // Minecraft の無い試験（サーバーと同じ）: 場面のレンダラーは何も描かず、コアも中身を描かない（以前はホストが読む属性のコピーを載せた）
        int[] px = drawn("<mc-scene id='s' data-blocks='0,0,0:minecraft:stone' style='display:block;width:80px;height:60px'></mc-scene>", s -> { });
        assertEquals(0xFFFFFFFF, px[30 * 200 + 40], "レンダラーの無い <mc-scene> の中は地のまま");
    }

    /** 流体の色（{@code fluid:} の画像。M6f-7G-1 で {@link SpritePixels} へ移した）: 各色に掛け、色のアルファ 0 は不透明扱い。 */
    @Test
    void fluidTintMultipliesChannelsAndTreatsZeroAlphaAsOpaque() {
        assertEquals(0xFF336699, SpritePixels.tint(0xFFFFFFFF, 0xFF336699));
        assertEquals(0xFF336699, SpritePixels.tint(0xFFFFFFFF, 0x00336699), "アルファ 0 は不透明扱い");
        assertEquals(0x80000000, SpritePixels.tint(0x80000000, 0xFFFFFFFF));
        // NativeImage の ABGR（赤 = 0xFF0000FF）を ARGB にしてから掛ける。色 0 は掛けない（状態効果のアイコン）
        SpritePixels px = SpritePixels.fromAbgr(2, 1, new int[] {0xFF0000FF, 0x80FF0000}, 0);
        assertEquals(0xFFFF0000, px.argb()[0]);
        assertEquals(0x800000FF, px.argb()[1]);
        assertEquals(0xFF800000, SpritePixels.fromAbgr(1, 1, new int[] {0xFF0000FF}, 0xFF808080).argb()[0], "流体の色を掛ける");
    }

    @Test
    void hoverStateIsDrawnByTheEngineFromTheSessionsPointer() {
        String page = "<style>#b{width:20px;height:20px;background:#ff0000}#b:hover{background:#00ff00}</style><div id='b'></div>";
        assertEquals(0xFFFF0000, drawn(page, s -> { })[10 * 200 + 10], "指の無いときは赤");
        assertEquals(0xFF00FF00, drawn(page, s -> s.input().move(10, 10))[10 * 200 + 10],
                "セッションの指が乗ると、エンジンがホバーの見た目で描く（MOD は描かない）");
    }

    @Test
    void tooltipIsTheEnginesTitleTooltip() {
        // M6f-7C: ツールチップはエンジンが title から出して重ね描きで描く（MOD は描かない。Chrome と同じく 500 ms 留まると出る）
        String id = "tooltip_view";
        try {
            com.nishiyu.enderframelib.client.SessionContext s = com.nishiyu.enderframelib.client.ClientWebManager.getOrCreateSession(id);
            s.loadLocalHtml("<body style='margin:0'><div id=t title='Hello' style='width:20px;height:20px;background:#f00'></div></body>", 100, 100);
            com.nishiyu.enderframelib.client.SessionTesting.step(s, 1000);
            s.input().move(10, 10);
            com.nishiyu.enderframelib.client.SessionTesting.step(s, 1016);
            assertTrue(s.view().input().tooltip().isEmpty(), "すぐには出ない");
            com.nishiyu.enderframelib.client.SessionTesting.step(s, 1600);
            assertEquals("Hello", s.view().input().tooltip().map(io.github.bulixengine.host.Tooltip::text).orElse(null));
        } finally {
            com.nishiyu.enderframelib.client.ClientWebManager.clearSession(id);
        }
    }

    /**
     * EF3-2: フレームの間隔が少し揺れても、決めた回数だけ描き直す。60 FPS の 2 フレームは 33.3 ms なので、33 ms をちょうどで比べると、0.4 ms 早く来た
     * だけで 3 フレーム待ち、約 30 回/秒のはずが約 22 回/秒になっていた。
     */
    @Test
    void anUnevenFrameTimeDoesNotSkipARepaint() {
        assertEquals(30, repaints(60, 33), 1);
        assertEquals(15, repaints(60, 67), 1);
        assertEquals(60, repaints(60, 16), 1);
        assertEquals(30, repaints(120, 33), 1);
        assertEquals(29, repaints(144, 33), 1);
    }

    /** {@code fps} で間隔が ±0.6 ms 揺れる 10 秒の間の、1 秒あたりの描き直しの回数。 */
    private static double repaints(int fps, int frameMs) {
        var random = new java.util.Random(1);
        double last = Double.NEGATIVE_INFINITY;
        int count = 0;
        for (int i = 0; i < fps * 10; i++) {
            double now = i * 1000.0 / fps + (random.nextDouble() - 0.5) * 1.2;
            if (!com.nishiyu.enderframelib.client.ClientFrameClock.due(now, last, frameMs)) continue;
            last = now;
            count++;
        }
        return count / 10.0;
    }

    /** EF3-2: 動画のあるページと、照準の当たっている・入力したばかりのページは、ワールドの面の描き直しを減らさない・待たせない。その印。 */
    @Test
    void videosAndPagesInUseAreKnown() {
        String id = "surface_in_use";
        try {
            com.nishiyu.enderframelib.client.SessionContext s = com.nishiyu.enderframelib.client.ClientWebManager.getOrCreateSession(id);
            s.loadLocalHtml("<div id=a>a</div>", 100, 100);
            assertFalse(com.nishiyu.enderframelib.client.SessionTesting.step(s, 1000).video());
            s.onLogic(() -> s.element("a").setInnerHTML("<video></video>"));
            com.nishiyu.enderframelib.client.SessionTesting.step(s, 1016); // 出入りの知らせは、次のフレームの始めに届く
            assertTrue(com.nishiyu.enderframelib.client.SessionTesting.step(s, 1032).video());
            s.onLogic(() -> s.element("a").setInnerHTML(""));
            assertFalse(com.nishiyu.enderframelib.client.SessionTesting.step(s, 1048).video());

            assertFalse(s.inUse(com.nishiyu.enderframelib.client.ClientFrameClock.now()));
            s.input().move(10, 10);
            double now = com.nishiyu.enderframelib.client.ClientFrameClock.now();
            assertTrue(s.inUse(now));
            assertFalse(s.inUse(now + 1001), "見るのをやめて 1 秒で、ほかの面と同じになる");
        } finally {
            com.nishiyu.enderframelib.client.ClientWebManager.clearSession(id);
        }
    }

    /** EF9-5: 前に描き直してから、面の間隔だけ経つまでは描き直さない。まだ描いていない面と、間隔の無い面は、いつでも描く。 */
    @Test
    void aSurfaceIsRepaintedAfterItsInterval() {
        assertTrue(com.nishiyu.enderframelib.client.ClientFrameClock.due(100, Double.NEGATIVE_INFINITY, 33));
        assertFalse(com.nishiyu.enderframelib.client.ClientFrameClock.due(120, 100, 33));
        assertTrue(com.nishiyu.enderframelib.client.ClientFrameClock.due(133, 100, 33));
        assertTrue(com.nishiyu.enderframelib.client.ClientFrameClock.due(120, 100, 16));
        assertTrue(com.nishiyu.enderframelib.client.ClientFrameClock.due(100, 100, 0));
    }

    /** ページの板は、濃さと、角ごとの霧の分だけ薄くなる。テクスチャは事前乗算なので、4 つの成分を同じだけ下げる（EF5-5）。 */
    @Test
    void thePageFadesWithItsSizeAndTheFog() {
        org.joml.Matrix4f pose = new org.joml.Matrix4f().translate(0, 0, -50); // 左上がカメラの正面、右の辺は遠い
        SurfaceFog fog = new SurfaceFog(50, 100, false);
        try (com.mojang.blaze3d.vertex.MeshData mesh = PageCanvas.quad(new com.mojang.blaze3d.vertex.Tesselator(), pose, 120, 0.001f, 0.5f, fog, false)) {
            var format = com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR;
            var vertices = mesh.vertexBuffer().order(java.nio.ByteOrder.nativeOrder());
            int[] want = {0x80808080, 0, 0, 0x80808080}; // 左下・右下・右上・左上
            float[][] corners = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};
            for (int i = 0; i < 4; i++) {
                int at = i * format.getVertexSize();
                assertEquals(want[i], vertices.getInt(at + format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.COLOR)), "角 " + i);
                assertEquals(corners[i][0] * 120, vertices.getFloat(at), "角 " + i);
                assertEquals(corners[i][0], vertices.getFloat(at + format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.UV0)), "角 " + i);
                assertEquals(corners[i][1], vertices.getFloat(at + 4 + format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.UV0)), "角 " + i);
            }
        }
    }

    /**
     * シェーダーパックの下では、ワールドのページを看板の字と同じ形（明るさつき。最大の明るさ）で描く。パーティクルの形で描くと、パックが光を足しすぎて灰色が
     * ほぼ白になっていた（EF7-2。実機で見つけた）。
     */
    @Test
    void pagesUnderAShaderPackAreDrawnLikeSignText() {
        org.joml.Matrix4f pose = new org.joml.Matrix4f();
        var tesselator = new com.mojang.blaze3d.vertex.Tesselator();
        try (com.mojang.blaze3d.vertex.MeshData plain = PageCanvas.quad(tesselator, pose, 32, 16, 1f, SurfaceFog.NONE, false)) {
            assertEquals(com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR, plain.drawState().format(), "シェーダーが無ければ、ページの色のまま");
        }
        try (com.mojang.blaze3d.vertex.MeshData text = PageCanvas.quad(tesselator, pose, 32, 16, 1f, SurfaceFog.NONE, true)) {
            var format = com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP;
            assertEquals(format, text.drawState().format());
            var vertices = text.vertexBuffer().order(java.nio.ByteOrder.nativeOrder());
            int light = format.getOffset(com.mojang.blaze3d.vertex.VertexFormatElement.UV2);
            for (int i = 0; i < 4; i++) {
                assertEquals(net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, vertices.getInt(i * format.getVertexSize() + light));
            }
        }
    }
}
