package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientAPIImpl;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.command.NoCommands;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 2 つの MOD の HUD が両方出て、消せるのは自分のものだけ（EF2-9）。 */
class HudListTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void close() {
        ClientWebManager.sessions().forEach(s -> ClientWebManager.clearSession(s.sessionId()));
        WebHudRenderer.leaveWorld();
    }

    private static void fromServer(String id) {
        ClientWebManager.initOrBindSession(id, "<p>" + id + "</p>", null, 100, 100, false);
        HudList.show(id, HudOptions.DEFAULT);
    }

    private static ClientSession fromMod(String id) {
        return new EnderFrameClientAPIImpl(NoCommands.none()).hud(Ui.html("<p>mod</p>").session(id));
    }

    @Test
    @DisplayName("出した順に重なり、同じ ID を出し直しても順は変わらない")
    void hudsAreStackedInTheOrderTheyWereShown() {
        fromServer("a:hud");
        fromMod("b:hud");
        fromServer("c:hud");
        fromServer("a:hud");
        assertEquals(List.of("a:hud", "b:hud", "c:hud"), HudList.shown());
    }

    @Test
    @DisplayName("サーバーは、クライアントの MOD の HUD を消せない")
    void theServerClearsOnlyItsOwn() {
        fromServer("a:hud");
        ClientSession mod = fromMod("b:hud");
        fromServer("c:hud");
        HudList.clearFromServer("b:hud");
        assertEquals(List.of("a:hud", "b:hud", "c:hud"), HudList.shown());
        HudList.clearFromServer("a:hud");
        assertEquals(List.of("b:hud", "c:hud"), HudList.shown());
        assertNull(ClientWebManager.getSession("a:hud"));
        HudList.clearFromServer("");
        assertEquals(List.of("b:hud"), HudList.shown());
        assertNotNull(HudList.open("b:hud"));

        mod.close();
        assertNull(HudList.open("b:hud"));
        assertEquals(List.of(), HudList.shown());
    }

    @Test
    @DisplayName("HUD を閉じてすぐ同じ ID で画面を開いても、そのページは HUD に出ない")
    void aClosedHudIsNotShownAgainWithTheNextPage() {
        fromMod("b:hud").close();
        ClientWebManager.initOrBindSession("b:hud", "<p>screen</p>", null, 100, 100, false);
        assertEquals(List.of(), HudList.shown());
    }
}
