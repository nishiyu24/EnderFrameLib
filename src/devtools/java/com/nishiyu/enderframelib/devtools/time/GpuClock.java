package com.nishiyu.enderframelib.devtools.time;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.ARBTimerQuery;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL15;

/**
 * ページを描く前と後に、GPU の時刻の印を置き、掛かった時間を後で読む（EF13-5）。GPU は遅れて描くので、答えは次に聞いたときに出る。描いている間は待たない。
 * ページは OpenGL でだけ描く。描画のスレッドだけで使う。
 */
final class GpuClock {
    /** GPU がまだ描いていない回の上限。これより遅れていれば、その回は測らない。 */
    private static final int MOST = 16;

    /** 印 2 つ。 */
    private record Pair(int from, int until) {}

    private final Deque<Pair> waiting = new ArrayDeque<>();
    private final List<Pair> free = new ArrayList<>();
    private @Nullable Pair open;
    private int count;
    private double ms;

    /** 測れる所でなければ null（試験と、時刻の印を置けない GPU）。 */
    static @Nullable GpuClock here() { return Minecraft.getInstance() != null && GL.getCapabilities().GL_ARB_timer_query ? new GpuClock() : null; }

    /** これから描く。前の回が何も描かなかったなら、その印を使い回す。 */
    void starts() {
        if (open == null) {
            if (waiting.size() >= MOST) return;
            open = free.isEmpty() ? new Pair(GL15.glGenQueries(), GL15.glGenQueries()) : free.removeLast();
        }
        ARBTimerQuery.glQueryCounter(open.from, ARBTimerQuery.GL_TIMESTAMP);
    }

    /** 描き終えた。 */
    void ended() {
        if (open == null) return;
        ARBTimerQuery.glQueryCounter(open.until, ARBTimerQuery.GL_TIMESTAMP);
        waiting.add(open);
        open = null;
        read();
    }

    private void read() {
        while (!waiting.isEmpty() && GL15.glGetQueryObjecti(waiting.peek().until, GL15.GL_QUERY_RESULT_AVAILABLE) != 0) {
            Pair done = waiting.poll();
            long took = ARBTimerQuery.glGetQueryObjecti64(done.until, GL15.GL_QUERY_RESULT) - ARBTimerQuery.glGetQueryObjecti64(done.from, GL15.GL_QUERY_RESULT);
            free.add(done);
            if (took <= 0) continue;
            count++;
            ms += took / 1e6;
        }
    }

    /** 前に聞いてから答えの出た分。 */
    PageTimes.Gpu take() {
        read();
        PageTimes.Gpu told = new PageTimes.Gpu(count, count == 0 ? 0 : ms / count);
        count = 0;
        ms = 0;
        return told;
    }

    /** 印を GPU に返す。 */
    void close() {
        if (open != null) free.add(open);
        free.addAll(waiting);
        open = null;
        waiting.clear();
        for (Pair each : free) {
            GL15.glDeleteQueries(each.from);
            GL15.glDeleteQueries(each.until);
        }
        free.clear();
    }
}
