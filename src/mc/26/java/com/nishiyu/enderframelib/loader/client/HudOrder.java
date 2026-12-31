package com.nishiyu.enderframelib.loader.client;

import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** HUD のページを描く順。26 は、F3 の文字を HUD の知らせの後に描く。 */
final class HudOrder {
    private HudOrder() {}

    static void listen(IEventBus bus, Consumer<GuiGraphicsExtractor> draw) { bus.addListener((RenderGuiEvent.Post e) -> draw.accept(e.getGuiGraphics())); }
}
