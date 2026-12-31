package com.nishiyu.enderframelib.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * ページ 1 枚のための仕事が、いつ始まって、いつ終わったか（EF13-5。DevTools の計測のタブと {@code /ef debug} が聞く）。聞く物が無い間は、volatile の読みが
 * 1 回だけで、時計も読まない。どのスレッドからでもよい。時刻は {@link System#nanoTime}。
 *
 * <pre>{@code
 * long from = work.start(WorkPart.JOB);
 * try { … } finally { work.end(WorkPart.JOB, "", from); }
 * }</pre>
 */
public final class WorkTimes {
    /** 替えるときは、作り直して入れ替える。 */
    private volatile List<WorkListener> listeners = List.of();

    public synchronized void listen(WorkListener to) {
        if (listeners.contains(to)) return;
        List<WorkListener> next = new ArrayList<>(listeners);
        next.add(to);
        listeners = List.copyOf(next);
    }

    public synchronized void stop(WorkListener to) { listeners = listeners.stream().filter(each -> each != to).toList(); }

    /** 聞く物があるか。 */
    public boolean on() { return !listeners.isEmpty(); }

    /** 待ち始めの時刻（聞く物が無ければ 0。{@link #end} へ渡す）。 */
    public long now() { return on() ? System.nanoTime() : 0; }

    /** 仕事か、サーバーを待つ時間の始まり（聞く物が無ければ 0。{@link #end} へ渡す）。 */
    public long start(WorkPart part) {
        List<WorkListener> to = listeners;
        if (to.isEmpty()) return 0;
        for (WorkListener each : to) each.starts(part);
        return System.nanoTime();
    }

    /** 仕事か、待つ時間の終わり（{@code from} が 0 なら、測っていない）。 */
    public void end(WorkPart part, String what, long from) { if (from != 0) ended(part, what, from, System.nanoTime()); }

    /** もう終わっている仕事。 */
    void ended(WorkPart part, String what, long from, long until) { for (WorkListener each : listeners) each.ended(part, what, from, until); }

    public <T> T timed(WorkPart part, String what, Supplier<T> job) {
        long from = start(part);
        try {
            return job.get();
        } finally {
            end(part, what, from);
        }
    }

    Runnable timed(WorkPart part, Runnable job) {
        return !on() ? job : () -> timed(part, "", () -> {
            job.run();
            return null;
        });
    }

    /** ページを開くか、初めから読み直すように、{@code at} に頼まれた。 */
    void asked(long at) { for (WorkListener each : listeners) each.asked(at); }

    /** {@link #asked(long)} と同じ（今）。 */
    public void asked() { if (on()) asked(System.nanoTime()); }

    void loaded() {
        if (!on()) return;
        long at = System.nanoTime();
        for (WorkListener each : listeners) each.loaded(at);
    }
}
