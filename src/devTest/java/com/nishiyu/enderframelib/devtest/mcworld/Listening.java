package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.function.Consumer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;

/** 閉じるまでの間だけ催しを聞く。バスは、外した受け手の配列を同じ催しが次に来るまで持ち続けるので、閉じるときに行き先からも手を離す。 */
final class Listening<E extends Event> implements Consumer<E>, AutoCloseable {
    private final IEventBus bus;
    private volatile Consumer<E> to;

    Listening(IEventBus bus, Class<E> type, Consumer<E> to) {
        this.bus = bus;
        this.to = to;
        bus.addListener(EventPriority.NORMAL, false, type, this);
    }

    @Override
    public void accept(E event) {
        Consumer<E> now = to;
        if (now != null) now.accept(event);
    }

    @Override
    public void close() {
        bus.unregister(this);
        to = null;
    }
}
