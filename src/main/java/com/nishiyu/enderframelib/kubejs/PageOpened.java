package com.nishiyu.enderframelib.kubejs;

import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.server.level.ServerPlayer;

/** {@code EnderFrameEvents.opened}。 */
public final class PageOpened implements KubeEvent {
    private final ScriptPage page;
    private final ServerPlayer player;

    PageOpened(ScriptPage page, ServerPlayer player) {
        this.page = page;
        this.player = player;
    }

    @Info("The page. Values set here are shown to everyone who sees this page.")
    public ScriptPage getPage() { return page; }

    @Info("The player who sees the page now.")
    public ServerPlayer getPlayer() { return player; }
}
