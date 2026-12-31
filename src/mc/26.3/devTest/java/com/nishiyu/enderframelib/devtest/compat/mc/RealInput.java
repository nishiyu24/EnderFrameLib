package com.nishiyu.enderframelib.devtest.compat.mc;

import org.lwjgl.sdl.SDLEvents;

/** 本物のマウスとキーボード。 */
public final class RealInput {
    private RealInput() {}

    /** 窓が前にあっても、本物の入力を受けない（描画のスレッドで呼ぶ）。スクリプトの間に人が触ると、視点が動くため。 */
    public static void detach() {
        for (int event : new int[] {SDLEvents.SDL_EVENT_KEY_DOWN, SDLEvents.SDL_EVENT_KEY_UP, SDLEvents.SDL_EVENT_TEXT_INPUT, SDLEvents.SDL_EVENT_TEXT_EDITING,
                SDLEvents.SDL_EVENT_MOUSE_MOTION, SDLEvents.SDL_EVENT_MOUSE_BUTTON_DOWN, SDLEvents.SDL_EVENT_MOUSE_BUTTON_UP, SDLEvents.SDL_EVENT_MOUSE_WHEEL}) {
            SDLEvents.SDL_SetEventEnabled(event, false);
        }
    }
}
