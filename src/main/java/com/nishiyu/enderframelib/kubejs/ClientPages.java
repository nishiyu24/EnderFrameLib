package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.client.ItemSpecs;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PackPages;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * クライアントのスクリプトの {@code EnderFrame}（EF12-4）。手元のページを、サーバーを通さずに出す。ゲームに 1 つで、スクリプトを読み直しても、開いているページを覚えて
 * いる。使い方は docs/kubejs.html。
 */
public final class ClientPages {
    private static final String DEFAULT_HUD = "main", NOTICE = "notice";

    private final PageEvents events;
    private final Map<String, ClientScriptPage> pages = new HashMap<>();
    /** これまでに作ったページの数（同じ ID のページを作り直しても、セッションの名前が重ならないように）。 */
    private int made;

    ClientPages(PageEvents events) { this.events = events; }

    @Info("Opens a page as a screen: EnderFrame.open('mypack:journal').set('entries', 12). The page is 'mypack:journal' (the file kubejs/assets/mypack/enderframe_ui/journal.html), '<p>some HTML</p>' or {page: 'mypack:journal', width: 300, height: 200, id: 'journal'}. With zoom: true the player can zoom it with Ctrl and the wheel. The server is not involved.")
    public ClientScriptPage open(KubeJSContext cx, Object page) {
        PageRef ref = ref(cx, page);
        return at(ref, ref.id() != null ? ref.id() : "screen/" + (ref.name() != null ? ref.name() : "html"), ref.id() == null).open();
    }

    @Info("Shows a page as the HUD. It replaces the one that was shown.")
    public ClientScriptPage hud(KubeJSContext cx, Object page) { return hud(cx, page, DEFAULT_HUD); }

    @Info("Shows a page as a HUD with a name, so that there can be several: EnderFrame.hud('mypack:compass', 'compass'). EnderFrame.find('compass') gives the page back.")
    public ClientScriptPage hud(KubeJSContext cx, Object page, String name) { return hud(cx, page, name, Map.of()); }

    @Info("Shows a page as a HUD in front of the open screen: EnderFrame.hud('mypack:compass', 'compass', {front: true}). With seconds it goes away by itself: {front: true, seconds: 10}. It never takes the mouse.")
    public ClientScriptPage hud(KubeJSContext cx, Object page, String name, Map<String, Object> options) {
        PageRef ref = ref(cx, page);
        HudOptions how = ScriptCall.checked(cx, () -> ScriptOptions.hud(options));
        return at(ref, ref.id() != null ? ref.id() : ScriptCall.checked(cx, () -> PageRef.id(name)), ref.id() == null).hud(how);
    }

    @Info("Shows a page for some seconds, also in front of the open screen: EnderFrame.notice('<p>Saved</p>', 4). It replaces the last notice. Use hud with a name and seconds to show several at a time.")
    public ClientScriptPage notice(KubeJSContext cx, Object page, double seconds) {
        return hud(cx, page, NOTICE, Map.of("front", true, "seconds", ScriptCall.checked(cx, () -> HudOptions.notice(seconds)).seconds()));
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

    @Info("A recipe for a page: const recipe = EnderFrame.recipe('minecraft:crafting_table'), then page.set('grid', recipe.grid).set('result', recipe.result). It has id, type, width, height, grid (rows with an item), inputs, shapeless, result, station, time (in ticks) and experience. Answers null when there is no such recipe. In Minecraft 26.1 and later only the server knows the recipes.")
    public @Nullable Map<String, Object> recipe(ResourceLocation id) { return ScriptRecipe.of(Minecraft.getInstance().level, id); }

    @Info("Opens the recipes that make an item in the recipe viewer, such as JEI: EnderFrame.showRecipes('minecraft:furnace'). Text of a page's value works too. Answers false when nothing was opened.")
    public boolean showRecipes(String item) { return EnderFrameClientAPI.get().showRecipes(item); }

    // ------------------------------------------------------------------

    /** ID {@code id} のページに {@code ref} を映す。{@code fresh} なら、前のページの値と操作を引き継がない。 */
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

    /** 名前空間 {@code namespace} にあるページ（資源パックと、ゲームのフォルダー）。 */
    private static Set<String> names(String namespace) {
        Set<String> names = new TreeSet<>(PackPages.of(Minecraft.getInstance().getResourceManager()).keySet());
        names.removeIf(name -> !name.startsWith(namespace + ":"));
        McResourceText.folder().pages().stream().filter(page -> page.getNamespace().equals(namespace)).forEach(page -> names.add(page.toString()));
        return names;
    }
}
