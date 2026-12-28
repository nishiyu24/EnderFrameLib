package com.nishiyu.enderframelib.devtest.compat;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** スレッドの種類ごとの、数と CPU の時間（EF3-9）。使われないスレッドは途中で消えるので、くり返し見て、消えた分も数える。 */
final class ThreadUse {
    /** エンジンの作業スレッドと、論理のワーカー。 */
    static final String PAINTERS = "bulix-worker-", LOGIC = "enderframe-logic-";
    private static final ThreadMXBean BEAN = ManagementFactory.getThreadMXBean();

    private record Seen(String name, long nanos) {}

    private static final Map<Long, Seen> SEEN = new ConcurrentHashMap<>();

    private ThreadUse() {}

    /** これから終わりまで、1 秒ごとに見る。 */
    static void watch() {
        Thread.ofPlatform().daemon().name("compat-threads").start(() -> {
            while (true) {
                look();
                CompatCheck.sleep(1000);
            }
        });
    }

    private static void look() {
        for (ThreadInfo info : BEAN.getThreadInfo(BEAN.getAllThreadIds())) {
            if (info == null) continue;
            long nanos = BEAN.getThreadCpuTime(info.getThreadId());
            if (nanos >= 0) SEEN.put(info.getThreadId(), new Seen(info.getThreadName(), nanos));
        }
    }

    /** 名前が {@code prefix} で始まるスレッドが、これまでに使った CPU の時間。 */
    static long nanos(String prefix) {
        look();
        return SEEN.values().stream().filter(s -> s.name.startsWith(prefix)).mapToLong(Seen::nanos).sum();
    }

    /** 名前が {@code prefix} で始まるスレッドを、これまでに何本見たか。 */
    static long count(String prefix) { return SEEN.values().stream().filter(s -> s.name.startsWith(prefix)).count(); }

    static String report() {
        StringBuilder out = new StringBuilder();
        for (String prefix : new String[] {PAINTERS, LOGIC, "Render thread", "Worker-Main-"}) {
            long nanos = nanos(prefix);
            out.append(String.format(Locale.ROOT, "%s %s %d 本 %.0f ms", out.isEmpty() ? "" : "、", prefix, count(prefix), nanos / 1e6));
        }
        return out.toString();
    }
}
