package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.command.NoCommands;

/** ほかのパッケージの試験に、本物のサーバーの API を渡す。 */
public final class ApiTesting {
    private ApiTesting() {}

    public static EnderFrameAPI create() { return new EnderFrameAPIImpl(NoCommands.none()); }
}
