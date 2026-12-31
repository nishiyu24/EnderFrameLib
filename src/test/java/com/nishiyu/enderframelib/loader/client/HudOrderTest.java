package com.nishiyu.enderframelib.loader.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** HUD のページを描く順（{@link HudOrder}。EF5-8）。 */
class HudOrderTest {
    private final IEventBus bus = BusBuilder.builder().build();
    private final List<String> drawn = new ArrayList<>();
    private boolean debugText;

    /** Minecraft が HUD を 1 回描く間の、描いた物の並び。 */
    private List<String> frame() {
        drawn.clear();
        for (ResourceLocation layer : List.of(VanillaGuiLayers.HOTBAR, VanillaGuiLayers.DEBUG_OVERLAY, VanillaGuiLayers.CHAT)) {
            if (bus.post(new RenderGuiLayerEvent.Pre(null, null, layer, null)).isCanceled()) continue;
            if (layer != VanillaGuiLayers.DEBUG_OVERLAY) drawn.add(layer.getPath());
            else if (debugText) drawn.add("F3");
        }
        bus.post(new RenderGuiEvent.Post(null, null));
        return List.copyOf(drawn);
    }

    @Test
    @DisplayName("HUD のページは、普段は全ての後に、F3 の文字を出している間はその直前に、1 フレームに 1 回描く")
    void pagesStayUnderTheDebugText() {
        HudOrder.listen(bus, g -> drawn.add("ページ"), () -> debugText);
        assertEquals(List.of("hotbar", "chat", "ページ"), frame());
        debugText = true;
        assertEquals(List.of("hotbar", "ページ", "F3", "chat"), frame());
        debugText = false;
        assertEquals(List.of("hotbar", "chat", "ページ"), frame());
    }

    @Test
    @DisplayName("ほかの MOD が F3 の文字を自分で描いても、ページはその前に描く")
    void pagesComeBeforeAReplacedDebugText() {
        bus.addListener((RenderGuiLayerEvent.Pre e) -> {
            if (!e.getName().equals(VanillaGuiLayers.DEBUG_OVERLAY)) return;
            drawn.add("別の F3");
            e.setCanceled(true);
        });
        HudOrder.listen(bus, g -> drawn.add("ページ"), () -> debugText);
        debugText = true;
        assertEquals(List.of("hotbar", "ページ", "別の F3", "chat"), frame());
    }
}
