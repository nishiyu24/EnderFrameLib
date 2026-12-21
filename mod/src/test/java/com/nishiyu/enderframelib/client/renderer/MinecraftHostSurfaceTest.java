package com.nishiyu.enderframelib.client.renderer;

import io.github.bulixengine.common.TestItems;
import io.github.bulixengine.common.SoftwareRendering;
import io.github.bulixengine.common.TestItem;
import io.github.bulixengine.core.paint.model.ElementType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.nishiyu.enderframelib.client.Canvas2DContext;

/**
 * Minecraft の中の面をコアだけで描くための振り分け（M3a）: Minecraft だけが描ける中身はエンジンの公開の拡張の口（{@link McContent}。
 * 品物・頭は画像の口、実体・場面は要素の描き手、Minecraft の書体は書体の口。M6f-7F）で渡し、それ以外（画像・動画・キャンバス・流体・効果の
 * アイコン・システムの書体の文字）はコアが描く。ここが漏れると、その中身は黙って消える（旧レンダラへ落とす経路はもう無い）。
 */
class MinecraftHostSurfaceTest {

    private static List<TestItem> items(String body) {
        // Minecraft の独自タグはエンジンの既定の拡張で入る（M6f-7E）。ここでは同じ拡張を入れた文脈で組む
        return com.nishiyu.enderframelib.content.McTestContext.call(
                () -> TestItems.displayList("<html><body style='margin:0'>" + body + "</body></html>", 300, 200));
    }

    private static TestItem first(List<TestItem> list, ElementType type) {
        return list.stream().filter(i -> i.type() == type).findFirst().orElseThrow(() -> new AssertionError(type + " の項目が無い"));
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
        // 品物・頭は画像のスキーム（固有の大きさ 16・8）、実体は描き手を持つ置換要素（48 x 48）。以前は内部の口でフレームごとに集めた
        var r = rects("<img id=i src='item:minecraft:stone*3' style='display:block'>"
                + "<img id=p src='player:Steve' style='display:block'>"
                + "<mc-entity id=e entity='minecraft:pig' style='display:block'></mc-entity>"
                + "<img id=u src='unknownscheme:x' style='display:block'>", "i", "p", "e", "u");
        assertEquals(16, r.get("i").getWidth(), 0.01, "item: は品物の大きさ");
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
        assertEquals("minecraft:pig", McContent.entitySpec(java.util.Map.of("entity", "minecraft:pig", "src", "entity:minecraft:cow")));
        assertEquals("minecraft:cow", McContent.entitySpec(java.util.Map.of("src", "entity:minecraft:cow")));
        assertEquals("@self", McContent.entitySpec(java.util.Map.of()));
    }

    @Test
    void mcSceneWithoutADrawerHasNoCoreContent() {
        TestItem mc = first(items("<mc-scene id='s' data-blocks='0,0,0:minecraft:stone' style='display:block;width:80px;height:60px'></mc-scene>"),
                ElementType.SCENE);
        // 試験の文脈は描き手を持たない（サーバーと同じ）: コアは中身を持たない枠だけを描く（以前はホストが読む属性の写しを載せた）
        assertNull(mc.content(), "描き手の無い <mc-scene> はコアの中身を持たない");
    }

    @Test
    void canvasPixelsAreHandedToTheCoreAndRefreshedOnChange() {
        Canvas2DContext ctx = new Canvas2DContext();
        java.util.Map<io.github.bulixengine.core.raster.Pixmap, Long> seen = new java.util.WeakHashMap<>();
        assertNull(MinecraftMediaBridge.canvasImage(ctx, seen), "何も描いていなければ描かない");
        ctx.fillRect(0, 0, 4, 4, 0xFFFF0000);
        var img = MinecraftMediaBridge.canvasImage(ctx, seen);
        assertNotNull(img);
        assertEquals(300f, img.cssW());
        int v1 = img.pixmap().version();
        assertEquals(v1, MinecraftMediaBridge.canvasImage(ctx, seen).pixmap().version(), "変わっていなければ版は進まない");
        ctx.fillRect(4, 4, 2, 2, 0xFF00FF00);
        assertTrue(MinecraftMediaBridge.canvasImage(ctx, seen).pixmap().version() > v1, "描き足せば版が進む");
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
    void hoverStateIsReflectedInItemsSoCoreDrawsTheHoveredLook() {
        io.github.bulixengine.common.UiDocumentCompiler parser = new io.github.bulixengine.common.UiDocumentCompiler();
        io.github.bulixengine.common.Document doc = parser.parseDocument(
                "<style>#b{width:20px;height:20px;background:#ff0000}#b:hover{background:#00ff00}</style><div id='b'></div>", "", 200, 100);
        io.github.bulixengine.core.dom.InteractionState state = new io.github.bulixengine.core.dom.InteractionState();
        var scroll = new io.github.bulixengine.common.ScrollState();
        parser.layoutDocument(doc, 200, 100, java.util.Map.of(), scroll, io.github.bulixengine.core.text.model.FontResolver.FALLBACK, state);
        state.setHoveredNode(doc.root.getElementById("b"));
        List<TestItem> hovered = TestItems.of(io.github.bulixengine.common.FrameRender.document(doc, 200, 100, java.util.Map.of(), scroll,
                io.github.bulixengine.core.text.model.FontResolver.FALLBACK, state));
        assertTrue(hovered.stream().anyMatch(i -> "b".equals(i.baseId()) && (i.bgColor() & 0xFFFFFF) == 0x00FF00),
                "ホバー中は緑の背景の項目が出る（コアはその項目をそのまま描く）");
    }

    @Test
    void farWorldSurfacesSwitchToTheSingleColourFill() {
        assertFalse(SurfaceStyle.world(0xF000F0).withLod(0xFF000000, 48 * 48).lodActive(), "64 ブロック以内はコアで描く");
        assertTrue(SurfaceStyle.world(0xF000F0).withLod(0xFF000000, 80 * 80).lodActive(), "64 ブロック超は 1 色で塗る");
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
}
