package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LoggedLines;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.loader.Registration;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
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

    @Test
    @DisplayName("アイテムにページを描く場面の条件が例外を投げたら、ページは描かない（下のモデルは描く）。記録は 1 度だけ（EF1-18）")
    void aDrawPageThatFailsDrawsNoPage() {
        Predicate<ItemDisplayContext> broken = context -> { throw new IllegalStateException("broken drawPage"); };
        SurfaceRegistration.ItemSurface item = new SurfaceRegistration.ItemSurface(() -> null, ItemSurfaceSpec.centered(32, 32, 1f), null, broken);
        List<String> logged = LoggedLines.during(() -> {
            for (int frame = 0; frame < 60; frame++) assertFalse(item.showsPage(ItemDisplayContext.GUI));
            assertTrue(new SurfaceRegistration.ItemSurface(() -> null, ItemSurfaceSpec.centered(32, 32, 1f), null, context -> true).showsPage(ItemDisplayContext.GUI));
        });
        assertEquals(1, logged.size(), () -> "1 度だけ: " + logged);
        assertTrue(logged.getFirst().contains(broken.getClass().getName()), () -> "どの MOD のものかが分かる: " + logged);
    }

    @Test
    @DisplayName("地図に重ねる条件が例外を投げたら、真でないので、次の登録に聞く。記録は 1 度だけ（EF1-18）")
    void aMapConditionThatFailsDoesNotHold() {
        ItemSurfaceSpec unseen = ItemSurfaceSpec.centered(32, 32, 1f), good = ItemSurfaceSpec.centered(64, 64, 1f);
        boolean[] on = {true}; // 地図の登録は外せないので、ほかの試験では、どちらも真にしない
        Predicate<ItemStack> broken = stack -> {
            if (on[0]) throw new IllegalStateException("broken map condition");
            return false;
        };
        Surfaces.map(broken, unseen);
        Surfaces.map(stack -> on[0], good);
        try {
            List<String> logged = LoggedLines.during(() -> {
                for (int frame = 0; frame < 60; frame++) assertEquals(good, WebItemRendererHelper.mapSurface(ItemStack.EMPTY));
            });
            assertEquals(1, logged.size(), () -> "1 度だけ: " + logged);
            assertTrue(logged.getFirst().contains(broken.getClass().getName()), () -> "どの MOD のものかが分かる: " + logged);
        } finally {
            on[0] = false;
        }
        assertNull(WebItemRendererHelper.mapSurface(ItemStack.EMPTY));
    }
}
