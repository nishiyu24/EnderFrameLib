package com.nishiyu.enderframelib.loader.entry;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.loader.Registration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/** NeoForge が作る、この MOD の入口。中身は {@link EnderFrameLib#init}。 */
@Mod(EnderFrameLib.MODID)
public final class ModEntry {
    public ModEntry(IEventBus bus, ModContainer mod) {
        EnderFrameLib.init(new Registration(bus, mod));
    }
}
