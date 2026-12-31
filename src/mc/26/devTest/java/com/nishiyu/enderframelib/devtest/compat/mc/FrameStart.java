package com.nishiyu.enderframelib.devtest.compat.mc;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * 1 フレームの仕事の始まり（計測。{@code PerfMeter}）。ワールドに居る間だけ使う。26 は、描く物を集めてから（{@code extract}）描き、
 * {@code RenderFrameEvent.Pre} はその間に来る。ページを集める分も数えるため、集める前に、見る向きを決めるときから数える。
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class FrameStart {
    /** 始まりごとに呼ぶ仕事（描画のスレッド）。 */
    public static volatile Runnable then = () -> {};

    private FrameStart() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void started(ViewportEvent.ComputeCameraAngles e) { then.run(); }
}
