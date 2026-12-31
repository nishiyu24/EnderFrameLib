package com.nishiyu.enderframelib.devtest.container;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** コンテナのサンプルのメニューに画面を結ぶ（クライアントの MOD のバス。{@link SampleContainer}）。 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class SampleContainerClient {
    private SampleContainerClient() {}

    @SubscribeEvent
    static void onRegisterScreens(RegisterMenuScreensEvent event) {
        event.<SampleMenu, SampleContainerScreen>register(SampleContainer.MENU, SampleContainerScreen::new);
    }
}
