package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.Util;

/** サーバーの側の、ファイルを読み書きする仕事を別のスレッドでする、ただ 1 つの口。残りを数えるので、{@link TestTicks} が終わりを待てる。 */
final class Errands {
    private static final AtomicInteger LEFT = new AtomicInteger();

    private Errands() {}

    static void run(Runnable task) {
        LEFT.incrementAndGet();
        Util.ioPool().execute(() -> {
            try {
                task.run();
            } finally {
                LEFT.decrementAndGet();
            }
        });
    }

    /** まだ終わっていない仕事の数。 */
    static int left() { return LEFT.get(); }
}
