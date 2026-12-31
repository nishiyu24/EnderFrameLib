package com.nishiyu.enderframelib.loader.client;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;

/**
 * 窓に出る全ての物より手前に描く時（1.21.1 の同じ名前の型の、26 での実装）。26 は、描く物を集め終える時の知らせが無いので、{@code GuiEndMixin} が
 * 通知と F3 の文字を集めた後に知らせる。
 */
public final class TopLayer {
    /** 描く物を集め終える直前。 */
    public static final class Collecting extends Event {
        private final GuiGraphicsExtractor graphics;

        private Collecting(GuiGraphicsExtractor graphics) { this.graphics = graphics; }
    }

    private TopLayer() {}

    public static void collecting(GuiGraphicsExtractor graphics) { NeoForge.EVENT_BUS.post(new Collecting(graphics)); }

    static void listen(IEventBus bus, BooleanSupplier wanted, Consumer<GuiGraphicsExtractor> draw) {
        bus.addListener((Collecting e) -> {
            if (Minecraft.getInstance().getOverlay() != null || !wanted.getAsBoolean()) return;
            e.graphics.nextStratum();
            draw.accept(e.graphics);
        });
    }
}
