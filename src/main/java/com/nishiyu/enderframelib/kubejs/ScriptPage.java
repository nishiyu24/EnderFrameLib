package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UiIds;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * 台本から見た 1 つの頁。頁を見せられなかったとき（EnderFrameLib の無い人）は {@code state} が null で、何をしても何も起きない（台本に毎回
 * 確かめさせない）。
 */
public final class ScriptPage {
    private final @Nullable UIStateImpl state;

    ScriptPage(@Nullable UIStateImpl state) {
        this.state = state;
    }

    @Info("The name of the page, such as 'mypack:shop'. A page made from HTML has its id here.")
    public String getName() { return state != null ? state.name() : ""; }

    @Info("The id of this page. EnderFrame.find(id) gives the page back.")
    public String getId() { return state != null ? state.instanceId() : ""; }

    @Info("Whether the page is gone. It is also true when the page could not be shown, because the player does not have EnderFrameLib. Everything else does nothing then.")
    public boolean isClosed() { return state == null || state.isClosed(); }

    @Info("The players who see the page now.")
    public Collection<ServerPlayer> getPlayers() { return state != null ? List.copyOf(state.viewers()) : List.of(); }

    // ------------------------------------------------------------------ 値

    @Info("Sets a value of the page: {{key}} in the HTML. Text, numbers, true and false, items, lists and objects of these. null removes it.")
    public ScriptPage set(KubeJSContext cx, String key, @Nullable Object value) {
        Object plain = ScriptCall.checked(cx, () -> ScriptValues.plain(key, value));
        if (!isClosed()) state.set(key, plain);
        return this;
    }

    @Info("Sets several values: page.set({title: 'Shop', coins: 12}).")
    public ScriptPage set(KubeJSContext cx, Map<String, Object> values) {
        values.forEach((key, value) -> set(cx, key, value));
        return this;
    }

    @Info("The value of this key, or null.")
    public @Nullable Object get(String key) { return state != null ? state.get(key) : null; }

    @Info("All values of the page.")
    public Map<String, Object> getValues() { return state != null ? state.snapshot() : Map.of(); }

    // ------------------------------------------------------------------ 操作

    /** 台本の受け手。{@code reload} は、読み込んだときの KubeJS の台本のまとまり。 */
    private record Handler(Object reload, ScriptCall call, UIStateImpl page, String action, Consumer<PageAction> function) implements BiConsumer<ServerPlayer, CompoundTag> {
        @Override
        public void accept(ServerPlayer player, CompoundTag payload) {
            PageAction event = PageAction.of(new ScriptPage(page), player, action, payload);
            if (event != null) call.run(() -> function.accept(event));
        }
    }

    @Info("Runs the function when a player uses onclick=\"server:<action>\" in this page: page.on('buy', event => { let count = event.integer(1, 64) }). One function for each action; a later one replaces it.")
    public ScriptPage on(KubeJSContext cx, String action, Consumer<PageAction> handler) {
        ScriptCall.checked(cx, () -> {
            if (UiIds.isValidAction(action)) return action;
            throw new IllegalArgumentException("'" + action + "' cannot be the name of an action. Use letters, digits and _ . / -");
        });
        if (isClosed()) return this;
        Set<String> declared = state.declaredActions();
        if (!declared.isEmpty() && !declared.contains(action)) {
            ScriptCall.warn(cx, "The page '" + getName() + "' has no onclick=\"server:" + action + "\". Its actions are: " + String.join(", ", new TreeSet<>(declared)));
        }
        state.forgetActions(old -> old instanceof Handler known && known.reload != cx.kjsFactory); // /reload の前の台本の受け手を残さない
        state.onAction(action, new Handler(cx.kjsFactory, new ScriptCall(cx, "page.on('" + action + "')", false), state, action, handler));
        return this;
    }

    @Info("Only players for whom the function answers true can see the page and use it.")
    public ScriptPage allow(KubeJSContext cx, Predicate<ServerPlayer> condition) {
        ScriptCall call = new ScriptCall(cx, "page.allow", true);
        if (!isClosed()) state.setAccessValidator(player -> call.ask(() -> condition.test(player), false));
        return this;
    }

    // ------------------------------------------------------------------ 見せる

    @Info("Shows the page to a player as a screen.")
    public ScriptPage open(ServerPlayer player) { return show(player, UiPlacement.SCREEN); }

    @Info("Shows the page to a player as a HUD. page.hide(player) takes it away.")
    public ScriptPage hud(ServerPlayer player) { return show(player, UiPlacement.HUD); }

    private ScriptPage show(ServerPlayer player, UiPlacement placement) {
        if (!isClosed()) state.show(player, placement);
        return this;
    }

    @Info("Takes the page away from a player.")
    public ScriptPage hide(ServerPlayer player) {
        if (!isClosed()) state.hideFrom(player);
        return this;
    }

    @Info("Replaces the HTML of the page. The values stay.")
    public ScriptPage html(String html) {
        if (!isClosed()) state.loadHtml(html);
        return this;
    }

    @Info("Closes the page for everyone and forgets its values.")
    public void close() { if (state != null) state.close(); }

    @Override
    public String toString() { return "EnderFramePage[" + getId() + "]"; }
}
