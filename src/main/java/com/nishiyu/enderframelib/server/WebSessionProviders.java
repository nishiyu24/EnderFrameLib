package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.WebSessionProvider;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * セッションのプロバイダの登録簿（{@link WebSessionManager} から分けた。公開の入口は {@link WebSessionManager} の
 * {@code register*}・{@code unregister*}）。登録の種類は 3 つ: ほかの MOD の普通の登録・スクリプティングブリッジの接頭辞ごとの登録
 * （同じ接頭辞を登録し直すと古いものを外す）・MOD 自身の常駐の登録（制御棒のメニュー・サイトのセッション）。
 * ゲームの間続く登録（{@link RegistrationScope#GAME}。常駐のものを含む）はサーバーを止めても外さず、後片付けの確認
 * {@link #countRemovable()} にも数えない。
 */
final class WebSessionProviders {

    private static final Set<WebSessionProvider> ALL = new CopyOnWriteArraySet<>();
    private static final Map<String, WebSessionProvider> BY_PREFIX = new ConcurrentHashMap<>();
    /** サーバーを止めても残す登録。 */
    private static final Set<WebSessionProvider> KEPT = new CopyOnWriteArraySet<>();

    private WebSessionProviders() {}

    /** 登録されている全てのプロバイダ（走査してよい。登録の変更と並行しても壊れない）。 */
    static Iterable<WebSessionProvider> all() {
        return ALL;
    }

    /**
     * {@code sessionId} を受け持つ全てのプロバイダが {@code player} を許すか（受け持つものが無ければ許す）。登録の順で結果が変わらないように
     * 全員に聞き、例外は断ったとみなす。どちらも購読の検査（{@link ServerPubSubManager}）と同じ決まり。
     */
    static boolean allow(ServerPlayer player, String sessionId) {
        for (WebSessionProvider provider : ALL) {
            try {
                if (provider.matchesSession(sessionId) && !provider.allowsPlayer(player, sessionId)) return false;
            } catch (Exception e) {
                EnderFrameLib.LOGGER.warn("プロバイダが例外を投げたためアクセスを拒否しました: session={}", sessionId, e);
                return false;
            }
        }
        return true;
    }

    static void add(WebSessionProvider provider, RegistrationScope scope) {
        if (provider == null) return;
        if (scope == RegistrationScope.GAME) KEPT.add(provider);
        else KEPT.remove(provider);
        ALL.add(provider);
    }

    static void remove(WebSessionProvider provider) {
        KEPT.remove(provider);
        ALL.remove(provider);
    }

    static void putPrefix(String prefix, WebSessionProvider provider) {
        if (prefix == null || provider == null) return;
        WebSessionProvider old = BY_PREFIX.put(prefix, provider);
        if (old != null) ALL.remove(old);
        ALL.add(provider);
    }

    static void removePrefix(String prefix) {
        if (prefix == null) return;
        WebSessionProvider old = BY_PREFIX.remove(prefix);
        if (old != null) ALL.remove(old);
    }

    /** サーバーの停止: サーバーごとの登録（スクリプトの接頭辞の登録を含む）を外す。 */
    static void clearRemovable() {
        BY_PREFIX.clear();
        ALL.removeIf(p -> !KEPT.contains(p));
    }

    /** サーバーごとの登録の数（後片付けの確認）。 */
    static int countRemovable() {
        return (int) ALL.stream().filter(p -> !KEPT.contains(p)).count();
    }
}
