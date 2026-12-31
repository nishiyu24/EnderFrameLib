package com.nishiyu.enderframelib.client.rei;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.client.gui.ViewerAnswers;
import com.nishiyu.enderframelib.client.gui.ViewerProbe;
import java.util.List;
import java.util.Map;
import me.shedaniel.math.Point;
import me.shedaniel.rei.api.client.gui.drag.DraggableStack;
import me.shedaniel.rei.api.client.gui.drag.DraggableStackVisitor;
import me.shedaniel.rei.api.client.gui.drag.DraggedAcceptorResult;
import me.shedaniel.rei.api.client.gui.drag.DraggingContext;
import me.shedaniel.rei.api.common.entry.EntryStack;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** REI との連携（EF7-5）を、REI の API の型だけで動かす。アイテムの受け渡しは、REI の本体と実機のスクリプト {@code viewer} で見る。 */
@ExtendWith(MinecraftTestBootstrap.class)
public class ReiIntegrationTest {
    @AfterEach
    void close() { ViewerProbe.close(); }

    private static DraggableStack dragged(Object value) {
        EntryStack<?> stack = ViewerProbe.fake(EntryStack.class, Map.of("isEmpty", false, "getValue", value));
        return ViewerProbe.fake(DraggableStack.class, Map.of("getStack", stack));
    }

    @SuppressWarnings("unchecked")
    private static DraggingContext<Screen> at(Screen screen, int x, int y) {
        return ViewerProbe.fake(DraggingContext.class, Map.of("getScreen", screen, "getCurrentPosition", new Point(x, y)));
    }

    @Test
    @DisplayName("一覧から運んだアイテムは、その位置のドロップ先へ入る。ドロップ先の外と、アイテムでも液体でもない物は REI に返す")
    void aDraggedStackGoesToThePage() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        DraggableStackVisitor<Screen> drops = new ReiIntegration.PageDrops();
        assertTrue(drops.isHandingScreen(screen));
        Rect2i third = ViewerAnswers.targets(screen).get(2).screenBounds();
        int x = third.getX() + third.getWidth() / 2, y = third.getY() + third.getHeight() / 2;
        ItemStack stack = ItemStack.EMPTY; // 試験の JVM ではアイテムを作れない（レジストリ）
        assertEquals(DraggedAcceptorResult.ACCEPTED, drops.acceptDraggedStack(at(screen, x, y), dragged(stack)));
        assertEquals("filter-2", screen.dropped.get(0)[0]);
        assertSame(stack, screen.dropped.get(0)[1]);
        assertEquals(DraggedAcceptorResult.PASS, drops.acceptDraggedStack(at(screen, 0, 0), dragged(stack)), "ドロップ先の外");
        assertEquals(DraggedAcceptorResult.PASS, drops.acceptDraggedStack(at(screen, x, y), dragged("not an item")));
        assertEquals(1, screen.dropped.size());
        assertEquals(1, drops.getDraggableAcceptingBounds(at(screen, x, y), dragged(stack)).count(), "ドロップ先を塗る");
        assertEquals(0, drops.getDraggableAcceptingBounds(at(screen, x, y), dragged("not an item")).count());
    }

    @Test
    @DisplayName("中身の無い材料はアイテムとして扱わない")
    void anEmptyStackIsNothing() {
        assertNull(ReiIntegration.value(ViewerProbe.fake(EntryStack.class, Map.of("isEmpty", true))));
        assertEquals(List.of(), ViewerAnswers.targets(null));
    }
}
