package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.Util;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * GameTest のサーバーの刻みを、別のスレッドの仕事とそろえる: 前の刻みが頼んだ仕事（地形・光・塊と物の読み込み・ワールドのコピー）が終わるまで、次の刻みを始めない。
 *
 * <p>GameTest のサーバーは刻みの間に休まないので、そのままでは「5 刻み後」が 1 ms のことも 1 秒のこともあり、何刻み目に何が届くかが機械の速さで変わる。届くまで待つ
 * 試験も、待てる長さを刻みで数えるので同じ。そろえると、何刻み目に何ができているかは毎回同じになり、試験は刻みの数だけで書ける。仕事の途中を見る試験は、
 * 速さに頼らず、途中で止めて作る（{@link Copying#turns}）。</p>
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class TestTicks {
    /** これより長くかかる仕事は、止まっていると見なす（ns）。 */
    private static final long LIMIT = 30_000_000_000L;

    private TestTicks() {}

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onTick(ServerTickEvent.Pre e) {
        if (!(e.getServer() instanceof GameTestServer server)) return;
        long until = System.nanoTime() + LIMIT;
        String[] left = {null};
        server.managedBlock(() -> (left[0] = unfinished(server)) == null || System.nanoTime() > until);
        if (left[0] != null) throw new IllegalStateException("a tick cannot start, because the work of the last one does not end: " + left[0]);
    }

    /** まだ終わっていない仕事（無ければ null）。サーバーのスレッドに戻って来た続きは、ここで済ませる。 */
    @Nullable
    static String unfinished(MinecraftServer server) {
        // 裏の仕事は、終わる前に続きを頼む。空いているのを見た後に続きが 1 つも無ければ、もう何も動いていない
        if (Errands.left() > (Copying.held() ? 1 : 0)) return "files: " + Errands.left();
        if (Util.backgroundExecutor() instanceof ForkJoinPool pool && !pool.isQuiescent()) return "background: " + pool;
        InnerLevel inner = InnerWorld.level();
        List<ServerLevel> all = new ArrayList<>();
        server.getAllLevels().forEach(all::add);
        boolean more = false;
        for (ServerLevel l : all) more |= l.getChunkSource().pollTask();
        if (inner != null) {
            more |= inner.owner().work(System.nanoTime());
            Terrain.THREE.forEach(stem -> all.add(inner.owner().levels().get(Registries.levelStemToLevel(stem))));
        }
        if (more || server.getPendingTasksCount() > 0) return "tasks of the server";
        for (ServerLevel l : all) {
            String at = ServerParts.loading(l);
            if (at != null) return l.dimension().location() + ": " + at;
        }
        return null;
    }

    /** 裏のスレッドを全て、{@code ms} の間止める。地形が遅れて届く機械を、どの機械でも作る。 */
    static void stall(long ms) {
        long until = System.nanoTime() + ms * 1_000_000;
        for (int i = 0; i < Runtime.getRuntime().availableProcessors(); i++) Util.backgroundExecutor().execute(() -> { while (System.nanoTime() < until) LockSupport.parkNanos(1_000_000); });
    }
}
