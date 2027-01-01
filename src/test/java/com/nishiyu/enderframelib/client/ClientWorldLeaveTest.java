package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientAPIImpl;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.command.NoCommands;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.host.View;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * ワールドを離れたときの片付け（{@link ClientWorld#leave}。M6f-7H-7B）: サーバーが開いたセッション（画面・HUD・ワールドの面・手の画面）の
 * ビューと、そのビューが持つ再生中の動画・音の出口・GPU の資源、サーバーが配ったチャンネルの値と HUD の宛先はワールドのもので、
 * 次のワールドへ持ち越さない。以前は時計・鍵の表・ホログラム・面だけを片付け、セッションは開いたまま残った（別のワールドへ入り直すと
 * 前のワールドのビューが生きたまま増えた）。
 */
class ClientWorldLeaveTest {

    @AfterEach
    void cleanUp() {
        for (SessionContext s : ClientWebManager.sessions()) ClientWebManager.clearSession(s.sessionId());
        ClientPubSubManager.clearAll();
        WebHudRenderer.leaveWorld();
    }

    private static int openViews() {
        return ClientViews.live().size();
    }

    @Test
    void leavingAWorldClosesItsSessionsAndForgetsWhatTheServerSent() {
        int before = openViews();
        SessionContext screen = ClientWebManager.getOrCreateSession("world-a:screen");
        SessionContext hud = ClientWebManager.getOrCreateSession("world-a:hud");
        ClientPubSubManager.onReceiveUpdate("world-a:counter", true, Map.of("players", 3));
        HudList.show(hud.sessionId(), HudOptions.DEFAULT);
        View screenView = screen.view(), hudView = hud.view();
        assertEquals(before + 2, openViews());

        ClientWorld.leave();

        assertEquals(List.of(), List.copyOf(ClientWebManager.sessions()), "前のワールドのセッションが残った");
        assertTrue(screenView.isClosed() && hudView.isClosed(), "セッションのビュー（動画・音・GPU の資源）を閉じる");
        assertEquals(before, openViews(), "開いているビューの数が入る前に戻る");
        assertEquals(Map.of(), ClientPubSubManager.getChannelData("world-a:counter"), "前のワールドのチャンネルの値が残った");
        assertEquals(List.of(), HudList.shown(), "前のワールドの HUD の宛先が残った");
    }

    @Test
    void joiningAnotherWorldStartsFromFreshSessions() throws Exception {
        int before = openViews();
        SessionContext first = ClientWebManager.getOrCreateSession("shared:screen");
        first.view().post(w -> w.getDocument().getBody().setAttribute("data-world", "a")).get();
        ClientWorld.leave();

        SessionContext second = ClientWebManager.getOrCreateSession("shared:screen"); // 別のワールドで同じ ID の画面を開いた
        assertNotSame(first, second, "前のワールドのセッションを使い回した");
        assertFalse(second.view().isClosed());
        boolean[] stale = new boolean[1];
        second.view().post(w -> stale[0] = w.getDocument().getBody().hasAttribute("data-world")).get();
        assertFalse(stale[0], "前のワールドの文書が残った");
        assertEquals(before + 1, openViews(), "入り直すたびにビューが増える");
    }

    @Test
    void aClientApiHudStaysWithItsTimersUntilItsOwnerClosesIt() throws Exception {
        ClientSession hud = new EnderFrameClientAPIImpl(NoCommands.none()).hud(Ui.html("<p id='n'>0</p>").session("client-hud-kept"));
        SessionContext world = ClientWebManager.getOrCreateSession("world-b:screen");
        int[] ticks = new int[1];
        hud.setInterval(() -> ticks[0]++, 50);

        ClientWorld.leave();

        assertTrue(world.view().isClosed(), "ワールドのセッションは閉じる");
        SessionContext kept = ClientWebManager.getSession("client-hud-kept");
        assertTrue(kept != null && !kept.view().isClosed(), "クライアントの API の HUD は持ち主が閉じるまで残る");
        assertEquals(List.of("client-hud-kept"), HudList.shown(), "残った HUD の宛先は外さない");
        assertEquals(1, kept.apiTimers.size(), "残ったセッションの時計は止めない");
        hud.close();
        assertTrue(kept.view().isClosed());
    }

    /** 以前は、1 人用のワールドのデータパックから読んだテンプレートを、次に入ったワールドやサーバーでも使った（EF10-4）。 */
    @Test
    void aTemplateOfTheLastWorldIsNotUsedInTheNext() {
        McResourceText.datapack(name -> name.equals("mymod:enderframe_ui/world.html") ? new SourcedText("<p>world a</p>", PageOrigin.SERVER, name) : null);
        try {
            assertEquals("<p>world a</p>", ClientTemplateManager.getTemplate("mymod:world").html());
            McResourceText.datapack(null); // そのワールドのサーバーは、もう無い
            ClientWorld.leave();
            org.junit.jupiter.api.Assertions.assertNull(ClientTemplateManager.getTemplate("mymod:world"));
        } finally {
            McResourceText.datapack(null);
            ClientTemplateManager.clearCache();
        }
    }

    @Test
    void exitingTheGameClosesEverySessionAndTheEngine() {
        ClientSession hud = new EnderFrameClientAPIImpl(NoCommands.none()).hud(Ui.html("<p>hud</p>").session("client-hud-exit"));
        SessionContext world = ClientWebManager.getOrCreateSession("world-c:screen");
        View hudView = ClientWebManager.getSession(hud.id()).view();

        ClientWorld.exitGame();

        assertTrue(world.view().isClosed() && hudView.isClosed(), "終了は全てのセッションを閉じる");
        assertEquals(List.of(), ClientViews.live(), "エンジンのビューが残った");
        assertEquals(List.of(), List.copyOf(ClientWebManager.sessions()));
    }
}
