package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** クライアントのスクリプトから見た 1 つのページ（EF12-4）。サーバーは関わらない。 */
public final class ClientScriptPage extends ScriptPage {
    private record Handler(Object reload, ScriptCall call, Consumer<PageAction> function) {}

    private final String id;
    private final OwnPage page;
    private final Map<String, Handler> handlers = new HashMap<>();
    private String name;

    ClientScriptPage(String id, OwnPage page) {
        this.id = name = id;
        this.page = page;
    }

    /** スクリプトの書いたページを映す。 */
    ClientScriptPage show(PageRef ref) {
        name = ref.name() != null ? ref.name().toString() : id;
        page.zoomable(ref.zoom());
        page.show(ref.name() != null ? name : null, ref.html() != null ? ref.html() : "", ref.width(), ref.height());
        return this;
    }

    void keep() { page.keep(); }

    @Override public String getName() { return name; }

    @Override public String getId() { return id; }

    @Override public boolean isClosed() { return page.isClosed(); }

    @Override void store(String key, @Nullable Object value) { page.set(key, value); }

    @Info("All values of the page. What the player typed into a data-model field is text.")
    @Override
    public Map<String, Object> getValues() { return page.values(); }

    @Override Set<String> actions() { return page.actions(); }

    @Override String prefix() { return ""; }

    @Override
    void listen(KubeJSContext cx, String action, Consumer<PageAction> handler) {
        handlers.values().removeIf(old -> old.reload != cx.kjsFactory); // 読み直す前のスクリプトの受け手を残さない
        handlers.put(action, new Handler(cx.kjsFactory, new ScriptCall(cx, "page.on('" + action + "')", false), handler));
    }

    /** ページの操作を、スクリプトの受け手へ渡す。 */
    void act(OwnPage.Action action) {
        Handler handler = handlers.get(action.name());
        if (handler != null) handler.call.run(() -> handler.function.accept(event(action)));
    }

    PageAction event(OwnPage.Action action) {
        return new PageAction(this, Minecraft.getInstance().player, action.name(), action.value(), action.element(), action.event());
    }

    @Info("Shows the page as a screen.")
    public ClientScriptPage open() {
        page.openScreen();
        return this;
    }

    @Info("Shows the page as a HUD. page.hide() takes it away.")
    public ClientScriptPage hud() { return hud(HudOptions.DEFAULT); }

    @Info("Shows the page as a HUD in front of the open screen with {front: true}, and for some seconds with {seconds: 10}.")
    public ClientScriptPage hud(KubeJSContext cx, Map<String, Object> options) { return hud(ScriptCall.checked(cx, () -> ScriptOptions.hud(options))); }

    ClientScriptPage hud(HudOptions options) {
        page.openHud(options);
        return this;
    }

    @Info("Takes the page away. A page made with EnderFrame.page stays and can be shown again, any other page is closed.")
    public ClientScriptPage hide() {
        page.hide();
        return this;
    }

    @Override
    public ClientScriptPage html(String html) {
        if (isClosed()) return this;
        name = id;
        page.show(html);
        return this;
    }

    @Override public void close() { page.close(); }
}
