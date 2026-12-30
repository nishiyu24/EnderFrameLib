package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UiWatcher;
import dev.latvian.mods.kubejs.event.EventGroup;
import dev.latvian.mods.kubejs.event.EventTargetType;
import dev.latvian.mods.kubejs.event.TargetedEventHandler;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;

/** 頁の出来事を、台本の {@code EnderFrameEvents} へ渡す。相手は頁の名前（{@link UIStateImpl#name}）。聞く台本が無ければ、何も作らない。 */
final class PageEvents implements UiWatcher {

    final EventGroup group = EventGroup.of("EnderFrameEvents");
    private final TargetedEventHandler<String> opened = group.server("opened", () -> PageOpened.class).supportsTarget(EventTargetType.STRING);
    private final TargetedEventHandler<String> closed = group.server("closed", () -> PageClosed.class).supportsTarget(EventTargetType.STRING);
    private final TargetedEventHandler<String> changed = group.server("valueChanged", () -> PageValues.class).supportsTarget(EventTargetType.STRING);
    private final TargetedEventHandler<String> action = group.server("action", () -> PageAction.class).hasResult().supportsTarget(EventTargetType.STRING);

    @Override
    public @Nullable Runnable opened(UIStateImpl page, ServerPlayer player) {
        String name = page.name();
        return opened.hasListeners(name) ? () -> opened.post(new PageOpened(new ScriptPage(page), player), name) : null;
    }

    @Override
    public @Nullable Runnable closed(UIStateImpl page, ServerPlayer player) {
        String name = page.name();
        if (!closed.hasListeners(name)) return null;
        PageClosed event = new PageClosed(new ScriptPage(page), player, page.snapshot()); // 走るときには、頁の値はもう無い
        return () -> closed.post(event, name);
    }

    @Override
    public @Nullable Runnable changed(UIStateImpl page, Set<String> keys) {
        String name = page.name();
        if (!changed.hasListeners(name)) return null;
        PageValues event = new PageValues(new ScriptPage(page), List.copyOf(keys));
        return () -> changed.post(event, name);
    }

    @Override
    public boolean allows(UIStateImpl page, ServerPlayer player, String name, CompoundTag payload) {
        if (!action.hasListeners(page.name())) return true;
        PageAction event = PageAction.of(new ScriptPage(page), player, name, payload);
        return event == null || !action.post(event, page.name()).interruptFalse();
    }
}
