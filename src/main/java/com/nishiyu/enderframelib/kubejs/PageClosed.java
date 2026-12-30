package com.nishiyu.enderframelib.kubejs;

import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.kubejs.typings.Info;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/** {@code EnderFrameEvents.closed}。 */
public final class PageClosed implements KubeEvent {
    private final ScriptPage page;
    private final @Nullable Player player;
    private final Map<String, Object> values;

    PageClosed(ScriptPage page, @Nullable Player player, Map<String, Object> values) {
        this.page = page;
        this.player = player;
        this.values = values;
    }

    @Info("The page. A page that belonged to this player only is closed, a shared one goes on.")
    public ScriptPage getPage() { return page; }

    @Info("The player who does not see the page any more. May have left the game.")
    public @Nullable Player getPlayer() { return player; }

    @Info("The values the page had when the player stopped seeing it.")
    public Map<String, Object> getValues() { return values; }
}
