package com.nishiyu.enderframelib.devtest.compat.mc;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/** 1 フレームの仕事の始まり（計測。{@code PerfMeter}）。ワールドに居る間だけ使う。 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class FrameStart {
    /** 始まりごとに呼ぶ仕事（描画のスレッド）。 */
    public static volatile Runnable then = () -> {};

    private FrameStart() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void started(RenderFrameEvent.Pre e) { then.run(); }
}
