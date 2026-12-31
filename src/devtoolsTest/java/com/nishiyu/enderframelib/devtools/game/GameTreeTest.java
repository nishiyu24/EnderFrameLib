package com.nishiyu.enderframelib.devtools.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** どの画面でも読める、ゲームの画面の木（EF13-16）。 */
class GameTreeTest {
    private static final class Widget extends AbstractWidget {
        Widget(int x, int y, int width, int height, String text) { super(x, y, width, height, Component.literal(text)); }

        @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

        @Override protected void updateWidgetNarration(NarrationElementOutput to) {}
    }

    /** 中に部品を持つ、部品でない入れ物。 */
    private static final class Group extends AbstractContainerEventHandler implements NarratableEntry {
        final Widget inner = new Widget(20, 20, 30, 10, "Inner");

        @Override public List<? extends GuiEventListener> children() { return List.of(inner); }

        @Override public NarrationPriority narrationPriority() { return NarrationPriority.NONE; }

        @Override public void updateNarration(NarrationElementOutput to) {}
    }

    private static final class Probe extends Screen {
        final Widget large = new Widget(0, 0, 200, 100, "Large"), hidden = new Widget(10, 10, 5, 5, "Hidden");
        final Group group = new Group();
        final Renderable drawn = (graphics, x, y, time) -> {};

        Probe() {
            super(Component.literal("Probe"));
            width = 400;
            height = 300;
            hidden.visible = false;
            addWidget(large);
            addWidget(hidden);
            addWidget(group);
            addRenderableOnly(drawn);
            addRenderableOnly(large);
        }
    }

    private final Probe screen = new Probe();
    private final List<GamePart> parts = GameTree.read(screen, List.of("minecraft:hotbar", "other:map"));

    @Test
    @DisplayName("画面の部品（入れ物の中と、描くだけの物も）と、HUD の層が並ぶ。同じ物は 1 度だけ")
    void readsTheWholeScreen() {
        assertEquals(List.of("Probe", "HUD"), parts.stream().map(GamePart::type).toList());
        List<GamePart> inside = parts.getFirst().inside();
        assertEquals(4, inside.size());
        assertEquals(List.of("Large", "Hidden", "Inner", ""), inside.stream().map(GamePart::text).toList());
        assertSame(screen.group.inner, inside.get(2).inside().getFirst().at());
        assertEquals(List.of("minecraft:hotbar", "other:map"), parts.get(1).inside().stream().map(GamePart::type).toList());
        assertEquals(List.of(), GameTree.read(null, List.of()));
    }

    @Test
    @DisplayName("点にある物は、一番小さい、見えている物。何も無い所は画面で、外は何も無い")
    void findsWhatIsUnderAPoint() {
        assertSame(screen.group.inner, GameTree.at(parts, 25, 25).at());
        assertSame(screen.large, GameTree.at(parts, 11, 11).at(), "見えない部品は選ばない");
        assertSame(screen, GameTree.at(parts, 350, 250).at());
        assertNull(GameTree.at(parts, 450, 10));
    }

    @Test
    @DisplayName("中身は、クラスと MOD と、今の場所と様子。動けば、場所も変わる")
    void tellsAboutAPart() {
        GamePart part = GameTree.find(parts, screen.large);
        screen.large.setX(7);
        screen.large.active = false;
        Map<String, String> facts = GameTree.facts(part, type -> "mymod");
        assertEquals(Widget.class.getName(), facts.get("class"));
        assertEquals(AbstractWidget.class.getName(), facts.get("above"));
        assertEquals("mymod", facts.get("mod"));
        assertEquals("7, 0 · 200 × 100", facts.get("place"));
        assertEquals("false", facts.get("active"));
        assertFalse(GameTree.facts(GameTree.find(parts, screen.hidden), type -> "mymod").containsKey("place"), "見えない部品に、場所は無い");
        assertEquals("other", GameTree.facts(GameTree.find(parts, "hud:other:map"), type -> "").get("mod"));
        assertNull(GameTree.find(parts, null));
    }

    private static class Press {
        static final class Plain extends Press {}
    }

    @Test
    @DisplayName("型の名前だけでは分からない物（26 の Button.Plain）は、外の型の名前も付ける")
    void namesATypeInsideTheOneItExtends() {
        assertEquals("Press.Plain", GameTree.name(Press.Plain.class));
        assertEquals("Widget", GameTree.name(Widget.class));
        assertTrue(GameTree.name(new Object() {}.getClass()).startsWith("GameTreeTest$"));
    }
}
