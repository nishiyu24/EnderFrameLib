package com.nishiyu.enderframelib.client.boot;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * ページの HUD を出す・隠すキー（設定の {@code showHud} を切り替える。EF5-2）。初めは割り当てない。
 */
final class HudKey {
    private HudKey() {}

    static void register(ClientEvents events, ClientRegistration mod) {
        KeyMapping key = mod.unboundKey("key.enderframelib.toggle_hud");
        events.tickEnd(() -> {
            while (key.consumeClick()) toggle();
        });
    }

    private static void toggle() {
        EnderFrameBuiltInConfig config = EnderFrameBuiltInConfig.CURRENT;
        config.showHud = !config.showHud;
        EnderConfigManager.save(EnderFrameLib.MODID);
        // 間違えて押しても、何が起きたか分かるようにする
        Minecraft.getInstance().gui.setOverlayMessage(Component.translatable(config.showHud ? "enderframelib.message.hud_shown" : "enderframelib.message.hud_hidden"), false);
    }
}
