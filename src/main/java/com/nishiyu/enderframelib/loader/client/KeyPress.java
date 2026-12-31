package com.nishiyu.enderframelib.loader.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** 画面がこれから受けるキー。Minecraft の版で、キーの知らせの型が違う。 */
public record KeyPress(Screen screen, int code, int scanCode, int modifiers) {

    static KeyPress of(ScreenEvent.KeyPressed.Pre event) {
        return new KeyPress(event.getScreen(), event.getKeyCode(), event.getScanCode(), event.getModifiers());
    }

    static KeyPress of(ScreenEvent.KeyReleased.Pre event) {
        return new KeyPress(event.getScreen(), event.getKeyCode(), event.getScanCode(), event.getModifiers());
    }

    /** @param code {@code InputConstants.KEY_…} */
    public boolean is(int code) { return this.code == code; }

    public InputConstants.Key key() { return InputConstants.getKey(code, scanCode); }

    /** 設定の画面で {@code mapping} に割り当てたキーか。 */
    public boolean is(KeyMapping mapping) { return mapping.isActiveAndMatches(key()); }

    /** 画面に、今渡す。 */
    public void toScreen() { screen.keyPressed(code, scanCode, modifiers); }
}
