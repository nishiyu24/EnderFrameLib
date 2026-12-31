package com.nishiyu.enderframelib.client;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * クライアントのセッションの {@code requestAnimationFrame}・{@code setTimeout}・{@code setInterval} の入口（MOD の API 用）。実体は各セッションの
 * ビューの {@code Window} のタイマーで（エンジンの計画書 §2.5 の M6f-7C。以前は MOD が内部の {@code UiTimers} を描画と tick で回していた）、
 * ビューの時計（ゲームの時刻）で動く。番号は MOD の全セッションで一意で、どのセッションの番号でも {@link #cancel} で取り消せる。生きている登録は
 * セッションが持つ（{@link SessionContext#apiTimers}。セッションを閉じれば共に消える）。
 */
public final class ClientScheduler {

    private ClientScheduler() {}

    enum Kind { FRAME, TIMEOUT, INTERVAL }

    /** 登録 1 つ（窓の番号は論理の側で登録してから入る）。 */
    static final class Entry {
        final Kind kind;
        volatile int windowId;
        volatile boolean cancelled;

        Entry(Kind kind) {
            this.kind = kind;
        }
    }

    private static final AtomicInteger NEXT = new AtomicInteger(1);

    public static int requestAnimationFrame(String sessionId, Consumer<Double> callback) {
        if (callback == null) return -1;
        return register(sessionId, Kind.FRAME, (s, w, id) -> w.requestAnimationFrame(t -> {
            s.apiTimers.remove(id);
            callback.accept(t);
        }));
    }

    public static int setTimeout(String sessionId, Runnable runnable, long delayMs) {
        if (runnable == null) return -1;
        return register(sessionId, Kind.TIMEOUT, (s, w, id) -> w.setTimeout(() -> {
            s.apiTimers.remove(id);
            runnable.run();
        }, delayMs));
    }

    public static int setInterval(String sessionId, Runnable runnable, long intervalMs) {
        if (runnable == null) return -1;
        return register(sessionId, Kind.INTERVAL, (s, w, id) -> w.setInterval(runnable, intervalMs));
    }

    @FunctionalInterface
    private interface Registrar {
        int register(SessionContext session, io.github.bulixengine.web.Window window, int id);
    }

    private static int register(String sessionId, Kind kind, Registrar registrar) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return -1; // 閉じたページのタイマーは登録しない
        int id = NEXT.getAndIncrement();
        Entry entry = new Entry(kind);
        session.apiTimers.put(id, entry);
        session.post(() -> {
            if (!entry.cancelled) entry.windowId = registrar.register(session, session.view().window(), id);
        });
        return id;
    }

    /** 番号 {@code id} の登録を取り消す（どの種類でも）。知らない番号なら false。 */
    public static boolean cancel(int id) {
        for (SessionContext session : ClientWebManager.sessions()) {
            Entry entry = session.apiTimers.remove(id);
            if (entry == null) continue;
            cancel(session, entry);
            return true;
        }
        return false;
    }

    private static void cancel(SessionContext session, Entry entry) {
        entry.cancelled = true;
        session.post(() -> { // 登録の後に同じ列で取り消す
            int wid = entry.windowId;
            if (wid <= 0) return;
            var w = session.view().window();
            switch (entry.kind) {
                case FRAME -> w.cancelAnimationFrame(wid);
                case TIMEOUT -> w.clearTimeout(wid);
                case INTERVAL -> w.clearInterval(wid);
            }
        });
    }

    public static boolean cancelAnimationFrame(int id) {
        return kindOf(id) == Kind.FRAME && cancel(id);
    }

    public static boolean clearTimeout(int id) {
        return kindOf(id) == Kind.TIMEOUT && cancel(id);
    }

    public static boolean clearInterval(int id) {
        return kindOf(id) == Kind.INTERVAL && cancel(id);
    }

    private static Kind kindOf(int id) {
        for (SessionContext session : ClientWebManager.sessions()) {
            Entry e = session.apiTimers.get(id);
            if (e != null) return e.kind;
        }
        return null;
    }

    /** 全登録を取り消す（クライアント切断・再起動時）。 */
    public static void clearAll() {
        for (SessionContext session : ClientWebManager.sessions()) {
            for (Integer id : session.apiTimers.keySet()) {
                Entry e = session.apiTimers.remove(id);
                if (e != null) cancel(session, e);
            }
        }
    }
}
