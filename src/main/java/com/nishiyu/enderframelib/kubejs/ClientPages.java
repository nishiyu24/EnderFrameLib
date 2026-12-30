package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.client.ItemSpecs;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.resource.McResourceText;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * クライアントの台本の {@code EnderFrame}（EF12-4）。手元の頁を、サーバーを通さずに出す。ゲームに 1 つで、台本を読み直しても、開いている頁を覚えて
 * いる。使い方は docs/kubejs.html。
 */
public final class ClientPages {
    private static final String DEFAULT_HUD = "main";

    private final PageEvents events;
    private final Map<String, ClientScriptPage> pages = new HashMap<>();
    /** これまでに作った頁の数（同じ ID の頁を作り直しても、セッションの名前が重ならないように）。 */
    private int made;

    ClientPages(PageEvents events) { this.events = events; }

    @Info("Opens a page as a screen: EnderFrame.open('mypack:journal').set('entries', 12). The page is 'mypack:journal' (the file kubejs/assets/mypack/enderframe_ui/journal.html), '<p>some HTML</p>' or {page: 'mypack:journal', width: 300, height: 200, id: 'journal'}. The server is not involved.")
    public ClientScriptPage open(KubeJSContext cx, Object page) {
        PageRef ref = ref(cx, page);
        return at(ref, ref.id() != null ? ref.id() : "screen/" + (ref.name() != null ? ref.name() : "html"), ref.id() == null).open();
    }

    @Info("Shows a page as the HUD. It replaces the one that was shown.")
    public ClientScriptPage hud(KubeJSContext cx, Object page) { return hud(cx, page, DEFAULT_HUD); }

    @Info("Shows a page as a HUD with a name, so that there can be several: EnderFrame.hud('mypack:compass', 'compass'). EnderFrame.find('compass') gives the page back.")
    public ClientScriptPage hud(KubeJSContext cx, Object page, String name) {
        PageRef ref = ref(cx, page);
        return at(ref, ref.id() != null ? ref.id() : ScriptCall.checked(cx, () -> PageRef.id(name)), ref.id() == null).hud();
    }

    @Info("Takes the HUD away.")
    public void clearHud(KubeJSContext cx) { clearHud(cx, DEFAULT_HUD); }

    @Info("Takes the HUD with this name away.")
    public void clearHud(KubeJSContext cx, String name) {
        ClientScriptPage hud = find(ScriptCall.checked(cx, () -> PageRef.id(name)));
        if (hud != null) hud.close();
    }

    @Info("A page that keeps its values while it is not shown: const journal = EnderFrame.page('mypack:journal', 'journal'), then journal.open(), journal.hud() and journal.hide(). It stays until page.close().")
    public ClientScriptPage page(KubeJSContext cx, Object page, String id) {
        ClientScriptPage shown = at(ref(cx, page), ScriptCall.checked(cx, () -> PageRef.id(id)), false);
        shown.keep();
        return shown;
    }

    @Info("The page with this id, or null.")
    public @Nullable ClientScriptPage find(String id) {
        pages.values().removeIf(ScriptPage::isClosed);
        return pages.get(id);
    }

    @Info("An item as text for the HTML: <img src=\"item:{{icon}}\">, with its count, name, enchantments and so on. Values of a page can also be items themselves.")
    public String item(ItemStack stack) { return ItemSpecs.text(stack); }

    // ------------------------------------------------------------------

    /** ID {@code id} の頁に {@code ref} を映す。{@code fresh} なら、前の頁の値と操作を引き継がない。 */
    private ClientScriptPage at(PageRef ref, String id, boolean fresh) {
        ClientScriptPage page = find(id);
        if (page != null && fresh) page.close();
        if (page == null || fresh) {
            OwnPage made = new OwnPage("client_script/" + id + "/" + ++this.made);
            ClientScriptPage next = page = new ClientScriptPage(id, made);
            made.listener(new OwnPage.Listener() {
                @Override
                public void action(OwnPage.Action action) {
                    if (events.clientAction(next.event(action))) next.act(action);
                }

                @Override
                public void gone() { events.clientClosed(next, Minecraft.getInstance().player); }
            });
            pages.put(id, page);
        }
        return page.show(ref);
    }

    private static PageRef ref(KubeJSContext cx, @Nullable Object written) {
        return ScriptCall.checked(cx, () -> {
            PageRef ref = PageRef.parse(written);
            if (!Minecraft.getInstance().isGameLoadFinished()) {
                throw new IllegalStateException("the game is still starting, so there are no pages yet. Open pages in an event, such as KeyBindEvents.pressed or ClientEvents.loggedIn");
            }
            if (ref.name() != null && ClientTemplateManager.getTemplate(ref.name().toString()) == null) {
                String known = String.join(", ", names(ref.name().getNamespace()));
                throw new IllegalArgumentException("there is no page '" + ref.name() + "' in the client. Pages of a client script are files like kubejs/assets/" + ref.name().getNamespace()
                        + "/enderframe_ui/" + ref.name().getPath() + ".html" + (known.isEmpty() ? "" : ". There are: " + known));
            }
            return ref;
        });
    }

    /** 名前空間 {@code namespace} にある頁（資源パックと、ゲームのフォルダー）。 */
    private static Set<String> names(String namespace) {
        String folder = "enderframe_ui/", ending = ".html";
        Set<String> names = new TreeSet<>();
        Minecraft.getInstance().getResourceManager().listResources("enderframe_ui", file -> file.getNamespace().equals(namespace) && file.getPath().endsWith(ending)).keySet()
                .forEach(file -> names.add(namespace + ":" + file.getPath().substring(folder.length(), file.getPath().length() - ending.length())));
        McResourceText.folder().pages().stream().filter(page -> page.getNamespace().equals(namespace)).forEach(page -> names.add(page.toString()));
        return names;
    }
}
