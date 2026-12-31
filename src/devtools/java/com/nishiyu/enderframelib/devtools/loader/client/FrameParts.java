package com.nishiyu.enderframelib.devtools.loader.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * HUD の層と画面を描く、始まりと終わり（EF13-16）。Minecraft は、この 2 つに処理の名前を付けていない。聞いている間だけバスに載るので、{@link #stop} の後は
 * 何も足さない。Minecraft のスレッドだけ。
 */
public final class FrameParts {
    /** 描く処理の始まりと終わり。 */
    public interface Listener {
        void starts(String name);

        void ends();

        /** HUD の層を描いた（描かなかった層は来ない）。 */
        void layer(String name);
    }

    private final IEventBus bus = NeoForge.EVENT_BUS;
    private final List<Consumer<?>> listening = new ArrayList<>();

    /** {@code to} に知らせる。もう聞いていれば何もしない。 */
    public void listen(Listener to) {
        if (!listening.isEmpty()) return;
        EventPriority first = EventPriority.HIGHEST, last = EventPriority.LOWEST;
        // HUD と層は、取り消されると終わりが来ないので、最後に受けて、描くものだけを数える。終わりも最後に受けて、ほかの MOD が続けて描く分を入れる
        on(last, false, RenderGuiEvent.Pre.class, e -> to.starts("hud"));
        on(last, false, RenderGuiEvent.Post.class, e -> to.ends());
        on(last, false, RenderGuiLayerEvent.Pre.class, e -> {
            to.starts(e.getName().toString());
            to.layer(e.getName().toString());
        });
        on(last, false, RenderGuiLayerEvent.Post.class, e -> to.ends());
        // 画面は、取り消されても終わりが来る
        on(first, true, ScreenEvent.Render.Pre.class, e -> to.starts(name(e.getScreen().getClass())));
        on(last, true, ScreenEvent.Render.Post.class, e -> to.ends());
    }

    private <E extends Event> void on(EventPriority when, boolean canceled, Class<E> type, Consumer<E> run) {
        bus.addListener(when, canceled, type, run);
        listening.add(run);
    }

    /** 型の短い名前（名前の無い型なら、外の型の名前から）。 */
    private static String name(Class<?> type) { return type.getSimpleName().isEmpty() ? type.getName().substring(type.getName().lastIndexOf('.') + 1) : type.getSimpleName(); }

    public void stop() {
        listening.forEach(bus::unregister);
        listening.clear();
    }
}
