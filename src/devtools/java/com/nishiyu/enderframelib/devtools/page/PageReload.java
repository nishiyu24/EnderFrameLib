package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.gui.PageRefresh;
import com.nishiyu.enderframelib.server.PageWatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.server.MinecraftServer;

/** ページを初めから読み直す（ツールが頼む。Minecraft のスレッド）。 */
public enum PageReload {
    /** 全て読み直した。 */
    WHOLE,
    /** サーバーが別の PC にあり、HTML のファイルは、サーバーが覚えている物のまま。 */
    FAR,
    /** Java のコードが作った HTML で、読み直すファイルが無い。 */
    MADE;

    public static PageReload again(SessionContext page) {
        Minecraft mc = Minecraft.getInstance(); // 試験には無い
        Screen screen = mc == null ? null : mc.screen;
        MinecraftServer server = mc == null ? null : mc.getSingleplayerServer();
        boolean fromServer = page.kind() == SessionKind.SERVER;
        if (fromServer && server != null) PageWatch.readAll(server);
        PageRefresh.again(page, screen);
        if (fromServer) return server == null ? FAR : WHOLE;
        return page.kind() == SessionKind.LOCAL && !(screen instanceof EnderScreen shown && shown.getWebSessionId().equals(page.sessionId())) ? MADE : WHOLE;
    }
}
