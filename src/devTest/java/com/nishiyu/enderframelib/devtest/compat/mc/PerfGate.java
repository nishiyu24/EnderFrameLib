package com.nishiyu.enderframelib.devtest.compat.mc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.EnderScreenRenderer;
import com.nishiyu.enderframelib.devtools.display.DisplayBlockEntity;
import com.nishiyu.enderframelib.devtools.display.DisplayContent;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** 置いた画面を、フレームごとに描いたり描かなかったりする（計測。{@code PerfMeter.alternate}）。 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PerfGate extends EnderScreenRenderer<DisplayBlockEntity> {
    /** このフレームは描かないか（描画のスレッドだけが触る）。 */
    public static boolean closed;

    private PerfGate(BlockEntityRendererProvider.Context context) { super(context); }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void register(EntityRenderersEvent.RegisterRenderers e) { e.registerBlockEntityRenderer(DisplayContent.DISPLAY_BLOCK_ENTITY, PerfGate::new); }

    @Override
    public void render(DisplayBlockEntity screen, float partialTick, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
        if (!closed) super.render(screen, partialTick, pose, buffer, light, overlay);
    }
}
