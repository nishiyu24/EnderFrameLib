package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.UiDocumentCompiler;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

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

    public static SessionContext getOrCreateSession(String sessionId) {
        String safeId = (sessionId != null && !sessionId.isEmpty()) ? sessionId : "unknown";
        return SESSIONS.computeIfAbsent(safeId, SessionContext::new);
    }

    /**
     * ローカル HTML・サーバー同期のどちらでも使う画面の入口。既存のサーバー管理セッションがあれば
     * サイズだけ合わせて再利用し、そうでなければ HTML を読み込むかサーバー同期を待つ。
     */
    public static boolean initOrBindSession(String sessionId, String rawHtml, ResourceLocation htmlResource, int width, int height, boolean forceReload) {
        int targetW = width > 0 ? width : 854;
        int targetH = height > 0 ? height : 480;
        String html = rawHtml;
        if ((html == null || html.isEmpty()) && htmlResource != null) {
            html = com.nishiyu.enderframelib.common.DocumentLoader.effectiveResourceTextResolver().apply(htmlResource.toString());
        }
        boolean existed = getSession(sessionId) != null;
        boolean local = html != null && !html.isEmpty();
        String text = html;
        SessionContext session = getOrCreateSession(sessionId);
        // 結ぶのは論理のスレッド（M3f-9b）。すぐ答えられない（ワーカーが仕事中）なら「渡した HTML を読む」と答える。サーバー所有の文書へ
        // 結び直したときだけ外れるが、画面はその答えでサーバーへ同期を頼まないだけで、閉じるときの片付けはサーバー所有かを見直す
        return session.answer(() -> session.bind(text, targetW, targetH, forceReload, existed), () -> local);
    }

    /**
     * 書体の登録が変わった（{@code @font-face} の取得完了など）: 文字の幅が変わりうるので、全てのセッションで前回の木と記憶を捨てて
     * 次のフレームで組み直す（台帳に載らない全体の変化）。
     */
    static void fontsChanged() {
        for (SessionContext ctx : SESSIONS.values()) {
            ctx.post(() -> { // 各セッションの論理のスレッドで（M3f-9b）
                if (ctx.view().document() == null) return;
                ctx.view().markInvalidation(com.nishiyu.enderframelib.common.EngineView.InvalidationLevel.RELAYOUT);
                ctx.view().requestRender();
            });
        }
    }

    public static void recomputeAllLayouts() {
        // 画像の読み込みなど箱の外の資源が変わった: 同じ大きさでの作り直しは前回の木を使わずに全体を組み直す（各セッションの論理のスレッドで）
        for (SessionContext ctx : SESSIONS.values()) {
            ctx.post(() -> {
                if (ctx.view().document() != null) ctx.view().recomputeLayout(ctx.view().rootW(), ctx.view().rootH());
            });
        }
    }

    /** 次のフレームを頼んだセッションがあるか（頼みはセッションが持つ。M3f-9a で登録簿の汚れの印の集合を消した）。 */
    static boolean hasPendingRenders() {
        for (SessionContext session : SESSIONS.values()) if (session.frameRequested()) return true;
        return false;
    }

    /**
     * 1 フレームの論理の側の合図（M4-6b。描画が始まる前に 1 回、{@code RenderFrameEvent.Pre} から呼ぶ）: 全てのセッションの論理のスレッドに
     * 次のフレームを頼む（テンプレート変数・{@code requestAnimationFrame}・溜まった変更の組み立て・確定。{@code SessionContext#tick}）。
     * この後に描く画面・HUD・世界の面は、セッションが確定したフレーム（{@link SessionContext#frame}）を読むだけで、論理の側を待たない（M3f-9b）。
     */
    public static void beginFrame() {
        processRenderQueue();
    }

    /** 全てのセッションに次のフレームを頼む（画面が自分の状態を DOM へ写した直後にも呼ぶ）。 */
    public static void processRenderQueue() {
        long now = System.currentTimeMillis();
        Map<String, String> env = null; // テンプレート変数は Minecraft の状態なのでここ（Minecraft のスレッド）で写して渡す（M3f-9b）
        for (SessionContext session : SESSIONS.values()) {
            if (env == null && session.wantsEnv(now)) env = ClientLocalEnvProvider.captureCurrentEnv();
            session.requestTick(now, session.wantsEnv(now) ? env : null);
        }
    }

    /** セッションの登録を外し、そのセッションが持つ全状態を片付ける。 */
    public static void clearSession(String sessionId) {
        if (sessionId == null) return;
        SessionContext ctx = SESSIONS.remove(sessionId);
        if (ctx != null) ctx.post(() -> ctx.view().close()); // 片付けはそのセッションの論理のスレッドで（M3f-9b）
    }

}
