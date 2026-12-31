package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.ref.WeakReference;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.IEventBus;
import org.junit.jupiter.api.Test;

class ListeningTest {
    public static final class Ping extends Event {}

    private static final class World {
        int heard;
        final byte[] heavy = new byte[1 << 20];
        void hear(Ping p) { heard++; }
    }

    /** 閉じた後、次の催しが来なくても、聞いていた物（コピーしたワールド）を放す。 */
    @Test
    void closingLetsGoOfTheWorldAtOnce() throws InterruptedException {
        IEventBus bus = BusBuilder.builder().build();
        WeakReference<World> world = hearOnceAndClose(bus);
        for (int i = 0; i < 50 && world.get() != null; i++) {
            System.gc();
            Thread.sleep(20);
        }
        assertNull(world.get());
    }

    private static WeakReference<World> hearOnceAndClose(IEventBus bus) {
        World w = new World();
        Listening<Ping> l = new Listening<>(bus, Ping.class, w::hear);
        bus.post(new Ping());
        l.close();
        assertEquals(1, w.heard);
        return new WeakReference<>(w);
    }
}
