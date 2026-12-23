package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 資源パックを読み直したら、品物の絵を描き直すこと（EF2-12）。 */
class McContentReloadTest {

    private static final class Painter implements McContent.Painter {
        Object resources = new Object();
        int painted;

        @Override
        public boolean onRenderThread() {
            return true;
        }

        @Override
        public int[] pixels(float w, float h, int pw, int ph, Consumer<GuiGraphics> body) {
            painted++;
            return new int[pw * ph];
        }

        @Override
        public Object resources() {
            return resources;
        }
    }

    @Test
    @DisplayName("同じ資源の間は覚えた絵を返し、読み直した後は 1 度だけ描き直す")
    void itemsAreRepaintedAfterAReload() {
        Painter painter = new Painter();
        McContent content = new McContent(null, painter);
        var first = content.item("item:minecraft:stone");
        assertSame(first, content.item("item:minecraft:stone"));
        assertEquals(1, painter.painted);

        painter.resources = new Object();
        var second = content.item("item:minecraft:stone");
        assertNotSame(first, second);
        assertSame(second, content.item("item:minecraft:stone"));
        assertEquals(2, painter.painted);
    }
}
