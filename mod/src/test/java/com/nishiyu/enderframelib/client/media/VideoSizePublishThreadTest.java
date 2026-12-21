package com.nishiyu.enderframelib.client.media;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 動画の固有サイズの登録（{@link WebVideos#videoSize}）とビューへの知らせ（{@code ClientViews.imagesChanged()} →
 * {@code invalidate().images()}）は、クライアントスレッドの上で行う。デコード用スレッドから直接登録すると、以前は global の登録簿が
 * 描画中のボックスツリーを書き換えて ConcurrentModificationException でクラッシュした（M6f-7G-1 で登録簿を MOD の動画の表へ移した）。
 */
public class VideoSizePublishThreadTest {

    private Consumer<Runnable> savedExecutor;
    private ExecutorService decodeThread;
    private ExecutorService clientThread;

    @BeforeEach
    void setUp() {
        savedExecutor = WebVideos.clientThreadExecutor;
        decodeThread = Executors.newSingleThreadExecutor(r -> new Thread(r, "test-decode"));
        clientThread = Executors.newSingleThreadExecutor(r -> new Thread(r, "test-client"));
        WebVideos.clientThreadExecutor = clientThread::execute;
    }

    @AfterEach
    void tearDown() {
        WebVideos.clientThreadExecutor = savedExecutor;
        decodeThread.shutdownNow();
        clientThread.shutdownNow();
    }

    @Test
    @DisplayName("デコード用スレッドから公開しても、登録はクライアントスレッドで行う")
    void sizeIsRegisteredOnClientThread() throws Exception {
        String url = "https://example.test/vsize-thread-" + System.nanoTime() + ".gif";
        decodeThread.submit(() -> WebVideos.publishVideoSize(url, 64, 48)).get(5, TimeUnit.SECONDS);
        AtomicReference<int[]> seenByClient = new AtomicReference<>();
        clientThread.submit(() -> seenByClient.set(WebVideos.videoSize(url))).get(5, TimeUnit.SECONDS);
        assertArrayEquals(new int[]{64, 48}, seenByClient.get(), "クライアントスレッドの処理が終われば登録されている");
    }

    @Test
    @DisplayName("呼び出したスレッドでは何も登録せず、クライアントスレッドへ渡すだけ")
    void callerThreadDoesNotTouchRegistry() throws Exception {
        String url = "https://example.test/vsize-deferred-" + System.nanoTime() + ".gif";
        AtomicReference<Runnable> deferred = new AtomicReference<>();
        WebVideos.clientThreadExecutor = deferred::set;

        decodeThread.submit(() -> WebVideos.publishVideoSize(url, 10, 20)).get(5, TimeUnit.SECONDS);

        assertTrue(deferred.get() != null, "処理がクライアントスレッドへ渡されている");
        assertNull(WebVideos.videoSize(url), "渡した処理が走るまでは登録されない");

        deferred.get().run();
        assertArrayEquals(new int[]{10, 20}, WebVideos.videoSize(url));
    }
}
