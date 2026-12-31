package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.loader.Registration;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ブロックとアイテムの面の登録（EF10-2）。レンダラーに届くことはゲームの中で見る。 */
class SurfaceRegistrationTest {
    @Test
    @DisplayName("Minecraft がレンダラーを集めた後の登録は、黙って捨てずに断る")
    void aSurfaceAskedForTooLateIsRefused() {
        SurfaceRegistration surfaces = new SurfaceRegistration();
        IEventBus bus = BusBuilder.builder().build();
        surfaces.listen(new ClientRegistration(new Registration(bus, null)));
        assertDoesNotThrow(() -> surfaces.item(() -> null, ItemSurfaceSpec.centered(32, 32, 1f), null, context -> true), "集める前");
        bus.post(new EntityRenderersEvent.RegisterRenderers());
        assertThrows(IllegalStateException.class, () -> surfaces.item(() -> null, ItemSurfaceSpec.centered(32, 32, 1f), null, context -> true));
        assertThrows(IllegalStateException.class, () -> surfaces.block(() -> null));
    }
}
