package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.HttpFetcher;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YouTube の URL を yt-dlp で再生用の直リンク（映像と音の 2 本か、1 本）にする（結果は成功 1 時間・失敗 1 分キャッシュ）。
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

    /**
     * 720p までの H.264 の映像だけと AAC の音だけの 2 本。どちらかが無い動画は 1 本の形式。YouTube は音も入った 1 本の形式を殆ど出さなくなった
     * （7H-7D の V-6）。{@code protocol=https} は、同じ画質で並ぶ HLS（m3u8。分離器が読めない）を選ばないため。720p は読む位置の上限に収めるため。
     */
    private static final String FORMAT = "bv*[vcodec^=avc1][height<=720][protocol=https]+ba[acodec^=mp4a][protocol=https]/b[protocol=https]";

    /** 版の名前（出した日。{@code 2026.01.31}。同じ日の 2 つ目からは後ろに番号が付く）。 */
    private static final Pattern VERSION = Pattern.compile("(\\d{4})\\.(\\d{1,2})\\.(\\d{1,2})(\\.\\d+)*");
    /** 利用者が置いた yt-dlp を古いとみなす日数。公式のリリースは、およそ月に 1 度出る。 */
    private static final int OLD_DAYS = 30;

    /** 続きまで読める URL が出るまで尋ねる回数と、確かめる位置（先頭の約 1 MiB より後）。 */
    private static final int ATTEMPTS = 4;
    private static final long PROBE_AT = 2L << 20;

    /**
     * 再生用の http(s) の URL。
     *
     * @param video 映像（{@code audio} が null なら音も入った 1 本）
     * @param audio 音だけの流れ。無ければ null
     */
    public record Streams(String video, @Nullable String audio) {}

    /** @param why 出なかった理由（{@code streams} があれば null） */
    private record Cached(@Nullable Streams streams, @Nullable RefusalReason why, long timestamp) {}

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
     * @return 再生用の URL の組。使えなければ null
     */
    public static @Nullable Streams resolve(String youtubeUrl, Function<String, Boolean> isUrlSafe, File ytDlpDir,
                                            HttpFetcher client, BooleanSupplier enabled) {
        return resolve(youtubeUrl, isUrlSafe, ytDlpDir, client, enabled, System::currentTimeMillis);
    }

    /**
     * {@link #resolve(String, Function, File, HttpFetcher, BooleanSupplier)} の、覚えた答えの寿命（成功 1 時間・失敗 60 秒）と yt-dlp の
     * 用意の再試行の抑止を時計 {@code nowMs}（壁時計の ms）で測る版（試験が時刻を進める。M6f-7G-4: 以前はエンジンの内部の時計を読んだ）。
     */
    static @Nullable Streams resolve(String youtubeUrl, Function<String, Boolean> isUrlSafe, File ytDlpDir,
                                     HttpFetcher client, BooleanSupplier enabled, LongSupplier nowMs) {
        return resolve(youtubeUrl, isUrlSafe, ytDlpDir, client, enabled, nowMs, Executable::new);
    }

    /** 上の、yt-dlp の走らせ方も {@code programs} に替えられる版（試験は、外部のプロセスを起こさない）。 */
    static @Nullable Streams resolve(String youtubeUrl, Function<String, Boolean> isUrlSafe, File ytDlpDir,
                                     HttpFetcher client, BooleanSupplier enabled, LongSupplier nowMs, Function<File, Program> programs) {
        if (!enabled.getAsBoolean()) return null;
        long now = nowMs.getAsLong();
        expire(now); // 古い答えを忘れる（以前は動画の一覧が毎ティック呼んだ。M6f-7G-3）
        // 外部プロセスに渡す URL は YouTube のホストに限定する（任意 URL でのプロセス起動を防ぐ）
        if (!isYouTubeUrl(youtubeUrl) || !isUrlSafe.apply(youtubeUrl)) return null;

        Cached cache = CACHE.get(youtubeUrl);
        if (cache != null) {
            if (cache.streams != null && (now - cache.timestamp < SUCCESS_TTL_MS)) return cache.streams;
            if (cache.streams == null && (now - cache.timestamp < FAILURE_TTL_MS)) return null;
        }

        RefusalReason why = RefusalReason.YOUTUBE_FAILED;
        try {
            File ytDlpFile = YtDlpProvisioner.ensureAvailable(ytDlpDir, client, enabled, nowMs);
            if (ytDlpFile == null) {
                LOGGER.warn("yt-dlp is enabled but could not be prepared at {}; YouTube playback is skipped",
                        YtDlpProvisioner.binaryPath(ytDlpDir));
                fail(youtubeUrl, why, nowMs);
                return null;
            }

            Program program = programs.apply(ytDlpFile);
            long since = nowMs.getAsLong();
            Streams streams = firstReadable(() -> program.ask(youtubeUrl), client);
            if (streams == null) {
                switch (YtDlpProvisioner.refreshAfterFailure(ytDlpDir, client, enabled, nowMs, since)) {
                    case REPLACED -> streams = firstReadable(() -> program.ask(youtubeUrl), client);
                    case NOT_OURS -> {
                        String version = program.version();
                        if (isOld(version, nowMs.getAsLong())) {
                            why = RefusalReason.YOUTUBE_OLD;
                            LOGGER.warn("yt-dlp {} at {} is old, and EnderFrameLib does not replace a file it did not place. Delete the file to get the newest one", version, ytDlpFile);
                        }
                    }
                    case KEPT -> {}
                }
            }
            if (streams != null) {
                CACHE.put(youtubeUrl, new Cached(streams, null, nowMs.getAsLong()));
                return streams;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOGGER.warn("Interrupted while running yt-dlp: {}", e.getMessage());
        } catch (Exception e) {
            LOGGER.warn("Exception running yt-dlp: {}", e.getMessage());
        }
        fail(youtubeUrl, why, nowMs);
        return null;
    }

    /** 置いてある yt-dlp。 */
    interface Program {
        /** 動画の URL を 1 度尋ねる（URL が出なければ null）。 */
        @Nullable Streams ask(String youtubeUrl) throws IOException, InterruptedException;

        /** 版の名前（答えなければ null）。 */
        @Nullable String version() throws IOException, InterruptedException;
    }

    /** 版の名前が、{@link #OLD_DAYS} 日より前の日付か（日付でなければ false）。 */
    static boolean isOld(@Nullable String version, long nowMs) {
        Matcher m = version == null ? null : VERSION.matcher(version);
        if (m == null || !m.matches()) return false;
        try {
            LocalDate released = LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            return released.isBefore(LocalDate.ofInstant(Instant.ofEpochMilli(nowMs), ZoneOffset.UTC).minusDays(OLD_DAYS));
        } catch (DateTimeException e) {
            return false;
        }
    }

    /** yt-dlp に URL を 1 度尋ねる。 */
    @FunctionalInterface
    interface Query {
        @Nullable Streams ask() throws IOException, InterruptedException;
    }

    /**
     * 続きまで読める URL の組が出るまで尋ね直す。YouTube は同じ動画でも、先頭の約 1 MiB より後を 403 で断る URL を時々返す（2026-12-22 に 12 本中
     * 2 本）。そのまま使うと映像は数秒・音は 1 分ほどで止まり、覚えた URL を使う間は開き直しても直らない。
     *
     * @return 読める組。URL が出ない・{@link #ATTEMPTS} 回とも読めなければ null
     */
    static @Nullable Streams firstReadable(Query query, HttpFetcher client) throws IOException, InterruptedException {
        for (int i = 0; i < ATTEMPTS; i++) {
            Streams streams = query.ask();
            if (streams == null) return null;
            if (readsPastTheStart(streams.video, client) && (streams.audio == null || readsPastTheStart(streams.audio, client))) return streams;
        }
        LOGGER.warn("yt-dlp gave only URLs that cannot be read to the end ({} attempts)", ATTEMPTS);
        return null;
    }

    /** 先頭より後の 1 バイトを読めるか（それより短い動画は 416 で、取得の口は例外にしない）。 */
    private static boolean readsPastTheStart(String url, HttpFetcher client) {
        try {
            client.streamRange(url, PROBE_AT + 1, "bytes=" + PROBE_AT + "-" + PROBE_AT, (head, body) -> {});
            return true;
        } catch (IOException e) {
            LOGGER.info("Stream URL refused past its start: {}", e.getMessage());
            return false;
        }
    }

    /** 実行ファイル {@code file} を外部のプロセスで走らせる。 */
    private record Executable(File file) implements Program {
        /** 時間切れ・URL が出ないときは、理由をログに書いて null。 */
        @Override
        public @Nullable Streams ask(String youtubeUrl) throws IOException, InterruptedException {
            String[] lastOther = new String[1]; // URL でない最後の行（失敗したときの yt-dlp の理由。Future の完了で読める）
            Streams streams = run(out -> readStreams(out, lastOther), "-f", FORMAT, "--no-warnings", "--no-playlist", "--no-progress", "-g", youtubeUrl);
            if (streams == null) LOGGER.warn("yt-dlp gave no stream URL for {}: {}", youtubeUrl, lastOther[0]);
            return streams;
        }

        @Override
        public @Nullable String version() throws IOException, InterruptedException {
            return run(out -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(out, StandardCharsets.UTF_8))) {
                    return reader.readLine();
                } catch (IOException e) {
                    return null;
                }
            }, "--version");
        }

        /** 1 度走らせて、出力を {@code reader} で読む（15 秒で打ち切る）。走っている間は、実行ファイルを入れ替えさせない。 */
        private <T> @Nullable T run(Function<InputStream, T> reader, String... args) throws IOException, InterruptedException {
            List<String> command = new ArrayList<>(List.of(args));
            command.addFirst(file.getAbsolutePath());
            YtDlpProvisioner.IN_USE.readLock().lock();
            try {
                // stderr を別に読まないと、エラー出力でパイプが詰まったときにタイムアウトできない。
                Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
                try {
                    Future<T> output = CompletableFuture.supplyAsync(() -> reader.apply(process.getInputStream()), OUTPUT_EXECUTOR);
                    if (!process.waitFor(15, TimeUnit.SECONDS)) {
                        output.cancel(true);
                        LOGGER.warn("yt-dlp process timed out: {}", args[args.length - 1]);
                        return null;
                    }
                    try {
                        return output.get(2, TimeUnit.SECONDS);
                    } catch (TimeoutException | ExecutionException e) {
                        output.cancel(true);
                        return null;
                    }
                } finally {
                    if (process.isAlive()) process.destroyForcibly();
                }
            } finally {
                YtDlpProvisioner.IN_USE.readLock().unlock();
            }
        }
    }

    /** 前に尋ねて、再生用の URL が出なかった理由（出たか、まだ尋ねていなければ null。EF5-3）。 */
    static @Nullable RefusalReason failure(String url) {
        Cached cached = CACHE.get(url);
        return cached == null ? null : cached.why;
    }

    private static void fail(String url, RefusalReason why, LongSupplier nowMs) {
        CACHE.put(url, new Cached(null, why, nowMs.getAsLong()));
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

    /**
     * yt-dlp（{@code -g}）の出力から URL を読む: 2 行なら映像と音、1 行なら音も入った 1 本。分離器へ渡す前にどれも {@code http(s)} の絶対 URL かを
     * 確かめ、違うものが混ざれば使わない（取得のときの SSRF・許可ドメインの検査は取得の口 {@link MediaHttp} が行う）。
     *
     * @param lastOther URL でない最後の空でない行を {@code [0]} に書く（失敗の理由をログに残す）
     * @return 使える URL が無ければ null
     */
    static @Nullable Streams readStreams(InputStream input, String[] lastOther) {
        List<String> urls = new ArrayList<>(2);
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) urls.add(trimmed);
                else if (!trimmed.isEmpty()) lastOther[0] = trimmed;
            }
        } catch (IOException ignored) {
            // プロセス終了時のストリーム切断など。URL が取れなければ呼び出し側が失敗扱いにする。
        }
        if (urls.isEmpty() || !urls.stream().allMatch(YtDlpResolver::isHttpUrl)) return null;
        return new Streams(urls.get(0), urls.size() > 1 ? urls.get(1) : null);
    }
}
