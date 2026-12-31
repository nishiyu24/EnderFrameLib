package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UiWatcher;
import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventTargetType;
import dev.latvian.mods.kubejs.event.TargetedEventHandler;
import dev.latvian.mods.kubejs.script.ScriptType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * ページの出来事を、スクリプトの {@code EnderFrameEvents} へ渡す。相手はページの名前（{@link UIStateImpl#name}）。聞くスクリプトが無ければ、何も作らない。操作と、ページを
 * 閉じたことは、クライアントのスクリプトも自分のページの分を聞ける。
 */
final class PageEvents implements UiWatcher {

    final EventGroup group = EventGroup.of("EnderFrameEvents");
    private final TargetedEventHandler<String> opened = group.server("opened", () -> PageOpened.class).supportsTarget(EventTargetType.STRING);
    private final TargetedEventHandler<String> closed = group.common("closed", () -> PageClosed.class).supportsTarget(EventTargetType.STRING);
    private final TargetedEventHandler<String> changed = group.server("valueChanged", () -> PageValues.class).supportsTarget(EventTargetType.STRING);
    private final TargetedEventHandler<String> action = group.common("action", () -> PageAction.class).hasResult().supportsTarget(EventTargetType.STRING);

    @Override
    public @Nullable Runnable opened(UIStateImpl page, ServerPlayer player) {
        String name = page.name();
        return opened.hasListeners(name) ? () -> opened.post(new PageOpened(new ServerScriptPage(page), player), name) : null;
    }

    @Override
    public @Nullable Runnable closed(UIStateImpl page, ServerPlayer player) {
        String name = page.name();
        if (!closed.hasListeners(name)) return null;
        PageClosed event = new PageClosed(new ServerScriptPage(page), player, page.snapshot()); // 走るときには、ページの値はもう無い
        return () -> closed.post(ScriptType.SERVER, name, event);
    }

    @Override
    public @Nullable Runnable changed(UIStateImpl page, Set<String> keys) {
        String name = page.name();
        if (!changed.hasListeners(name)) return null;
        PageValues event = new PageValues(new ServerScriptPage(page), List.copyOf(keys));
        return () -> changed.post(event, name);
    }

    @Override
    public boolean allows(UIStateImpl page, ServerPlayer player, String name, CompoundTag payload) {
        if (!action.hasListeners(page.name())) return true;
        PageAction event = PageAction.of(new ServerScriptPage(page), player, name, payload);
        return event == null || !action.post(ScriptType.SERVER, page.name(), event).interruptFalse();
    }

    /** クライアントのスクリプトのページの操作。スクリプトが止めれば偽。 */
    boolean clientAction(PageAction event) {
        String name = event.getPage().getName();
        return !action.hasListeners(name) || !action.post(ScriptType.CLIENT, name, event).interruptFalse();
    }

    /** クライアントのスクリプトのページが、画面からも HUD からも消えた。 */
    void clientClosed(ScriptPage page, @Nullable Player player) {
        if (closed.hasListeners(page.getName())) closed.post(ScriptType.CLIENT, page.getName(), new PageClosed(page, player, page.getValues()));
    }
}
