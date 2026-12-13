package com.nishiyu.enderframelib.content;

import static org.junit.jupiter.api.Assertions.*;

import com.nishiyu.enderframelib.core.dom.node.VoidElements;
import com.nishiyu.enderframelib.api.spi.ElementProvider;
import com.nishiyu.enderframelib.core.dom.node.ElementRegistry;
import com.nishiyu.enderframelib.core.dom.element.ReplacedContent;
import java.util.Map;
import java.util.ServiceLoader;
import org.junit.jupiter.api.Test;

/** Minecraft ホストの独自タグが、コアの SPI（ServiceLoader）経由でエンジンへ届くこと。 */
class McHostElementsTest {

    @Test
    void serviceLoaderFindsTheMinecraftProvider() {
        boolean found = false;
        for (ElementProvider p : ServiceLoader.load(ElementProvider.class)) {
            if (p instanceof McHostElements) found = true;
        }
        assertTrue(found, "META-INF/services/...api.spi.ElementProvider に McHostElements が登録されていること");
    }

    @Test
    void engineSeesTheMinecraftTags() {
        for (String t : new String[] {"mc-fluid", "mc-entity", "mc-scene"}) assertTrue(ElementRegistry.of(t, null).atomic(), t);
        for (String t : new String[] {"mc-slot", "mc-slot-grid", "mc-inventory", "mc-bar"}) assertTrue(VoidElements.isVoid(t), t);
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
}
