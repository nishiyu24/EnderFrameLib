package com.nishiyu.enderframelib.client.boot;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

/**
 * 頁の HUD を出す・隠すキー（設定の {@code showHud} を切り替える。EF5-2）。ほかの MOD とキーを取り合わないよう、初めは割り当てない。
 */
final class HudKey {
    private HudKey() {}

    static void register(IEventBus modEventBus) {
        KeyMapping key = new KeyMapping("key.enderframelib.toggle_hud", KeyConflictContext.IN_GAME, InputConstants.UNKNOWN, "key.categories.enderframelib");
        modEventBus.addListener((RegisterKeyMappingsEvent event) -> event.register(key));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> {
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
