package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.state.UIState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * {@link UiProvider} の登録簿。登録の種類は 3 つ: ほかの MOD の普通の登録・スクリプティングブリッジの接頭辞ごとの登録（同じ接頭辞を登録し
 * 直すと古いものを外す）・MOD 自身の常駐の登録（制御棒のメニュー・サイトの頁）。ゲームの間続く登録（{@link RegistrationScope#GAME}。常駐の
 * ものを含む）はサーバーを止めても外さず、後片付けの確認 {@link #countRemovable()} にも数えない。
 */
@ApiStatus.Internal
public final class UiProviders {

    private static final Set<UiProvider> ALL = new CopyOnWriteArraySet<>();
    private static final Map<String, UiProvider> BY_PREFIX = new ConcurrentHashMap<>();
    /** サーバーを止めても残す登録。 */
    private static final Set<UiProvider> KEPT = new CopyOnWriteArraySet<>();

    private UiProviders() {}

    /**
     * {@code id} を受け持つ全ての提供元が {@code player} を許すか（受け持つものが無ければ許す）。登録の順で結果が変わらないように全員に聞き、
     * 例外は断ったとみなす。どちらも購読の検査（{@code ServerPubSubManager}）と同じ決まり。
     */
    static boolean allow(ServerPlayer player, String id) {
        for (UiProvider provider : ALL) {
            try {
                if (provider.matches(id) && !provider.allowsPlayer(player, id)) return false;
            } catch (Exception e) {
                EnderFrameLib.LOGGER.warn("プロバイダが例外を投げたためアクセスを拒否しました: id={}", id, e);
                return false;
            }
        }
        return true;
    }

    /** 登録簿に無い {@code id} の UI を、最初に受け持つ提供元に作らせる（見せてよい人かは確かめた後に呼ぶ）。作らなければ null。 */
    public static @Nullable UIStateImpl provide(String id) {
        UiProvider provider = first(id);
        UIState state = provider != null ? provider.provide(id) : null;
        if (state == null) return null;
        if (state instanceof UIStateImpl made && made.instanceId().equals(id)) return made;
        EnderFrameLib.LOGGER.warn("[EnderFrameLib] {} returned the UI '{}' for the id '{}'; ignored", provider.getClass().getName(), state.instanceId(), id);
        return null;
    }

    /** {@code id} を最初に受け持つ提供元に、操作を渡す。 */
    public static void act(ServerPlayer player, String id, String action, String value, CompoundTag payload) {
        UiProvider provider = first(id);
        if (provider != null) provider.onAction(player, id, action, value, payload);
    }

    private static @Nullable UiProvider first(String id) {
        for (UiProvider provider : ALL) if (provider.matches(id)) return provider;
        return null;
    }

    public static void add(@Nullable UiProvider provider, RegistrationScope scope) {
        if (provider == null) return;
        if (scope == RegistrationScope.GAME) KEPT.add(provider);
        else KEPT.remove(provider);
        ALL.add(provider);
    }

    public static void remove(@Nullable UiProvider provider) {
        if (provider == null) return;
        KEPT.remove(provider);
        ALL.remove(provider);
    }

    public static void putPrefix(@Nullable String prefix, @Nullable UiProvider provider) {
        if (prefix == null || provider == null) return;
        UiProvider old = BY_PREFIX.put(prefix, provider);
        if (old != null) ALL.remove(old);
        ALL.add(provider);
    }

    public static void removePrefix(@Nullable String prefix) {
        if (prefix == null) return;
        UiProvider old = BY_PREFIX.remove(prefix);
        if (old != null) ALL.remove(old);
    }

    /** サーバーの停止: サーバーごとの登録（スクリプトの接頭辞の登録を含む）を外す。 */
    public static void clearRemovable() {
        BY_PREFIX.clear();
        ALL.removeIf(p -> !KEPT.contains(p));
    }

    /** サーバーごとの登録の数（後片付けの確認）。 */
    public static int countRemovable() {
        return (int) ALL.stream().filter(p -> !KEPT.contains(p)).count();
    }
}
