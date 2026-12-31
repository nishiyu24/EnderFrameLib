package com.nishiyu.enderframelib.client;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 全てのセッションの論理の仕事を動かすワーカー（名前 {@code enderframe-logic-N} のデーモン。EF3-10）。手前の列（開いている画面・HUD・照準の
 * 当たった画面）を先に取り、奥の列（ほかのワールドの面）は決めた数までしか同時に動かさない。だから奥のページがどれだけ重くても、手前のために
 * 1 本は空いている。奥の列も、いつでも 1 本は使える。
 *
 * <p>以前は 2 本のワーカーが来た順に取り、列が空になるまで手放さなかった。重いページは動かしている間に次のフレームの頼みが入って列が空に
 * ならないので、2 枚あると、ほかのページの仕事が 1 つも動かなかった。</p>
 */
final class LogicWorkers implements Executor {
    /** 1 つの列を続けて動かす時間。過ぎたら、次の仕事の前に並び直す（1 つの仕事の途中では止めない）。 */
    static final long SLICE_NANOS = 4_000_000;

    /** ワーカーに渡す仕事の列。ほかの実行器の上では、{@link #run} が列の終わりまで動かす。 */
    interface Turn extends Runnable {
        /** 手前の列か（取るたびに聞く）。 */
        boolean front();

        /** {@code nanos} を過ぎるまで動かす。まだ仕事が残っていれば true（並び直す）。 */
        boolean runFor(long nanos);
    }

    private final Executor threads;
    /** 奥の列を同時に動かす数の上限。 */
    private final int most;
    /** 待っている列（来た順）。 */
    private final ArrayDeque<Turn> waiting = new ArrayDeque<>();
    /** 今動かしている奥の列の数。 */
    private int behind;

    /** @param behind 奥の列を同時に動かす数の上限。スレッドはこれより 1 本多い */
    LogicWorkers(int behind) {
        most = behind;
        AtomicInteger made = new AtomicInteger();
        threads = Executors.newFixedThreadPool(behind + 1, r -> {
            Thread t = new Thread(r, "enderframe-logic-" + made.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    /** {@code turn} を並べる（{@link Turn} だけ）。 */
    @Override
    public void execute(Runnable turn) {
        synchronized (this) {
            waiting.add((Turn) turn);
        }
        threads.execute(this::work);
    }

    /** 動かせる列が無くなるまで動かす。上限で取れなかった奥の列は、今動いている奥の列を終えたワーカーが取る。 */
    private void work() {
        while (true) {
            Picked next;
            synchronized (this) {
                next = next();
                if (next == null) return;
                waiting.remove(next.turn);
                if (!next.front) behind++;
            }
            boolean more = false;
            try {
                more = next.turn.runFor(SLICE_NANOS);
            } finally {
                synchronized (this) {
                    if (!next.front) behind--;
                    if (more) waiting.add(next.turn);
                }
            }
        }
    }

    /** 取った列と、取ったときに手前だったか（動かしている間に変わっても、数えた側から引く）。 */
    private record Picked(Turn turn, boolean front) {}

    /** 次に動かす列（無ければ null）。奥の列が 1 つも動いていなければ、手前より先に取る（手前だけで塞がらない）。 */
    private Picked next() {
        Turn front = null, back = null;
        for (Iterator<Turn> i = waiting.iterator(); i.hasNext() && (front == null || back == null); ) {
            Turn t = i.next();
            if (t.front()) front = front == null ? t : front;
            else back = back == null ? t : back;
        }
        if (back != null && (behind == 0 || front == null && behind < most)) return new Picked(back, false);
        return front != null ? new Picked(front, true) : null;
    }
}
