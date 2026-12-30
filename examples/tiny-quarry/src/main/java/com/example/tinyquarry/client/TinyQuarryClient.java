package com.example.tinyquarry.client;

import com.example.tinyquarry.TinyQuarry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** What only the client does. The page needs nothing here. */
@EventBusSubscriber(modid = TinyQuarry.ID, value = Dist.CLIENT)
final class TinyQuarryClient {
    private TinyQuarryClient() {}

    @SubscribeEvent
    static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(TinyQuarry.QUARRY_ENTITY.get(), QuarryRenderer::new);
    }
}
