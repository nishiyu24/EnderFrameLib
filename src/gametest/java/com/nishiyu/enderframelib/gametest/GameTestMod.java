package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.loader.Registration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/**
 * ゲームの中の試験と、試験のページ・動画だけの MOD（EF13-11）。配らない。試験の名前空間は、本体の分が {@code enderframelib}、DevTools の要る分
 * （{@code gametest.devtools}）が {@code enderframelib_devtools}。
 */
@Mod(GameTestMod.MODID)
public final class GameTestMod {
    public static final String MODID = "enderframelib_gametest";

    public GameTestMod(IEventBus bus, ModContainer mod) { TestScreens.register(new Registration(bus, mod)); }
}
