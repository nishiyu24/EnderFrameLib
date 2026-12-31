package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.server.state.UiWatchers;
import dev.latvian.mods.kubejs.event.EventGroupRegistry;
import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.registry.BuilderTypeRegistry;
import dev.latvian.mods.kubejs.script.BindingRegistry;
import net.minecraft.core.registries.Registries;
import org.jetbrains.annotations.Nullable;

/** KubeJS への登録（{@code kubejs.plugins.txt} が指し、KubeJS が 1 つだけ作る）。 */
public final class EnderFrameKubePlugin implements KubeJSPlugin {

    private final PageEvents events = new PageEvents();
    /** クライアントのスクリプトの {@code EnderFrame}（{@link ClientPages}。専用サーバーでは読み込めないので、型を書かない）。 */
    private @Nullable Object client;

    @Override
    public void init() { UiWatchers.add(events); }

    @Override
    public void registerEvents(EventGroupRegistry registry) { registry.register(events.group); }

    @Override
    public void registerBuilderTypes(BuilderTypeRegistry registry) {
        registry.of(Registries.BLOCK, blocks -> blocks.add(ScreenBlockBuilder.TYPE, ScreenBlockBuilder.class, ScreenBlockBuilder::new));
    }

    @Override
    public void registerBindings(BindingRegistry bindings) {
        if (bindings.type().isServer()) bindings.add("EnderFrame", new ServerPages());
        if (bindings.type().isClient()) bindings.add("EnderFrame", client != null ? client : (client = new ClientPages(events)));
    }
}
