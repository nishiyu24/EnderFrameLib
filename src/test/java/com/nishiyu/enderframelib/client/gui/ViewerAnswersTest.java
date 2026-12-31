package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** レシピを見る MOD への答え（EF6-5・EF7-5）。アイテムの名前への解決は、ゲームの中で見る（実機のスクリプト {@code viewer}）。 */
@ExtendWith(MinecraftTestBootstrap.class)
public class ViewerAnswersTest {
    @AfterEach
    void close() { ViewerProbe.close(); }

    @Test
    @DisplayName("ポインターの下の答えは、アイテムか液体のときだけ")
    void onlyItemsAndFluidsAreAnswered() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        for (Object nothing : new Object[] {null, ItemStack.EMPTY, "minecraft:diamond"}) {
            screen.hovered = nothing;
            assertNull(ViewerAnswers.under(screen, 101.4, 57.6), "答えない: " + (nothing == null ? null : nothing.getClass().getSimpleName()));
        }
        assertEquals(3, screen.asked.size());
        assertEquals(List.of(101.4, 57.6), List.of(screen.asked.get(0)[0], screen.asked.get(0)[1]), "渡された GUI の座標のままページに聞く");
        assertNull(ViewerAnswers.under(null, 1, 1), "画面が無い");
    }

    @Test
    @DisplayName("一覧が避ける所は、コンテナ画面のページと、ほかの MOD の画面に置いたページ")
    void theListAvoidsEveryPage() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        assertEquals(ViewerProbe.areas(screen.getWebExclusionZones()), ViewerProbe.areas(ViewerAnswers.areas(screen)));
        assertFalse(ViewerAnswers.areas(screen).isEmpty());

        List<GuiEventListener> children = new ArrayList<>();
        Screen other = new Screen(Component.literal("other")) {
            @Override public List<? extends GuiEventListener> children() { return children; }
        };
        assertEquals(List.of(), ViewerAnswers.areas(other));
        children.add(new EnderPageWidget(other, ViewerProbe.SESSION, 200, 20, 80, 60));
        assertEquals(List.of(List.of(200, 20, 80, 60)), ViewerProbe.areas(ViewerAnswers.areas(other)));
        assertEquals(List.of(), ViewerAnswers.areas(null));
    }

    @Test
    @DisplayName("一覧のアイテムは、その位置のドロップ先だけが受ける。ドロップ先の外と、アイテムでも液体でもない物は受けない")
    void aDropGoesToTheTargetUnderIt() throws ReflectiveOperationException {
        ViewerProbe screen = ViewerProbe.open();
        assertEquals(3, ViewerAnswers.targets(screen).size());
        Rect2i third = ViewerAnswers.targets(screen).get(2).screenBounds();
        double x = third.getX() + third.getWidth() / 2.0, y = third.getY() + third.getHeight() / 2.0;
        ItemStack stack = ItemStack.EMPTY; // 試験の JVM ではアイテムを作れない（レジストリ）
        assertTrue(ViewerAnswers.drop(screen, stack, x, y));
        assertEquals(1, screen.dropped.size());
        assertEquals("filter-2", screen.dropped.get(0)[0], "落とした的");
        assertSame(stack, screen.dropped.get(0)[1], "そのまま画面へ渡す");
        assertFalse(ViewerAnswers.drop(screen, stack, 0, 0), "ドロップ先の外");
        assertFalse(ViewerAnswers.drop(screen, "minecraft:diamond", x, y));
        assertFalse(ViewerAnswers.drop(screen, null, x, y));
        assertFalse(ViewerAnswers.drop(null, stack, x, y));
        assertEquals(1, screen.dropped.size());
    }
}
