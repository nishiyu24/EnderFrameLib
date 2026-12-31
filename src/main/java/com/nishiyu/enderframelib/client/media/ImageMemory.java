package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.SurfaceImage;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import org.jetbrains.annotations.Nullable;

/**
 * 画像の記憶（EF4-1）。名前ごとに、画像・取得の失敗・届くのを待つ相手のどれかを持つ。
 *
 * <p>強く持つのは、合計のバイトが上限に収まる分だけ。溢れた分は弱い参照で覚える: エンジンは、ページが使っている画像の配列を握り続けるので、使っている
 * 画像は取り直さずに済み、使うページが無くなれば消える。以前は大きさに関わらず 256 枚まで持った（4K なら 1 枚 33 MB）。</p>
 */
public final class ImageMemory {
    /** 覚える名前の数の上限（名前はサーバーのページが決めるので、失敗だけでも溜まる）。 */
    static final int MAX_NAMES = 4096;
    /** 失敗した画像を取り直すまでの時間。続けて失敗するほど長く待つ。 */
    private static final long[] RETRY_MS = {30_000, 120_000, 600_000};

    private static final class Known {
        /** 強く持っている画像（溢れたら null）。 */
        @Nullable HostImage kept;
        /** 画素（{@code int[]}）かファイルの中身（{@code byte[]}）。エンジンが握るのは、画像の型ではなくこの配列。 */
        WeakReference<Object> data = new WeakReference<>(null);
        int width, height;
        float cssWidth, cssHeight;
        int failures;
        long retryAt;
        /** 失敗したとき、許すサイトの一覧で止まったホスト。 */
        @Nullable String refusedHost;
        /** 取得中なら、届いたら知らせる相手。 */
        @Nullable Set<Runnable> waiters;

        void hold(HostImage image) {
            kept = image;
            if (image instanceof SurfaceImage pixels) {
                width = pixels.width();
                height = pixels.height();
                cssWidth = pixels.cssWidth();
                cssHeight = pixels.cssHeight();
                data = new WeakReference<>(pixels.argb());
            } else if (image instanceof EncodedImage file) {
                data = new WeakReference<>(file.data());
            }
        }

        @Nullable HostImage image() {
            Object d = data.get();
            if (d instanceof int[] pixels) return new SurfaceImage(width, height, pixels, cssWidth, cssHeight);
            return d instanceof byte[] file ? new EncodedImage(file) : null;
        }
    }

    private final long limit;
    private final LongSupplier clockMs;
    /** 最後に引かれたのが古い順。 */
    private final LinkedHashMap<String, Known> names = new LinkedHashMap<>(16, 0.75f, true);
    private long held;

    /** @param limit 強く持つ合計（バイト） */
    public ImageMemory(long limit) {
        this(limit, () -> System.nanoTime() / 1_000_000);
    }

    ImageMemory(long limit, LongSupplier clockMs) {
        this.limit = limit;
        this.clockMs = clockMs;
    }

    /** 覚えている画像（無ければ null）。 */
    public synchronized @Nullable HostImage get(String name) {
        Known k = names.get(name);
        return k == null ? null : k.image();
    }

    /** 失敗して間もないので、まだ取り直さないか。 */
    public synchronized boolean failed(String name) {
        Known k = names.get(name);
        return k != null && k.failures > 0 && clockMs.getAsLong() < k.retryAt;
    }

    /**
     * 画像を引く。覚えていなければ null を返し、まだ誰も取りに行っていなければ {@code fetch} を始める（終わったら {@link #arrived} を呼ぶ。
     * この記憶の錠の中なので、待たせない）。失敗して間もない画像は取りに行かない。
     */
    synchronized @Nullable HostImage get(String name, @Nullable Runnable waiter, Runnable fetch) {
        HostImage image = get(name);
        if (image != null || failed(name)) return image;
        Known k = names.computeIfAbsent(name, n -> new Known());
        boolean start = k.waiters == null;
        if (start) k.waiters = new HashSet<>();
        if (waiter != null) k.waiters.add(waiter);
        if (start) fetch.run();
        return null;
    }

    /** 画像が届いた（取れなければ null）。待っていた相手を返すので、呼び手が知らせる。同時に読んだほかのスレッドが先なら、先の画像を使い続ける。 */
    public synchronized Set<Runnable> arrived(String name, @Nullable HostImage image) { return arrived(name, image, null); }

    /** {@link #arrived(String, HostImage)} の、許すサイトの一覧で止まったホスト {@code refusedHost} も覚える版。 */
    synchronized Set<Runnable> arrived(String name, @Nullable HostImage image, @Nullable String refusedHost) {
        Known k = names.computeIfAbsent(name, n -> new Known());
        if (k.waiters == null && k.data.get() != null) return Set.of();
        Set<Runnable> waiters = k.waiters == null ? Set.of() : k.waiters;
        k.waiters = null;
        k.refusedHost = refusedHost;
        loosen(k);
        if (image == null) {
            k.retryAt = clockMs.getAsLong() + RETRY_MS[Math.min(k.failures++, RETRY_MS.length - 1)];
        } else {
            k.failures = 0;
            k.hold(image);
            held += bytes(image);
        }
        trim();
        return waiters;
    }

    synchronized @Nullable String refusedHost(String name) {
        Known k = names.get(name);
        return k == null ? null : k.refusedHost;
    }

    /** 失敗だけを忘れる（次に引かれたら、すぐ取り直す）。 */
    synchronized void forgetFailures() { names.values().removeIf(k -> k.failures > 0 && k.waiters == null); }

    /** 取得中か。 */
    synchronized boolean pending(String name) {
        Known k = names.get(name);
        return k != null && k.waiters != null;
    }

    /** 取得中か、もう画像がある。 */
    synchronized boolean expected(String name) {
        Known k = names.get(name);
        return k != null && (k.waiters != null || k.data.get() != null);
    }

    /** 画像か、失敗か、待つ相手を覚えているか。 */
    synchronized boolean has(String name) { return names.containsKey(name); }

    /** ページが使っている画像だけを残す。 */
    synchronized void letGo() {
        names.values().forEach(this::loosen);
        names.values().removeIf(k -> k.waiters == null && k.data.get() == null);
    }

    /** 全て忘れる（取得中のものは、届けば覚える）。 */
    public synchronized void clear() { names.values().removeIf(this::forget); }

    /** {@code changed} の画像だけを忘れる。 */
    synchronized void forget(Set<String> changed) { names.entrySet().removeIf(e -> changed.contains(e.getKey()) && forget(e.getValue())); }

    private boolean forget(Known k) {
        loosen(k);
        k.data = new WeakReference<>(null);
        k.failures = 0;
        return k.waiters == null;
    }

    /** 強く持っているバイト数。 */
    synchronized long held() {
        return held;
    }

    static long bytes(HostImage image) {
        return switch (image) {
            case SurfaceImage pixels -> 4L * pixels.argb().length;
            case EncodedImage file -> file.data().length;
        };
    }

    private void loosen(Known k) {
        if (k.kept == null) return;
        held -= bytes(k.kept);
        k.kept = null;
    }

    private void trim() {
        if (held > limit) {
            for (Known k : names.values()) {
                if (held <= limit) break;
                loosen(k);
            }
        }
        if (names.size() <= MAX_NAMES) return;
        for (var it = names.entrySet().iterator(); it.hasNext() && names.size() > MAX_NAMES; ) {
            Map.Entry<String, Known> oldest = it.next();
            if (oldest.getValue().waiters != null) continue;
            loosen(oldest.getValue());
            it.remove();
        }
    }
}
