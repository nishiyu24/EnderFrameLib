package com.nishiyu.enderframelib.client.boot;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.gui.PageTyping;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;

/**
 * HUD のページのキー 2 つ: 出す・隠す（設定の {@code showHud}。EF5-2。初めは割り当てない）と、開いている画面の手前に出すのをやめる・戻す（{@code hudInFront}。
 * EF14-3）。手前のページが画面を塞いだときに、その画面の上で押せるよう、2 つ目は初めから割り当てる。
 */
final class HudKey {
    private HudKey() {}

    static void register(ClientEvents events, ClientRegistration mod) {
        KeyMapping key = mod.unboundKey("key.enderframelib.toggle_hud");
        events.tickEnd(() -> {
            while (key.consumeClick()) toggle();
        });
        KeyMapping front = mod.key("key.enderframelib.hud_in_front", InputConstants.KEY_F9);
        events.screenKey(press -> {
            if (!HudList.anyForFront() || !press.is(front) || press.screen() instanceof KeyBindsScreen || types(press)) return false;
            toggleFront();
            return true;
        });
        events.tickEnd(() -> {
            while (front.consumeClick()) if (HudList.anyForFront()) toggleFront();
        });
    }

    /** 欄に打つ文字か（文字のキーに割り当てた人が、欄に打てなくならないように。欄でない部品を選んでいるときも、文字のキーは渡す）。 */
    private static boolean types(KeyPress press) {
        return press.code() < InputConstants.KEY_ESCAPE && (press.screen().getFocused() != null || PageTyping.typing(press.screen()));
    }

    private static void toggleFront() {
        EnderFrameBuiltInConfig config = EnderFrameBuiltInConfig.CURRENT;
        config.hudInFront = !config.hudInFront;
        EnderConfigManager.save(EnderFrameLib.MODID);
        Minecraft.getInstance().gui.setOverlayMessage(Component.translatable(config.hudInFront ? "enderframelib.message.hud_in_front" : "enderframelib.message.hud_behind"), false);
    }

    private static void toggle() {
        EnderFrameBuiltInConfig config = EnderFrameBuiltInConfig.CURRENT;
        config.showHud = !config.showHud;
        EnderConfigManager.save(EnderFrameLib.MODID);
        // 間違えて押しても、何が起きたか分かるようにする
        Minecraft.getInstance().gui.setOverlayMessage(Component.translatable(config.showHud ? "enderframelib.message.hud_shown" : "enderframelib.message.hud_hidden"), false);
    }
}
