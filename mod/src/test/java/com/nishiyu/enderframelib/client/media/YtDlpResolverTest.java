package com.nishiyu.enderframelib.client.media;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** yt-dlp へ渡す URL の判定と出力の読み取り（M6e で :core の MediaUrlsTest から移した）。 */
class YtDlpResolverTest {

    @Test @DisplayName("YouTube のホスト判定は末尾ドットを許し、似たホストを許さない")
    void youtube() {
        assertTrue(YtDlpResolver.isYouTubeUrl("https://www.youtube.com/watch?v=1"));
        assertTrue(YtDlpResolver.isYouTubeUrl("https://youtu.be/abc"));
        assertTrue(YtDlpResolver.isYouTubeUrl("https://YouTube.com./x"));
        assertFalse(YtDlpResolver.isYouTubeUrl("https://notyoutube.com/x"));
        assertFalse(YtDlpResolver.isYouTubeUrl("https://youtube.com.evil.test/x"));
        assertFalse(YtDlpResolver.isYouTubeUrl("nonsense"));
    }

    @Test @DisplayName("yt-dlp の出力から最初の http(s) 行を取る")
    void firstHttpLine() {
        String out = "WARNING: x\n  https://cdn.test/v.mp4  \nhttps://second\n";
        assertEquals("https://cdn.test/v.mp4",
                YtDlpResolver.readFirstHttpUrl(new ByteArrayInputStream(out.getBytes(StandardCharsets.UTF_8))));
        String[] reason = new String[1];
        assertNull(YtDlpResolver.readFirstHttpUrl(new ByteArrayInputStream("ERROR: [youtube] x: Requested format is not available\n\n".getBytes(StandardCharsets.UTF_8)), reason));
        assertEquals("ERROR: [youtube] x: Requested format is not available", reason[0], "URL が無いときは yt-dlp の最後の行を理由に残す");
        assertNull(YtDlpResolver.readFirstHttpUrl(new ByteArrayInputStream("none".getBytes(StandardCharsets.UTF_8))));
    }

    /** 配布元からの取得の回数を数え、いつも失敗する取得の口（公開の HttpFetcher。M6f-7G-4）。 */
    private static final class FailingFetcher implements io.github.bulixengine.host.HttpFetcher {
        final java.util.concurrent.atomic.AtomicInteger trusted = new java.util.concurrent.atomic.AtomicInteger();

        @Override public boolean isUrlAllowed(String url) { return true; }
        @Override public byte[] fetchBytes(String url, long maxBytes) throws java.io.IOException { throw new java.io.IOException("offline"); }

        @Override
        public byte[] fetchBytesFromTrustedHosts(String url, long maxBytes, java.util.Set<String> hosts) throws java.io.IOException {
            trusted.incrementAndGet();
            throw new java.io.IOException("offline");
        }

        @Override
        public void downloadFromTrustedHosts(String url, long maxBytes, java.util.Set<String> hosts, java.nio.file.Path target) throws java.io.IOException {
            trusted.incrementAndGet();
            throw new java.io.IOException("offline");
        }

        @Override
        public void streamRange(String url, long maxBytes, String range, StreamConsumer consumer) throws java.io.IOException {
            throw new java.io.IOException("offline");
        }
    }

    @Test @DisplayName("失敗した答えは 60 秒覚え、時計を進めると取り直す（MOD の時計で再現できる。M6f-7G-4）")
    void failuresAreRememberedForAMinuteOnTheInjectedClock(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        FailingFetcher http = new FailingFetcher();
        java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(1_000_000L);
        String url = "https://youtu.be/clock-" + System.identityHashCode(dir);
        java.io.File ytDlpDir = dir.toFile();

        // 許可の問いの回数: 解く側が 1 回、yt-dlp の用意へ進むと用意する側がさらに 2 回読む（覚えた答えで返せば用意へ進まない）
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        java.util.function.BooleanSupplier enabled = () -> { asked.incrementAndGet(); return true; };

        assertNull(YtDlpResolver.resolve(url, u -> true, ytDlpDir, http, enabled, now::get));
        assertEquals(1, http.trusted.get(), "初回は yt-dlp を用意しに行く");
        assertEquals(3, asked.get());

        now.addAndGet(30_000L);
        assertNull(YtDlpResolver.resolve(url, u -> true, ytDlpDir, http, enabled, now::get));
        assertEquals(1, http.trusted.get(), "60 秒の間は失敗を覚えていて取りに行かない");
        assertEquals(4, asked.get(), "覚えた失敗で答え、用意へ進まない（解く側の時計で測る）");

        now.addAndGet(31_000L);
        assertNull(YtDlpResolver.resolve(url, u -> true, ytDlpDir, http, enabled, now::get));
        assertEquals(2, http.trusted.get(), "60 秒を過ぎたら取り直す（用意の再試行の抑止も同じ時計で過ぎる）");
    }

    @Test @DisplayName("無効・YouTube 以外・安全でない URL では yt-dlp を起動しない")
    void resolverGuards() {
        assertNull(YtDlpResolver.resolve("https://e.test/x", u -> true, new java.io.File("."), null, () -> true));
        assertNull(YtDlpResolver.resolve("https://youtu.be/x", u -> true, new java.io.File("."), null, () -> false));
        assertNull(YtDlpResolver.resolve("https://youtu.be/x", u -> false, new java.io.File("."), null, () -> true));
    }
}
