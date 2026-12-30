package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.server.state.UiWatchers;
import dev.latvian.mods.kubejs.event.EventGroupRegistry;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.BindingRegistry;

/** KubeJS への登録（{@code kubejs.plugins.txt} が指し、KubeJS が 1 つだけ作る）。 */
public final class EnderFrameKubePlugin implements KubeJSPlugin {

    private final PageEvents events = new PageEvents();

    @Override
    public void init() { UiWatchers.add(events); }

    @Override
    public void registerEvents(EventGroupRegistry registry) { registry.register(events.group); }

    @Override
    public void registerBindings(BindingRegistry bindings) {
        if (bindings.type().isServer()) bindings.add("EnderFrame", new ScriptPages());
    }
}
