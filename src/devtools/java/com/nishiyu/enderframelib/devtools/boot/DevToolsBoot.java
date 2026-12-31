package com.nishiyu.enderframelib.devtools.boot;

import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.client.ClientTools;
import com.nishiyu.enderframelib.devtools.command.DevCommands;
import com.nishiyu.enderframelib.devtools.display.DisplayContent;
import com.nishiyu.enderframelib.devtools.display.DisplayServer;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.Registration;
import com.nishiyu.enderframelib.loader.ServerEvents;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;

/** DevTools の起動。 */
public final class DevToolsBoot {
    private DevToolsBoot() {}

    /** ローダーがこの MOD を作るときに、1 度呼ぶ。 */
    public static void init(Registration mod) {
        DisplayContent.init(mod);
        DisplayServer.init(new ServerEvents());
        DevCommands.add();
        if (Loader.client()) ClientTools.init(new ClientEvents(), new ClientRegistration(mod));
        DevTools.LOGGER.info("EnderFrameLib DevTools Initialized.");
    }
}
