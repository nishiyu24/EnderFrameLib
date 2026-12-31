package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** ページの出来事を {@link UiWatcher} へ伝える。見る側が居なければ、何もしない。 */
public final class UiWatchers {

    /** 見る側（ゲームの間続く）と、その tick の終わりに走らせるもの。 */
    private record Watch(UiWatcher watcher, List<Runnable> later) {}

    private static final List<Watch> ALL = new CopyOnWriteArrayList<>();

    private UiWatchers() {}

    public static void add(UiWatcher watcher) { ALL.add(new Watch(watcher, new ArrayList<>())); }

    public static void remove(UiWatcher watcher) { ALL.removeIf(watch -> watch.watcher == watcher); }

    static void opened(UIStateImpl page, ServerPlayer player) { tell(watcher -> watcher.opened(page, player)); }

    static void closed(UIStateImpl page, ServerPlayer player) { tell(watcher -> watcher.closed(page, player)); }

    static void changed(UIStateImpl page, Set<String> keys) { tell(watcher -> watcher.changed(page, keys)); }

    private static void tell(Function<UiWatcher, @Nullable Runnable> event) {
        for (Watch watch : ALL) {
            Runnable then = event.apply(watch.watcher);
            if (then != null) synchronized (watch.later) { watch.later.add(then); }
        }
    }

    /** 操作を受け手に渡してよいか。見る側の 1 つでも断れば渡さない。 */
    public static boolean allow(UIStateImpl page, ServerPlayer player, String action, CompoundTag payload) {
        boolean allowed = true;
        for (Watch watch : ALL) allowed &= watch.watcher.allows(page, player, action, payload);
        return allowed;
    }

    /** tick の終わり。走らせたものが起こした出来事は、次の tick に回す（互いに値を変え合っても、tick は終わる）。 */
    static void tickEnded() {
        for (Watch watch : ALL) {
            List<Runnable> now;
            synchronized (watch.later) {
                if (watch.later.isEmpty()) continue;
                now = List.copyOf(watch.later);
                watch.later.clear();
            }
            for (Runnable then : now) {
                try {
                    then.run();
                } catch (RuntimeException e) { // 1 つの失敗で、残りとサーバーの tick を止めない
                    EnderFrameLib.LOGGER.error("[EnderFrameLib] a listener for the pages failed", e);
                }
            }
        }
    }

    /** サーバーの停止: まだ走らせていないものを捨てる（前のワールドの人とページを、次のワールドへ持ち越さない）。 */
    static void forget() {
        for (Watch watch : ALL) synchronized (watch.later) { watch.later.clear(); }
    }
}
