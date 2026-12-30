package com.nishiyu.enderframelib.loader.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** 画面がこれから受けるキー（1.21.1 の同じ名前の型の、26 での実装）。 */
public record KeyPress(Screen screen, KeyEvent event) {

    static KeyPress of(ScreenEvent.KeyPressed.Pre event) { return new KeyPress(event.getScreen(), event.getKeyEvent()); }

    public boolean is(int code) { return event.key() == code; }

    public InputConstants.Key key() { return InputConstants.getKey(event); }

    public void toScreen() { screen.keyPressed(event); }
}
