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

    private static YtDlpResolver.Streams read(String out, String[] reason) {
        return YtDlpResolver.readStreams(new ByteArrayInputStream(out.getBytes(StandardCharsets.UTF_8)), reason);
    }

    @Test @DisplayName("yt-dlp の出力の 2 行は映像と音の組、1 行は音も入った 1 本")
    void streams() {
        assertEquals(new YtDlpResolver.Streams("https://cdn.test/v.mp4", "https://cdn.test/a.m4a"),
                read("WARNING: x\n  https://cdn.test/v.mp4  \nhttps://cdn.test/a.m4a\n", new String[1]));
        assertEquals(new YtDlpResolver.Streams("https://cdn.test/v.mp4", null), read("https://cdn.test/v.mp4\r\n", new String[1]));
    }

    @Test @DisplayName("URL が無い・絶対の http(s) でない出力は失敗で、最後の行を理由に残す")
    void unusableOutput() {
        String[] reason = new String[1];
        assertNull(read("ERROR: [youtube] x: Requested format is not available\n\n", reason));
        assertEquals("ERROR: [youtube] x: Requested format is not available", reason[0]);
        assertNull(read("none", new String[1]));
        assertNull(read("file:///C:/secret.mp4\n", new String[1]), "file: などは分離器へ渡さない");
        assertNull(read("https://\nhttps://cdn.test/a.m4a\n", new String[1]), "映像の URL が壊れていれば、音だけを映像として開かない");
        assertNull(read("https://cdn.test/v.mp4\nhttps://\n", new String[1]), "組の片方が壊れていれば使わない");
    }

    @Test @DisplayName("先頭しか読めない URL が混ざれば解き直し、映像と音の両方が続きまで読める組だけを使う")
    void urlsThatRefuseTheRestAreResolvedAgain() throws Exception {
        FailingFetcher http = new FailingFetcher();
        java.util.Iterator<YtDlpResolver.Streams> answers = java.util.List.of(new YtDlpResolver.Streams("https://cdn.test/v1", "https://cdn.test/refused"),
                new YtDlpResolver.Streams("https://cdn.test/refused", "https://cdn.test/a2"),
                new YtDlpResolver.Streams("https://cdn.test/v3", "https://cdn.test/a3"),
                new YtDlpResolver.Streams("https://cdn.test/v4", null)).iterator();
        http.readable = url -> !url.endsWith("refused");
        assertEquals(new YtDlpResolver.Streams("https://cdn.test/v3", "https://cdn.test/a3"), YtDlpResolver.firstReadable(answers::next, http));
        assertEquals(new YtDlpResolver.Streams("https://cdn.test/v4", null), YtDlpResolver.firstReadable(answers::next, http), "1 本の形式は音の URL を確かめない");
        assertTrue(http.ranges.stream().allMatch("bytes=2097152-2097152"::equals), "確かめるのは先頭より後の 1 バイトだけ: " + http.ranges);
    }

    @Test @DisplayName("何度解いても先頭しか読めなければ諦める。URL が出なければ解き直さない")
    void resolvingAgainIsLimited() throws Exception {
        FailingFetcher http = new FailingFetcher(); // どの URL の続きも断る
        java.util.concurrent.atomic.AtomicInteger asked = new java.util.concurrent.atomic.AtomicInteger();
        assertNull(YtDlpResolver.firstReadable(() -> {
            asked.incrementAndGet();
            return new YtDlpResolver.Streams("https://cdn.test/v", "https://cdn.test/a");
        }, http));
        assertEquals(4, asked.get());
        asked.set(0);
        assertNull(YtDlpResolver.firstReadable(() -> {
            asked.incrementAndGet();
            return null;
        }, http));
        assertEquals(1, asked.get());
    }

    /** 配布元からの取得の回数を数え、いつも失敗する取得の口（公開の HttpFetcher。M6f-7G-4）。範囲取得は {@link #readable} の URL だけ通す。 */
    private static final class FailingFetcher implements io.github.bulixengine.host.HttpFetcher {
        final java.util.List<String> ranges = new java.util.ArrayList<>();
        java.util.function.Predicate<String> readable = url -> false;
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
            ranges.add(range);
            if (!readable.test(url)) throw new java.io.IOException("HTTP 403");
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

    /** 置いてあるファイルの中身が {@code works} のときだけ URL を出す yt-dlp。 */
    private record FakeProgram(java.io.File file, String works, String version, java.util.List<String> asked) implements YtDlpResolver.Program {
        @Override
        public YtDlpResolver.Streams ask(String url) throws java.io.IOException {
            String text = java.nio.file.Files.readString(file.toPath());
            asked.add(text);
            return text.equals(works) ? new YtDlpResolver.Streams("https://cdn.test/v", null) : null;
        }

        @Override public String version() { return version; }
    }

    @Test @DisplayName("古い yt-dlp で解けなければ取り直し、その場でもう 1 度解く。新しくても解けなければ諦める（EF5-4）")
    void anOldProgramIsReplacedAndAskedAgain(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        java.util.concurrent.atomic.AtomicLong now = new java.util.concurrent.atomic.AtomicLong(1_700_000_000_000L);
        FakeReleases releases = new FakeReleases("old");
        java.util.List<String> asked = new java.util.ArrayList<>();
        java.util.function.Function<String, YtDlpResolver.Streams> resolve = id -> YtDlpResolver.resolve("https://youtu.be/" + id + System.identityHashCode(dir), u -> true, dir.toFile(),
                releases, () -> true, now::get, file -> new FakeProgram(file, "new", "2020.01.01", asked));
        assertNull(resolve.apply("first"));
        assertEquals(java.util.List.of("old"), asked, "置いたばかりのものは、取り直さない");
        assertEquals(RefusalReason.YOUTUBE_FAILED, YtDlpResolver.failure("https://youtu.be/first" + System.identityHashCode(dir)), "EnderFrameLib のファイルは、消してもらわない");
        asked.clear();
        now.addAndGet(YtDlpProvisioner.CHECK_ON_FAILURE_MS);
        releases.release("new");
        assertEquals("https://cdn.test/v", resolve.apply("second").video());
        assertEquals(java.util.List.of("old", "new"), asked);
        assertNull(YtDlpResolver.failure("https://youtu.be/second" + System.identityHashCode(dir)));
        asked.clear();
        now.addAndGet(YtDlpProvisioner.CHECK_ON_FAILURE_MS);
        releases.release("newer");
        assertEquals("https://cdn.test/v", resolve.apply("third").video());
        assertEquals(java.util.List.of("new"), asked, "解けている間は、新しいリリースが出ても取りに行かない");
        assertEquals(2, releases.downloads);
    }

    @Test @DisplayName("利用者が置いた yt-dlp は取り直さず、30 日より古いときだけ、古いことを伝える（EF5-4）")
    void anOldProgramFromThePlayerIsReported(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        java.nio.file.Files.writeString(YtDlpProvisioner.binaryPath(dir.toFile()), "mine");
        FakeReleases releases = new FakeReleases("new");
        long now = java.time.Instant.parse("2026-03-31T00:00:00Z").toEpochMilli();
        for (var c : java.util.Map.of("2026.02.28", RefusalReason.YOUTUBE_OLD, "2026.03.01", RefusalReason.YOUTUBE_FAILED).entrySet()) {
            String url = "https://youtu.be/mine" + c.getKey() + System.identityHashCode(dir);
            java.util.List<String> asked = new java.util.ArrayList<>();
            assertNull(YtDlpResolver.resolve(url, u -> true, dir.toFile(), releases, () -> true, () -> now, file -> new FakeProgram(file, "new", c.getKey(), asked)));
            assertEquals(c.getValue(), YtDlpResolver.failure(url), c.getKey());
            assertEquals(java.util.List.of("mine"), asked);
        }
        assertEquals(0, releases.sums + releases.downloads);
        assertTrue(YtDlpResolver.isOld("2026.02.28.232815", now), "毎晩の版の名前");
        for (String odd : new String[] {null, "", "stable", "2026.13.45", "Traceback (most recent call last):", "2020.01.01; rm"}) assertFalse(YtDlpResolver.isOld(odd, now), odd);
    }

    @Test @DisplayName("無効・YouTube 以外・安全でない URL では yt-dlp を起動しない")
    void resolverGuards() {
        assertNull(YtDlpResolver.resolve("https://e.test/x", u -> true, new java.io.File("."), null, () -> true));
        assertNull(YtDlpResolver.resolve("https://youtu.be/x", u -> true, new java.io.File("."), null, () -> false));
        assertNull(YtDlpResolver.resolve("https://youtu.be/x", u -> false, new java.io.File("."), null, () -> true));
    }
}
