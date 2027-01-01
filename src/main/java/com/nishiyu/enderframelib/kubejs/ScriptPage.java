package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.resource.ControlValues;
import com.nishiyu.enderframelib.resource.EntityPoses;
import com.nishiyu.enderframelib.server.state.UiIds;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.typings.Info;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/** スクリプトから見た 1 つのページ。サーバーのスクリプトのページ（{@link ServerScriptPage}）と、クライアントのスクリプトのページ（{@link ClientScriptPage}）で、同じ書き方にする。 */
public abstract class ScriptPage {
    private static final Set<String> ENTITY_KEYS = Set.of("yaw", "pitch", "scale", "still");

    ScriptPage() {}

    @Info("The name of the page, such as 'mypack:shop'. A page made from HTML has its id here.")
    public abstract String getName();

    @Info("The id of this page. EnderFrame.find(id) gives the page back.")
    public abstract String getId();

    @Info("Whether the page is gone. Everything else does nothing then. On the server it is also true when the page could not be shown, because the player does not have EnderFrameLib.")
    public abstract boolean isClosed();

    // ------------------------------------------------------------------ 値

    @Info("Sets a value of the page: {{key}} in the HTML. Text, numbers, true and false, items, lists and objects of these. null removes it.")
    public ScriptPage set(KubeJSContext cx, String key, @Nullable Object value) {
        Object plain = ScriptCall.checked(cx, () -> ScriptValues.plain(key, value));
        if (!isClosed()) store(key, plain);
        return this;
    }

    @Info("Sets several values: page.set({title: 'Shop', coins: 12}).")
    public ScriptPage set(KubeJSContext cx, Map<String, Object> values) {
        values.forEach((key, value) -> set(cx, key, value));
        return this;
    }

    abstract void store(String key, @Nullable Object value);

    @Info("Sets how the creature in <mc-entity id=\"guard\"> stands: page.entity('guard', {yaw: 30, pitch: 15, scale: 1.2, still: true}). yaw is where it looks: 0 at the viewer, 90 to the right. With yaw it does not turn; with still nothing of it moves. page.entity('guard', null) lets it turn again.")
    public ScriptPage entity(KubeJSContext cx, String id, @Nullable Map<String, Object> options) {
        EntityPose pose = options == null ? null : ScriptCall.checked(cx, () -> pose(new ScriptOptions("an entity", ENTITY_KEYS, options)));
        String key = ScriptCall.checked(cx, () -> EntityPoses.key(id));
        if (!isClosed()) store(key, EntityPoses.text(pose));
        return this;
    }

    private static EntityPose pose(ScriptOptions given) {
        EntityPose pose = given.has("yaw") ? EntityPose.facing(given.number("yaw", 0)) : EntityPose.TURNING;
        pose = pose.withPitch(given.number("pitch", pose.pitchDegrees())).withScale(given.number("scale", pose.scale()));
        return given.flag("still", false) ? pose.asStill() : pose;
    }

    // ------------------------------------------------------------------ 部品（EF15-1）

    @Info("Lets the player move elements like windows, by their title: page.window('#bag', '.title'). With the mouse, or with the arrow keys when the title has the focus. page.window('#bag', null) stops it.")
    public ScriptPage window(KubeJSContext cx, String windows, @Nullable String handle) { return control(cx, PageControl.Kind.WINDOW, windows, handle); }

    @Info("Opens a menu with a right click or the menu key: page.menu('.row', '.row-menu'). Write <menu class=\"row-menu\" popover> with buttons, in each row or once around them. page.menu('.row', null) stops it.")
    public ScriptPage menu(KubeJSContext cx, String elements, @Nullable String menu) { return control(cx, PageControl.Kind.MENU, elements, menu); }

    @Info("Shows a tooltip made of HTML: page.tooltip('#heart', '#heart-tip'). Write popover=\"manual\" on the tooltip. For plain text the title attribute is enough. page.tooltip('#heart', null) stops it.")
    public ScriptPage tooltip(KubeJSContext cx, String elements, @Nullable String tooltip) { return control(cx, PageControl.Kind.TOOLTIP, elements, tooltip); }

    @Info("Lets <input type=\"color\"> fields open a colour picker: page.colorPicker('#tint').")
    public ScriptPage colorPicker(KubeJSContext cx, String fields) { return control(cx, PageControl.Kind.COLOR_PICKER, fields, ""); }

    /** @param part 相手の要素（null なら外す） */
    private ScriptPage control(KubeJSContext cx, PageControl.Kind kind, String elements, @Nullable String part) {
        PageControl control = ScriptCall.checked(cx, () -> new PageControl(kind, elements, part == null ? "*" : part));
        if (!isClosed()) store(ControlValues.key(control), part == null ? null : ControlValues.text(control));
        return this;
    }

    @Info("The value of this key, or null.")
    public @Nullable Object get(String key) { return getValues().get(key); }

    @Info("All values of the page.")
    public abstract Map<String, Object> getValues();

    // ------------------------------------------------------------------ 操作

    @Info("Runs the function when a player uses this action of the page: page.on('buy', event => { let count = event.integer(1, 64) }). In a server script that is onclick=\"server:buy\", in a client script onclick=\"buy\". One function for each action; a later one replaces it.")
    public ScriptPage on(KubeJSContext cx, String action, Consumer<PageAction> handler) {
        ScriptCall.checked(cx, () -> {
            if (UiIds.isValidAction(action)) return action;
            throw new IllegalArgumentException("'" + action + "' cannot be the name of an action. Use letters, digits and _ . / -");
        });
        if (isClosed()) return this;
        Set<String> declared = actions();
        if (!declared.isEmpty() && !declared.contains(action)) {
            ScriptCall.warn(cx, "The page '" + getName() + "' has no onclick=\"" + prefix() + action + "\". Its actions are: " + String.join(", ", new TreeSet<>(declared)));
        }
        listen(cx, action, handler);
        return this;
    }

    /** ページに書いてある操作の名前（分からなければ空）と、その前に書くもの。 */
    abstract Set<String> actions();

    abstract String prefix();

    abstract void listen(KubeJSContext cx, String action, Consumer<PageAction> handler);

    // ------------------------------------------------------------------ 見せる

    @Info("Replaces the HTML of the page. The values stay.")
    public abstract ScriptPage html(String html);

    @Info("Closes the page everywhere and forgets its values.")
    public abstract void close();

    @Override
    public final String toString() { return "EnderFramePage[" + getId() + "]"; }
}
