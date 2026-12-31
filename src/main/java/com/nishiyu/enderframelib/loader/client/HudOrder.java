package com.nishiyu.enderframelib.loader.client;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * HUD のページを描く順: Minecraft とほかの MOD の HUD より手前で、F3 の文字の後ろ（文字がページの上に読める。Minecraft 26 と同じ。EF5-8）。1.21.1 は F3 の文字を
 * HUD の途中で描くので、文字を出している間だけ、その直前に描く。
 */
final class HudOrder {
    private HudOrder() {}

    static void listen(IEventBus bus, Consumer<GuiGraphics> draw) { listen(bus, draw, () -> Minecraft.getInstance().getDebugOverlay().showDebugScreen()); }

    /** @param debugText F3 の文字を出しているか */
    static void listen(IEventBus bus, Consumer<GuiGraphics> draw, BooleanSupplier debugText) {
        boolean[] drawn = new boolean[1];
        bus.addListener(EventPriority.HIGHEST, (RenderGuiLayerEvent.Pre e) -> { // F3 の文字を自分で描く MOD より先
            if (!e.getName().equals(VanillaGuiLayers.DEBUG_OVERLAY) || !debugText.getAsBoolean()) return;
            drawn[0] = true;
            draw.accept(e.getGuiGraphics());
        });
        bus.addListener((RenderGuiEvent.Post e) -> {
            if (!drawn[0]) draw.accept(e.getGuiGraphics());
            drawn[0] = false;
        });
    }
}
