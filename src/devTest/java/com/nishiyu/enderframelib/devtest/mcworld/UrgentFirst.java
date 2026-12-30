package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** 決まった数のスレッドで仕事をする。待っている中では、急ぐ仕事を先に、同じ急ぎなら頼んだ順に始める。 */
final class UrgentFirst implements AutoCloseable {
    private record Task(Runnable work, boolean urgent, long number) implements Runnable, Comparable<Task> {
        @Override public void run() { work.run(); }

        @Override public int compareTo(Task o) { return urgent != o.urgent ? (urgent ? -1 : 1) : Long.compare(number, o.number); }
    }

    private final AtomicLong numbers = new AtomicLong();
    private final ThreadPoolExecutor threads;

    UrgentFirst(int count, ThreadFactory factory) {
        threads = new ThreadPoolExecutor(count, count, 0, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), factory);
    }

    /** @throws java.util.concurrent.RejectedExecutionException 閉じた後 */
    void execute(Runnable work, boolean urgent) { threads.execute(new Task(work, urgent, numbers.getAndIncrement())); }

    @Override
    public void close() { threads.shutdownNow(); }
}
