package com.nishiyu.enderframelib.devtools.loader;

import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.boot.DevToolsBoot;
import com.nishiyu.enderframelib.loader.Registration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/** NeoForge が作る、DevTools の入口。中身は {@link DevTools#init}。 */
@Mod(DevTools.MODID)
public final class DevToolsEntry {
    public DevToolsEntry(IEventBus bus, ModContainer mod) {
        DevToolsBoot.init(new Registration(bus, mod));
    }
}
