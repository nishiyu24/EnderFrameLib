package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.client.files.FileChooser;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** クライアントのスクリプトから見た 1 つのページ（EF12-4）。サーバーは関わらない。 */
public final class ClientScriptPage extends ScriptPage {
    private record Handler(Object reload, ScriptCall call, Consumer<PageAction> function) {}

    private static final Set<String> FILE_KEYS = Set.of("title", "extensions", "maxKilobytes");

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

    @Info("Lets the player choose a file of this computer: page.chooseFile({title: 'Import', extensions: ['json']}, file => { page.set('plan', file.text) }). file has name, text and size. The page must be a file, not HTML written in the script. maxKilobytes is the largest size, 8192 when it is not given. Nothing is called when the player chooses none.")
    public ClientScriptPage chooseFile(KubeJSContext cx, Map<String, Object> options, Consumer<PickedFile> receiver) {
        FileChoice choice = ScriptCall.checked(cx, () -> choice(new ScriptOptions("a file", FILE_KEYS, options)));
        ScriptCall call = new ScriptCall(cx, "page.chooseFile", false);
        ScriptCall.checked(cx, () -> {
            if (page.session() == null) throw new IllegalStateException("the page has to be shown before it can ask for a file. Call chooseFile in page.on");
            if (!FileChooser.ask(page.session(), choice, file -> call.run(() -> receiver.accept(new PickedFile(file))))) throw new IllegalStateException(FileChooser.REFUSED);
            return true;
        });
        return this;
    }

    private static FileChoice choice(ScriptOptions given) {
        FileChoice choice = FileChoice.of(given.texts("extensions").toArray(String[]::new));
        if (given.has("title")) choice = choice.withTitle(Component.literal(String.valueOf(given.get("title"))));
        return given.has("maxKilobytes") ? choice.withMostBytes((int) Math.min(Integer.MAX_VALUE, given.number("maxKilobytes", 0) * 1024.0)) : choice;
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
