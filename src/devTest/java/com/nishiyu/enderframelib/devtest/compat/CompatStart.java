package com.nishiyu.enderframelib.devtest.compat;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** 最初の画面が開いたら、スクリプト（{@link CompatCheck}）を始める。イベントを受けるクラスは Minecraft より先に読まれることがあるので、スクリプトと分ける。 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
final class CompatStart {
    private static final boolean ASKED = !System.getProperty("compat.check", "").isEmpty();
    private static boolean started;

    private CompatStart() {}

    @SubscribeEvent
    static void onScreen(ScreenEvent.Opening event) {
        if (!ASKED || started || !(event.getNewScreen() instanceof TitleScreen || event.getNewScreen() instanceof AccessibilityOnboardingScreen)) return;
        started = true;
        CompatCheck.start();
    }

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Post event) {
        if (started) CompatCheck.frame();
    }
}
