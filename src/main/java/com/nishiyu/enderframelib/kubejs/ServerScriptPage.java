package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.UiOpener;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * サーバーのスクリプトから見た 1 つのページ。ページを見せられなかったとき（EnderFrameLib の無い人）は {@code state} が null で、何をしても何も起きない（スクリプトに毎回
 * 確かめさせない）。
 */
public final class ServerScriptPage extends ScriptPage {
    private final @Nullable UIStateImpl state;

    ServerScriptPage(@Nullable UIStateImpl state) { this.state = state; }

    @Override public String getName() { return state != null ? state.name() : ""; }

    @Override public String getId() { return state != null ? state.instanceId() : ""; }

    @Override public boolean isClosed() { return state == null || state.isClosed(); }

    @Info("The players who see the page now.")
    public Collection<ServerPlayer> getPlayers() { return state != null ? List.copyOf(state.viewers()) : List.of(); }

    @Override void store(String key, @Nullable Object value) { state.set(key, value); }

    @Override public Map<String, Object> getValues() { return state != null ? state.snapshot() : Map.of(); }

    // ------------------------------------------------------------------ 操作

    /** スクリプトの受け手。{@code reload} は、読み込んだときの KubeJS のスクリプトのまとまり。 */
    private record Handler(Object reload, ScriptCall call, UIStateImpl page, String action, Consumer<PageAction> function) implements BiConsumer<ServerPlayer, CompoundTag> {
        @Override
        public void accept(ServerPlayer player, CompoundTag payload) {
            PageAction event = PageAction.of(new ServerScriptPage(page), player, action, payload);
            if (event != null) call.run(() -> function.accept(event));
        }
    }

    @Override Set<String> actions() { return state.declaredActions(); }

    @Override String prefix() { return "server:"; }

    @Override
    void listen(KubeJSContext cx, String action, Consumer<PageAction> handler) {
        state.forgetActions(old -> old instanceof Handler known && known.reload != cx.kjsFactory); // /reload の前のスクリプトの受け手を残さない
        state.onAction(action, new Handler(cx.kjsFactory, new ScriptCall(cx, "page.on('" + action + "')", false), state, action, handler));
    }

    @Info("Only players for whom the function answers true can see the page and use it.")
    public ServerScriptPage allow(KubeJSContext cx, Predicate<ServerPlayer> condition) {
        ScriptCall call = new ScriptCall(cx, "page.allow", true);
        if (!isClosed()) state.setAccessValidator(player -> call.ask(() -> condition.test(player), false));
        return this;
    }

    // ------------------------------------------------------------------ 見せる

    @Info("Shows the page to a player as a screen.")
    public ServerScriptPage open(ServerPlayer player) { return show(player, UiPlacement.SCREEN); }

    @Info("Shows the page to a player as a HUD. page.hide(player) takes it away.")
    public ServerScriptPage hud(ServerPlayer player) { return show(player, UiPlacement.HUD); }

    @Info("Shows the page to a player as a HUD in front of the open screen with {front: true}, and for some seconds with {seconds: 10}.")
    public ServerScriptPage hud(KubeJSContext cx, ServerPlayer player, Map<String, Object> options) {
        HudOptions how = ScriptCall.checked(cx, () -> ScriptOptions.hud(options));
        if (!isClosed() && state.show(player, UiPlacement.HUD)) UiOpener.sendOptions(player, state.instanceId(), how);
        return this;
    }

    private ServerScriptPage show(ServerPlayer player, UiPlacement placement) {
        if (!isClosed()) state.show(player, placement);
        return this;
    }

    @Info("Takes the page away from a player.")
    public ServerScriptPage hide(ServerPlayer player) {
        if (!isClosed()) state.hideFrom(player);
        return this;
    }

    @Override
    public ServerScriptPage html(String html) {
        if (!isClosed()) state.loadHtml(html);
        return this;
    }

    @Override public void close() { if (state != null) state.close(); }
}
