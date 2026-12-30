package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.network.StopViewingC2SPacket;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.resource.SourcedText;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * セッションの登録簿。取得・作成・破棄・描画キューだけを持ち、
 * セッションに対する操作は {@link SessionContext} のインスタンスメソッドに置く（S3）。
 */
public class ClientWebManager {

    private static final Map<String, SessionContext> SESSIONS = new ConcurrentHashMap<>();

    public static SessionContext getSession(String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) return null;
        return SESSIONS.get(sessionId);
    }

    /** 現在生きている全セッションのスナップショット。描画キューや HUD の横断処理だけが使う。 */
    public static Collection<SessionContext> sessions() {
        return List.copyOf(SESSIONS.values());
    }

    /**
     * セッションを引き、無ければ作る。GPU のビューは Minecraft の描画スレッドで作る（{@code HostGpu} の約束）ので、ほかのスレッドから初めて
     * 引いたときは Minecraft のスレッドで作るのを待つ。
     */
    public static SessionContext getOrCreateSession(String sessionId) {
        return getOrCreateSession(sessionId, () -> PageSize.UNKNOWN);
    }

    /** {@code size} は、作るときだけ Minecraft のスレッドで聞く。もうあるセッションの大きさは変えない。 */
    public static SessionContext getOrCreateSession(String sessionId, Supplier<PageSize> size) {
        String safeId = (sessionId != null && !sessionId.isEmpty()) ? sessionId : "unknown";
        SessionContext found = SESSIONS.get(safeId);
        if (found != null) return found;
        // 時間切れの後に出来たビューは、登録しないので閉じる
        SessionContext made = ClientViews.gpu()
                ? ClientLogicThreads.fromGame(() -> new SessionContext(safeId, size.get()), null, ClientLogicThreads.FROM_GAME_WAIT_MS, SessionContext::close)
                : new SessionContext(safeId, size.get());
        if (made == null) throw new IllegalStateException("セッション '" + safeId + "' のビューを Minecraft のスレッドで作れなかった");
        SessionContext raced = SESSIONS.putIfAbsent(safeId, made);
        if (raced == null) return made;
        made.close(); // 同時に作った方を閉じる
        return raced;
    }

    /**
     * ローカル HTML・サーバー同期のどちらでも使う画面の入口。既存のサーバー管理セッションがあれば
     * サイズだけ合わせて再利用し、そうでなければ HTML を読み込むかサーバー同期を待つ。
     */
    public static void initOrBindSession(String sessionId, String rawHtml, ResourceLocation htmlResource, int width, int height, boolean forceReload) {
        int targetW = width > 0 ? width : 854;
        int targetH = height > 0 ? height : 480;
        SourcedText text;
        Supplier<String> file;
        if ((rawHtml == null || rawHtml.isEmpty()) && htmlResource != null) {
            String name = htmlResource.toString();
            text = McResourceText.read(name);
            file = () -> McResourceText.find(name).text();
        } else {
            text = SourcedText.unknown(rawHtml);
            file = null;
        }
        boolean existed = getSession(sessionId) != null;
        SessionContext session = getOrCreateSession(sessionId);
        if (file != null && text.isEmpty()) session.problems().add(ProblemKind.PAGE, htmlResource.toString(), "");
        // 結ぶのは論理のスレッド（M3f-9b）。空いていればここで結び終え、塞がっていれば列に入れて後で結ぶ
        Runnable bind = () -> session.bind(text, file, targetW, targetH, forceReload, existed);
        boolean done = session.answer(() -> {
            bind.run();
            return true;
        }, () -> false);
        if (!done) session.post(bind);
        session.touch(); // 結んだ頁を次のフレームで組む
    }

    /**
     * 書体の登録が変わった（{@code @font-face} の取得完了など）: 文字の幅が変わりうるので、全てのセッションで前回の木と記憶を捨てて
     * 次のフレームで組み直す（台帳に載らない全体の変化）。
     */
    static void fontsChanged() {
        for (SessionContext ctx : SESSIONS.values()) ctx.view().invalidate().fonts(); // 全ての文字を測り直し、全面を描き直す（M6f-7B の口）
    }

    /**
     * 1 フレームの論理の側の合図（M4-6b。描画が始まる前に 1 回、{@code RenderFrameEvent.Pre} から呼ぶ）: 要るセッションの論理のスレッドに
     * 次のフレームを頼む（テンプレート変数・{@code requestAnimationFrame}・溜まった変更の組み立て・確定。{@code SessionContext#tick}。要るかは
     * {@link SessionPace}）。この後に描く画面・HUD・世界の面は、セッションが確定したフレーム（{@link SessionContext#frame}）を読むだけで、論理の
     * 側を待たない（M3f-9b）。
     */
    public static void beginFrame() {
        double now = ClientFrameClock.now(); // ビューの時刻はゲームの時刻（manualTime。M6f-7C）
        // テンプレート変数は Minecraft の状態なのでここ（Minecraft のスレッド）で写して渡す（M3f-9b。使う頁があるときに 1 度だけ）
        Supplier<Map<String, String>> env = com.google.common.base.Suppliers.memoize(ClientLocalEnvProvider::captureCurrentEnv);
        for (SessionContext session : SESSIONS.values()) session.beginFrame(now, env);
    }

    /**
     * ワールドのセッションを全て閉じる（ワールドを離れたとき。{@link ClientWorld#leave}）。サーバー・画面・ブロック・HUD の指示が開いた
     * セッションはワールドのもので、次のワールドへ持ち越さない。利用者の MOD がクライアントの API で開いたセッションは持ち主が閉じるまで残す。
     */
    static void closeWorldSessions() {
        for (SessionContext session : sessions()) {
            if (!session.clientOwned()) clearSession(session.sessionId());
        }
    }

    /**
     * 誰も使わなくなったサーバーの UI を閉じ、もう見ていないとサーバーに知らせる（ゲームの tick ごと。EF2-3）。閉じた UI をまた映すと、
     * サーバーから取り直す。
     */
    static void closeUnused(double now) {
        for (SessionContext session : SESSIONS.values()) {
            if (reopens(session) && session.use().expired(now)) close(session);
        }
    }

    /** 閉じても、また映すときにサーバーから取り直せる頁か。 */
    static boolean reopens(SessionContext session) { return session.ofServer() && session.kind() != SessionKind.LOCAL; }

    /** 見えていない頁を、待つ時間より早く閉じる（画素のメモリが足りない。{@link PageMemory}）。 */
    static void closeUnseen(String sessionId) {
        SessionContext session = getSession(sessionId);
        if (session != null) close(session);
    }

    /**
     * 使う側が返した。ほかに誰も使っていなければ閉じる。サーバーの HTML だけは、すぐ開き直したときに取り直さずに済むように、少し待つ
     * （{@link #closeUnused}）。
     */
    public static void closeIfUnused(SessionContext session) {
        if (session.use().unused() && session.kind() != SessionKind.SERVER) close(session);
    }

    private static void close(SessionContext session) {
        clearSession(session.sessionId());
        if (!reopens(session)) return;
        try {
            ServerLink.send(new StopViewingC2SPacket(session.sessionId(), session.sync().lastReceived()));
        } catch (RuntimeException ignored) {
            // 切断の途中で接続が無い。サーバーはログアウトで閲覧者を外す
        }
    }

    /**
     * セッションの登録を外し、そのセッションが持つ全状態を片付ける。動いている論理の仕事は待たない（ビューはその後で閉じる。EF1-14）。
     */
    public static void clearSession(String sessionId) {
        if (sessionId == null) return;
        SessionContext ctx = SESSIONS.remove(sessionId);
        if (ctx == null) return;
        com.nishiyu.enderframelib.client.renderer.HudList.closed(sessionId);
        ClientLogicThreads.toGame(() -> com.nishiyu.enderframelib.client.renderer.MinecraftHostSurface.sessionClosed(sessionId));
        ctx.close();
    }

}
