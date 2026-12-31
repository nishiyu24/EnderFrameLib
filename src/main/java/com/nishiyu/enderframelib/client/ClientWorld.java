package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.network.StateNbtConverter;

/**
 * クライアントがワールドを離れるときの片付け（M6f-7H-7B）。
 *
 * <p>サーバー・画面・ブロック・HUD の指示が開いたセッションはワールドのもので、次のワールドへ持ち越さない。そのビューと、ビューが持つ
 * 再生中の動画・音の出口・GPU の資源・時計を閉じ、サーバーが送った値（チャンネル・鍵の表・追跡と照準・ホログラム・画面とスピーカーの結び）
 * を捨てる。同じ ID の画面を次のワールドで開くと新しいセッションで作る。利用者の MOD がクライアントの API で開いたセッション
 * （{@code EnderFrameClientAPI#open}・{@code #hud}）は持ち主が閉じるまで残す（時計も止めない）。以前は時計・鍵の表・ホログラム・面だけを
 * 片付け、セッションは開いたまま残った（入り直すたびにビューが増え、前のワールドの文書を使い回した）。</p>
 */
public final class ClientWorld {
    /** 閉じ終わるのを待つ上限（ミリ秒）。ふつうは、動いている仕事が 1 つ終わるまでなので、すぐ済む。 */
    private static final long CLOSE_WAIT_MS = 500;

    private ClientWorld() {}

    /** ワールドを離れた（{@code ClientPlayerNetworkEvent.LoggingOut}。Minecraft の描画スレッド）。 */
    public static void leave() {
        PageRequests.clear();
        ServerLink.leaveWorld();
        ClientWebManager.closeWorldSessions(); // ビューは描画スレッドで閉じる（GPU の資源。HostGpu の約束）
        WebHudRenderer.leaveWorld();
        ClientPubSubManager.clearAll();
        StateNbtConverter.clearReceivedKeyTables();
        com.nishiyu.enderframelib.client.template.ClientTemplateManager.clearCache(); // 前のワールドのデータパックから読んだものを、次のワールドで使わない
        HologramRenderer.clear();
        MinecraftHostSurface.release();
        com.nishiyu.enderframelib.client.media.WebImages.leaveWorld();
        ClientViews.serverImages().leaveServer();
        PageMemory.trim();
        if (!SessionLoop.awaitClosed(CLOSE_WAIT_MS)) {
            com.nishiyu.enderframelib.EnderFrameLib.LOGGER.warn("Some EnderFrame pages are still running a task; they will be closed when it ends");
        }
    }

    /**
     * ゲームを終える（{@code GameShuttingDownEvent}。Minecraft の描画スレッドで、GL の文脈が有効なうち）: ワールドの片付けの後、残った
     * セッション（クライアントの API が開いたもの）も閉じ、MOD のエンジンを閉じる（全てのビュー・作業スレッド・装置）。閉じ切れなければ
     * 記録して終了を続ける（ゲームの終了を止めない。エンジンは終わらない仕事を上限なしで待つので、その仕事があるうちは閉じない）。
     */
    public static void exitGame() {
        leave();
        for (SessionContext session : ClientWebManager.sessions()) ClientWebManager.clearSession(session.sessionId());
        if (!SessionLoop.awaitClosed(CLOSE_WAIT_MS)) {
            com.nishiyu.enderframelib.EnderFrameLib.LOGGER.warn("The EnderFrame engine is left open at game exit: a page is still running a task");
            return;
        }
        try {
            ClientLogicThreads.waitForLogic(ClientViews::shutdown);
        } catch (RuntimeException e) {
            com.nishiyu.enderframelib.EnderFrameLib.LOGGER.warn("Closing the EnderFrame engine at game exit did not finish: {}", e.toString());
        }
    }
}
