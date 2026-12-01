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
    private static final Set<String> DIRTY_SESSIONS = ConcurrentHashMap.newKeySet();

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

        SessionContext ctx = getSession(sessionId);
        if (ctx != null) ctx.sync().markExplicitSize();
        if (!forceReload && ctx != null && ctx.sync().isServerManaged() && ctx.view().document() != null) {
            if (ctx.view().rootW() != targetW || ctx.view().rootH() != targetH) {
                ctx.view().recomputeLayout(targetW, targetH);
            } else {
                ctx.view().requestRender();
            }
            return false;
        }

        String resolvedHtml = rawHtml;
        if ((resolvedHtml == null || resolvedHtml.isEmpty()) && htmlResource != null) {
            resolvedHtml = com.nishiyu.enderframelib.common.DocumentLoader.effectiveResourceTextResolver().apply(htmlResource.toString());
        }

        if (resolvedHtml != null && !resolvedHtml.isEmpty()) {
            getOrCreateSession(sessionId).loadLocalHtml(resolvedHtml, targetW, targetH);
            return true;
        }

        SessionContext session = getOrCreateSession(sessionId);
        session.sync().markExplicitSize();
        session.sync().setServerManaged(true);
        ClientScreenInteractionManager.ensureSynced(sessionId);
        if (session.view().document() != null && (session.view().rootW() != targetW || session.view().rootH() != targetH)) {
            session.view().recomputeLayout(targetW, targetH);
        }
        return false;
    }

    /**
     * 書体の登録が変わった（{@code @font-face} の取得完了など）: 文字の幅が変わりうるので、全てのセッションで前回の木と記憶を捨てて
     * 次のフレームで組み直す（台帳に載らない全体の変化）。
     */
    static void fontsChanged() {
        for (SessionContext ctx : SESSIONS.values()) {
            if (ctx.view().document() != null) {
                ctx.view().markInvalidation(com.nishiyu.enderframelib.common.EngineView.InvalidationLevel.RELAYOUT);
                ctx.view().requestRender();
            }
        }
    }

    public static void recomputeAllLayouts() {
        // 画像の読み込みなど箱の外の資源が変わった: 同じ大きさでの作り直しは前回の木を使わずに全体を組み直す
        for (SessionContext ctx : SESSIONS.values()) {
            if (ctx.view().document() != null) {
                ctx.view().recomputeLayout(ctx.view().rootW(), ctx.view().rootH());
            }
        }
    }

    static void markDirty(String sessionId) {
        if (sessionId == null || sessionId.isEmpty()) return;
        DIRTY_SESSIONS.add(sessionId);
    }

    static boolean hasPendingRenders() {
        return !DIRTY_SESSIONS.isEmpty();
    }

    /**
     * 1 フレームの論理の側（M4-6b。描画が始まる前に 1 回、{@code RenderFrameEvent.Pre} から呼ぶ）: テンプレート変数を使うセッションの変数を
     * 更新し、溜まった描画要求を消化する（再スタイル・レイアウト・シーン）。この後に描く画面・HUD・世界の面は、ビューの不変のフレームの値を
     * 読むだけ（以前は描画のコードがそれぞれ描く前にセッションの準備と描画キューの消化を呼んでいた）。
     */
    public static void beginFrame() {
        for (SessionContext session : SESSIONS.values()) session.tickTemplateVariables();
        processRenderQueue();
    }

    public static void processRenderQueue() {
        ClientScheduler.onRenderFrame(System.currentTimeMillis());
        if (DIRTY_SESSIONS.isEmpty()) return;
        for (String sessionId : new ArrayList<>(DIRTY_SESSIONS)) {
            DIRTY_SESSIONS.remove(sessionId);
            SessionContext session = SESSIONS.get(sessionId);
            if (session == null) continue;
            // サーバーの変異が上書きした、まだ送っていない入力の文字・ホバーの印をクライアントの値で戻してから組む
            session.input().applyLocalOverrides();
            session.view().flushInvalidation();
        }
    }

    /** セッションの登録を外し、そのセッションが持つ全状態を片付ける。 */
    public static void clearSession(String sessionId) {
        if (sessionId == null) return;
        DIRTY_SESSIONS.remove(sessionId);
        SessionContext ctx = SESSIONS.remove(sessionId);
        if (ctx != null) {
            ctx.view().close();
        }
    }

}
