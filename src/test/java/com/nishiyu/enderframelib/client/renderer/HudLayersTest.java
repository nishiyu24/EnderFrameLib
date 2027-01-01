package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientAPIImpl;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** 画面の手前に出す HUD と、時間で消える HUD（EF14-3）。 */
@ExtendWith(MinecraftTestBootstrap.class)
class HudLayersTest {
    private static final List<String> ALL = List.of("s:front", "m:plain", "m:front", "s:plain");

    @AfterEach
    void close() {
        ClientWebManager.sessions().forEach(s -> ClientWebManager.clearSession(s.sessionId()));
        WebHudRenderer.leaveWorld();
        HudList.frame(null);
        EnderFrameBuiltInConfig.CURRENT.hudInFront = true;
    }

    private static void fromServer(String id, HudOptions options) {
        ClientWebManager.initOrBindSession(id, "<p>" + id + "</p>", null, 100, 100, false);
        HudList.show(id, HudOptions.DEFAULT);
        HudList.optionsFromServer(id, options);
    }

    private static void fromMod(String id, HudOptions options) {
        new EnderFrameClientAPIImpl(NoCommands.none()).hud(Ui.html("<p>mod</p>").session(id), options);
    }

    private static void showAll() {
        fromServer("s:front", HudOptions.front());
        fromMod("m:plain", HudOptions.DEFAULT);
        fromMod("m:front", HudOptions.front());
        fromServer("s:plain", HudOptions.DEFAULT);
        assertEquals(ALL, HudList.shown());
    }

    private static void layers(List<String> behind, List<String> front) {
        assertEquals(behind, HudList.layer(HudList.shown(), false));
        assertEquals(front, HudList.layer(HudList.shown(), true));
    }

    @Test
    void everyPageIsDrawnOnceBehindOrInFrontOfTheScreen() {
        showAll();
        layers(List.of("m:plain", "s:plain", "s:front", "m:front"), List.of());
        HudList.frame(new Screen(Component.empty()) {});
        layers(List.of("m:plain", "s:plain"), List.of("s:front", "m:front"));
    }

    @Test
    void theKeyPutsAllPagesBehindTheScreen() {
        showAll();
        HudList.frame(new Screen(Component.empty()) {});
        EnderFrameBuiltInConfig.CURRENT.hudInFront = false;
        layers(List.of("m:plain", "s:plain", "s:front", "m:front"), List.of());
    }

    @Test
    void aNoticeGoesAwayByItself() {
        fromMod("m:notice", HudOptions.notice(4));
        fromServer("s:notice", HudOptions.notice(4));
        fromMod("m:stays", HudOptions.front());
        long now = Util.getMillis();
        HudList.expire(now + 3000);
        assertEquals(List.of("m:notice", "s:notice", "m:stays"), HudList.shown());
        HudList.expire(now + 4500);
        assertEquals(List.of("m:stays"), HudList.shown());
        assertNull(ClientWebManager.getSession("m:notice"), "消えた通知のセッションが残った");
    }

    /** ページを読む時間で、見える時間が短くならない。もう一度描いても延びない。 */
    @Test
    void theTimeBeginsWhenThePageCanBeSeen() throws InterruptedException {
        fromMod("m:notice", HudOptions.notice(4));
        long shown = Util.getMillis();
        Thread.sleep(300);
        HudList.seen("m:notice");
        HudList.expire(shown + 4200);
        assertEquals(List.of("m:notice"), HudList.shown());
        long seen = Util.getMillis();
        Thread.sleep(300);
        HudList.seen("m:notice");
        HudList.expire(seen + 4050);
        assertEquals(List.of(), HudList.shown());
    }

    @Test
    void showingAgainBeginsAnew() {
        fromServer("s:notice", HudOptions.notice(4));
        HudList.show("s:notice", HudOptions.DEFAULT); // サーバーが、ふつうの HUD として出し直した
        HudList.expire(Util.getMillis() + 60_000);
        assertEquals(List.of("s:notice"), HudList.shown());
        HudList.frame(new Screen(Component.empty()) {});
        layers(List.of("s:notice"), List.of());
    }

    @Test
    void theServerCannotChangeThePagesOfAMod() {
        fromMod("m:front", HudOptions.front());
        HudList.optionsFromServer("m:front", HudOptions.notice(1));
        HudList.optionsFromServer("nobody", HudOptions.front());
        HudList.expire(Util.getMillis() + 60_000);
        assertEquals(List.of("m:front"), HudList.shown());
        assertNotNull(ClientWebManager.getSession("m:front"));
    }

    @Test
    void aTimeHasToMakeSense() {
        for (double wrong : new double[] {-1, Double.NaN, Double.POSITIVE_INFINITY, HudOptions.MAX_SECONDS + 1}) {
            assertThrows(IllegalArgumentException.class, () -> new HudOptions(true, wrong));
            assertThrows(IllegalArgumentException.class, () -> HudOptions.notice(wrong));
        }
        assertThrows(IllegalArgumentException.class, () -> HudOptions.notice(0));
    }
}
