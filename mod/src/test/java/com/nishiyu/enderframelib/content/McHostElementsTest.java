package com.nishiyu.enderframelib.content;

import static org.junit.jupiter.api.Assertions.*;

import io.github.bulixengine.core.dom.element.ReplacedContent;
import io.github.bulixengine.core.dom.node.ElementRegistry;
import io.github.bulixengine.core.dom.parser.HtmlParser;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Minecraft ホストの独自タグが、MOD の起動の明示の登録（{@link McHostElements#installGlobal}。M6f-5A）でエンジンへ届くこと。以前は
 * ServiceLoader の宣言がクラスパスにあるだけで全ての面に効いた。
 */
class McHostElementsTest {

    @BeforeAll
    static void install() {
        McHostElements.installGlobal();
        McHostElements.installGlobal(); // 2 度目は何もしない（重なりで落ちない）
    }

    @Test
    void engineSeesTheMinecraftTags() {
        for (String t : new String[] {"mc-fluid", "mc-entity", "mc-scene"}) assertTrue(ElementRegistry.of(t, null).atomic(), t);
        for (String t : new String[] {"mc-slot", "mc-slot-grid", "mc-inventory", "mc-bar"}) { // 独自の空要素は無い（M6f-5B）
            var root = HtmlParser.parseFragment("<" + t + "/>after", "div");
            assertEquals(1, root.children().size(), t + " の自己終了の印は標準どおり無視する（後ろの文字は子）");
            assertEquals("after", root.children().get(0).getTextContent());
        }
        assertTrue((ElementRegistry.of("mc-scene", null).replaced() == ReplacedContent.HOST_SCENE));
        assertTrue((ElementRegistry.of("mc-fluid", null).replaced() == ReplacedContent.HOST_IMAGE));
    }

    @Test
    void srcResolutionKeepsTheLegacyRules() {
        var fluid = ElementRegistry.of("mc-fluid", null).host();
        assertEquals("fluid:minecraft:water", fluid.resolveSrc(Map.of("fluid", "minecraft:water"), ""));
        assertEquals("fluid:", fluid.resolveSrc(Map.of(), ""));
        assertEquals("fluid:x", fluid.resolveSrc(Map.of(), "fluid:x"));
        var entity = ElementRegistry.of("mc-entity", null).host();
        assertEquals("entity:@self", entity.resolveSrc(Map.of(), ""));
        assertEquals("entity:zombie", entity.resolveSrc(Map.of("entity", "zombie"), ""));
    }

    /** 同じ拡張を公開の口だけで Bulix のビューに入れられる（MOD の画面が View になる M6f-7 の形）。 */
    @Test
    void theSameExtensionInstallsIntoAPublicView() {
        String html = "<html><body style='margin:0'><mc-bar value='5' max='10'></mc-bar></body></html>";
        try (View v = BulixEngine.html(html).size(80, 40).withoutDefaultExtensions().extension(new McHostElements()).build()) {
            v.frame(0, true);
            assertNull(v.window().getDocument().querySelector("mc-bar"), "ビューの拡張で展開される");
            assertNotNull(v.window().getDocument().querySelector("progress"));
        }
    }
}
