package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.HttpFetcher;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Function;

/**
 * YouTube の URL を yt-dlp で再生用の直リンクにする（結果は成功 1 時間・失敗 1 分キャッシュ）。
 * yt-dlp の置き場・HTTP クライアント・許可の判定は呼び出し側が渡すので、Minecraft にも設定の static にも依存しない。
 */
public final class YtDlpResolver {

    private static final Logger LOGGER = LoggerFactory.getLogger(YtDlpResolver.class);
    private static final long SUCCESS_TTL_MS = 3_600_000L;
    private static final long FAILURE_TTL_MS = 60_000L;
    private static final AtomicInteger THREADS = new AtomicInteger();
    private static final ExecutorService OUTPUT_EXECUTOR = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "EnderFrameLib-YtDlpReader-" + THREADS.getAndIncrement());
        t.setDaemon(true);
        return t;
    });

    private record Cached(String resolvedUrl, long timestamp) {}

    private static final Map<String, Cached> CACHE = new ConcurrentHashMap<>();

    private YtDlpResolver() {}

    /** 古いキャッシュを捨てる。 */
    public static void expire() {
        expire(System.currentTimeMillis());
    }

    private static void expire(long now) {
        CACHE.entrySet().removeIf(e -> (now - e.getValue().timestamp) > SUCCESS_TTL_MS);
    }

    public static void clear() {
        CACHE.clear();
    }

    /** YouTube のホストか（末尾のドットを許し、似たホストは許さない）。yt-dlp へ渡してよい URL はこれだけ。 */
    public static boolean isYouTubeUrl(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url);
            String host = uri.getHost();
            if (host == null) return false;
            host = host.toLowerCase(java.util.Locale.ROOT);
            if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
            return host.equals("youtube.com") || host.endsWith(".youtube.com") || host.equals("youtu.be");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * @param isUrlSafe  外部プロセスへ渡す前の URL 検査（SSRF・許可ドメイン）
     * @param ytDlpDir   yt-dlp の置き場
     * @param client     yt-dlp の取得に使う HTTP クライアント
     * @param enabled    呼ぶたびに読む許可（外部メディア && yt-dlp）
     * @return 再生用の http(s) URL。使えなければ null
     */
    public static String resolve(String youtubeUrl, Function<String, Boolean> isUrlSafe, File ytDlpDir,
                                 HttpFetcher client, BooleanSupplier enabled) {
        return resolve(youtubeUrl, isUrlSafe, ytDlpDir, client, enabled, System::currentTimeMillis);
    }

    /**
     * {@link #resolve(String, Function, File, HttpFetcher, BooleanSupplier)} の、覚えた答えの寿命（成功 1 時間・失敗 60 秒）と yt-dlp の
     * 用意の再試行の抑止を時計 {@code nowMs}（壁時計の ms）で測る版（試験が時刻を進める。M6f-7G-4: 以前はエンジンの内部の時計を読んだ）。
     */
    static String resolve(String youtubeUrl, Function<String, Boolean> isUrlSafe, File ytDlpDir,
                          HttpFetcher client, BooleanSupplier enabled, LongSupplier nowMs) {
        if (!enabled.getAsBoolean()) return null;
        long now = nowMs.getAsLong();
        expire(now); // 古い答えを忘れる（以前は動画の一覧が毎ティック呼んだ。M6f-7G-3）
        // 外部プロセスに渡す URL は YouTube のホストに限定する（任意 URL でのプロセス起動を防ぐ）
        if (!isYouTubeUrl(youtubeUrl) || !isUrlSafe.apply(youtubeUrl)) return null;

        Cached cache = CACHE.get(youtubeUrl);
        if (cache != null) {
            if (cache.resolvedUrl != null && (now - cache.timestamp < SUCCESS_TTL_MS)) return cache.resolvedUrl;
            if (cache.resolvedUrl == null && (now - cache.timestamp < FAILURE_TTL_MS)) return null;
        }

        Process process = null;
        try {
            File ytDlpFile = YtDlpProvisioner.ensureAvailable(ytDlpDir, client, enabled, nowMs);
            if (ytDlpFile == null) {
                LOGGER.warn("yt-dlp is enabled but could not be prepared at {}; YouTube playback is skipped",
                        YtDlpProvisioner.binaryPath(ytDlpDir));
                fail(youtubeUrl, nowMs);
                return null;
            }

            ProcessBuilder builder = new ProcessBuilder(
                    ytDlpFile.getAbsolutePath(), "-f", "22/18/b",
                    "--extractor-args", "youtube:player_client=android",
                    "--no-warnings", "--no-playlist", "--no-progress", "-g", youtubeUrl
            );
            // stderr を別に読まないと、エラー出力でパイプが詰まったときにタイムアウトできない。
            builder.redirectErrorStream(true);
            process = builder.start();
            Process running = process;
            String[] lastOther = new String[1]; // URL でない最後の行（失敗したときの yt-dlp の理由。Future の完了で読める）
            Future<String> output = CompletableFuture.supplyAsync(
                    () -> readFirstHttpUrl(running.getInputStream(), lastOther), OUTPUT_EXECUTOR);

            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                output.cancel(true);
                LOGGER.warn("yt-dlp process timed out while resolving YouTube URL: {}", youtubeUrl);
                fail(youtubeUrl, nowMs);
                return null;
            }

            String rawUrl;
            try {
                rawUrl = output.get(2, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                output.cancel(true);
                rawUrl = null;
            }

            // yt-dlp の出力も、分離器へ渡す前に HTTP(S) の絶対 URL であることだけ確認する。
            // 実際の取得時の SSRF・許可ドメイン検査は範囲取得の取得の口（MediaHttp）が行う。
            if (rawUrl != null && isHttpUrl(rawUrl)) {
                CACHE.put(youtubeUrl, new Cached(rawUrl, nowMs.getAsLong()));
                return rawUrl;
            }
            LOGGER.warn("yt-dlp gave no stream URL for {}: {}", youtubeUrl, lastOther[0]);
            fail(youtubeUrl, nowMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Interrupted while running yt-dlp: {}", e.getMessage());
            fail(youtubeUrl, nowMs);
        } catch (Exception e) {
            LOGGER.warn("Exception running yt-dlp: {}", e.getMessage());
            fail(youtubeUrl, nowMs);
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
        return null;
    }

    private static void fail(String url, LongSupplier nowMs) {
        CACHE.put(url, new Cached(null, nowMs.getAsLong()));
    }

    /** ホストのある {@code http(s)} の絶対 URL か（{@code file:} などを分離器へ渡さない）。 */
    static boolean isHttpUrl(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url);
            String scheme = uri.getScheme();
            return scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")) && uri.getHost() != null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** yt-dlp の出力から最初の http(s) の行を取る。 */
    public static String readFirstHttpUrl(InputStream input) {
        return readFirstHttpUrl(input, new String[1]);
    }

    /** {@link #readFirstHttpUrl(InputStream)} と同じで、URL の前の最後の空でない行を {@code lastOther[0]} に書く（失敗の理由をログに残す）。 */
    static String readFirstHttpUrl(InputStream input, String[] lastOther) {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                    return trimmed;
                }
                if (!trimmed.isEmpty()) lastOther[0] = trimmed;
            }
        } catch (IOException ignored) {
            // プロセス終了時のストリーム切断など。URL が取れなければ呼び出し側が失敗扱いにする。
        }
        return null;
    }
}
