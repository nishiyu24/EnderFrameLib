package com.nishiyu.enderframelib.kubejs;

import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.kubejs.typings.Info;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** {@code EnderFrameEvents.valueChanged}。 */
public final class PageValues implements KubeEvent {
    private final ScriptPage page;
    private final List<String> keys;

    PageValues(ScriptPage page, List<String> keys) {
        this.page = page;
        this.keys = keys;
    }

    @Info("The page.")
    public ScriptPage getPage() { return page; }

    @Info("The keys whose values changed since the last tick.")
    public List<String> getKeys() { return keys; }

    @Info("Whether the value of this key changed.")
    public boolean has(String key) { return keys.contains(key); }

    @Info("The new value of this key, or null when it was removed.")
    public @Nullable Object get(String key) { return page.get(key); }
}
