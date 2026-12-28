package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.HttpFetcher;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * YouTube 再生用 yt-dlp 実行ファイルの自動配置。
 *
 * <p>利用者が設定で明示的に有効化した場合だけ、公式 GitHub リリースから
 * プラットフォーム別のバイナリを取得する。取得先は GitHub の配布ホストに限定し、
 * 同じリリースの {@code SHA2-256SUMS} と照合してから、検証済みのファイルだけを
 * 最終パスへ原子的に移動する。自己更新（{@code -U}）は行わない。</p>
 *
 * <p>既に {@code <game dir>/enderframelib/} に実行ファイルがある場合は、それを
 * そのまま使う（利用者による手動配置も引き続き有効）。</p>
 *
 * <p>YouTube の仕様が変わると古い yt-dlp では解けなくなるので、ゲームの起動と、解けなかったときに、新しい公式リリースに取り直す（EF5-4）。
 * 取り直すのは EnderFrameLib が置いたファイル（{@link Placed} の控えと中身が合うもの）だけ。</p>
 */
public final class YtDlpProvisioner {

    private static final Logger LOGGER = LoggerFactory.getLogger(YtDlpProvisioner.class);

    static final String RELEASE_BASE = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/";
    static final String CHECKSUMS_URL = RELEASE_BASE + "SHA2-256SUMS";

    /**
     * 公式リリースの取得にだけ使う完全一致のホスト集合。設定ファイルからは受け取らない。
     * GitHub はリリース資産を署名付き URL へリダイレクトするため、その配信ホストも含める。
     */
    static final Set<String> DOWNLOAD_HOSTS = Set.of(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com"
    );

    private static final long MAX_CHECKSUM_BYTES = 1024L * 1024L;
    private static final long MAX_BINARY_BYTES = 128L * 1024L * 1024L;
    private static final long RETRY_COOLDOWN_MS = 60_000L;
    /** 新しいリリースが出たかを、また尋ねるまでの時間（取るのは数 KB の一覧）。ゲームの起動では 1 日、動画を解けなかったときは 1 時間。 */
    static final long CHECK_AT_START_MS = 24 * 3_600_000L, CHECK_ON_FAILURE_MS = 3_600_000L;

    /** 走らせる間は読みの錠、置くときは書きの錠（Windows は、走っている実行ファイルを入れ替えられない）。 */
    static final ReentrantReadWriteLock IN_USE = new ReentrantReadWriteLock();
    /** 最後に失敗した取得（無ければ null）。 */
    private static Failure lastFailure;

    private record Failure(Path target, long at) {}

    private YtDlpProvisioner() {}

    record Asset(String assetName, String fileName) {}

    /** 取り直しの結果。 */
    enum Refresh {
        /** 解き始めた後に入れ替わった。もう 1 度解く値打ちがある。 */
        REPLACED,
        /** そのまま（もう一番新しい・今日はもう確かめた・取れなかった）。 */
        KEPT,
        /** 利用者が置いたファイルなので、触らない。 */
        NOT_OURS
    }

    /**
     * EnderFrameLib が置いたファイルの控え。実行ファイルの隣に 1 行で書く。
     *
     * @param sha256  置いた中身。今の中身と違えば、利用者が置き換えたとみなす
     * @param at      置いた時刻
     * @param checked 一番新しいリリースかを、最後に確かめた時刻
     */
    private record Placed(String sha256, long at, long checked) {
        static Path file(Path target) { return target.resolveSibling(target.getFileName() + ".placed"); }

        /** {@code target} が控えのとおりなら控え、利用者のファイルなら null。 */
        static @Nullable Placed of(Path target) throws IOException {
            Path file = file(target);
            if (!Files.isRegularFile(file) || Files.size(file) > 256) return null;
            String[] parts = Files.readString(file, StandardCharsets.ISO_8859_1).trim().split(" ");
            if (parts.length != 3 || !parts[0].equals(YtDlpProvisioner.sha256(target))) return null;
            try {
                return new Placed(parts[0], Long.parseLong(parts[1]), Long.parseLong(parts[2]));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        void write(Path target) throws IOException { Files.writeString(file(target), sha256 + " " + at + " " + checked + "\n"); }
    }

    /** 実行中の OS / CPU に合う公式リリース資産と、ローカルでのファイル名を返す。 */
    static Asset assetForCurrentPlatform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        boolean arm64 = arch.contains("aarch64") || arch.contains("arm64");
        boolean x86_32 = (arch.contains("x86") && !arch.contains("64"))
                || arch.contains("i386") || arch.contains("i686");

        if (os.contains("win")) {
            if (arm64) return new Asset("yt-dlp_arm64.exe", "yt-dlp.exe");
            if (x86_32) return new Asset("yt-dlp_x86.exe", "yt-dlp.exe");
            return new Asset("yt-dlp.exe", "yt-dlp.exe");
        }
        if (os.contains("mac") || os.contains("darwin")) {
            return new Asset("yt-dlp_macos", "yt-dlp_macos");
        }
        if (os.contains("linux")) {
            if (arm64) return new Asset("yt-dlp_linux_aarch64", "yt-dlp");
            // 32bit ARM 向けの単体バイナリは配布されていないため、Python 製の zipapp を使う。
            if (x86_32 || arch.contains("arm")) return new Asset("yt-dlp", "yt-dlp");
            return new Asset("yt-dlp_linux", "yt-dlp");
        }
        return new Asset("yt-dlp", "yt-dlp");
    }

    /** @param directory yt-dlp の置き場（{@link MediaSettings#dataDirectory()}） */
    public static Path binaryPath(File directory) {
        return directory.toPath().toAbsolutePath().normalize().resolve(assetForCurrentPlatform().fileName());
    }

    /**
     * 設定で許可されていれば yt-dlp を用意し、実行可能なファイルを返す。
     * 取得に失敗した場合は {@code null}（60 秒間は同じパスへの再試行を抑止する）。
     *
     * @param enabled 設定で許可されているか（呼ぶたびに読む。外部メディアの許可と yt-dlp の同意ゲートの両方を含める）
     */
    public static @Nullable File ensureAvailable(File directory, HttpFetcher client, BooleanSupplier enabled) {
        return ensureAvailable(directory, client, enabled, System::currentTimeMillis);
    }

    /** {@link #ensureAvailable(File, HttpFetcher, BooleanSupplier)} の、再試行の抑止を時計 {@code nowMs}（壁時計の ms）で測る版（試験が時刻を進める）。 */
    static @Nullable File ensureAvailable(File directory, HttpFetcher client, BooleanSupplier enabled, LongSupplier nowMs) {
        if (directory == null || client == null || enabled == null) return null;
        if (!enabled.getAsBoolean()) return null;

        Path target = binaryPath(directory);
        if (isUsable(target)) {
            makeExecutable(target);
            return target.toFile();
        }

        IN_USE.writeLock().lock();
        try {
            if (!enabled.getAsBoolean()) return null;
            if (isUsable(target)) {
                makeExecutable(target);
                return target.toFile();
            }
            if (failedJustNow(target, nowMs.getAsLong())) return null;
            Asset asset = assetForCurrentPlatform();
            String latest = latestHash(client, asset.assetName(), CHECKSUMS_URL, DOWNLOAD_HOSTS);
            place(client, target, latest, RELEASE_BASE + asset.assetName(), DOWNLOAD_HOSTS, nowMs);
            LOGGER.info("yt-dlp is ready at {}", target);
            return target.toFile();
        } catch (IOException | RuntimeException e) {
            failed(nowMs, target, "Could not prepare yt-dlp at {}: {}", e);
            return null;
        } finally {
            IN_USE.writeLock().unlock();
        }
    }

    /** ゲームの起動と、設定で許したとき: 無ければ置き、あれば新しい公式リリースに取り直す（EF5-4）。取得を待つので、裏のスレッドで呼ぶ。 */
    static void prepare(File directory, HttpFetcher client, BooleanSupplier enabled, LongSupplier nowMs) {
        if (ensureAvailable(directory, client, enabled, nowMs) != null) refresh(directory, client, enabled, nowMs, nowMs.getAsLong(), CHECK_AT_START_MS);
    }

    /** 動画を解けなかった後に、新しい公式リリースがあれば取り直す（EF5-4）。{@code since} は解き始めた時刻。 */
    static Refresh refreshAfterFailure(File directory, HttpFetcher client, BooleanSupplier enabled, LongSupplier nowMs, long since) {
        return refresh(directory, client, enabled, nowMs, since, CHECK_ON_FAILURE_MS);
    }

    /**
     * 置いてある yt-dlp より新しい公式リリースがあれば取り直す。前に確かめてから {@code interval} たつまでは、確かめない。取り直しに失敗したら、
     * 前のファイルを残す。
     *
     * @param since この後に置かれたファイルなら、取らずに {@link Refresh#REPLACED}（並んだ動画が、1 度の取り直しを分け合う）
     */
    private static Refresh refresh(File directory, HttpFetcher client, BooleanSupplier enabled, LongSupplier nowMs, long since, long interval) {
        Path target = binaryPath(directory);
        IN_USE.writeLock().lock();
        try {
            Placed placed = Placed.of(target);
            if (placed == null) return Refresh.NOT_OURS;
            if (placed.at > since) return Refresh.REPLACED;
            long now = nowMs.getAsLong();
            // 時計が戻されていても、確かめられなくならないように、差の大きさで見る
            if (!enabled.getAsBoolean() || Math.abs(now - placed.checked) < interval || failedJustNow(target, now)) return Refresh.KEPT;
            Asset asset = assetForCurrentPlatform();
            String latest = latestHash(client, asset.assetName(), CHECKSUMS_URL, DOWNLOAD_HOSTS);
            if (latest.equals(placed.sha256)) {
                new Placed(latest, placed.at, now).write(target);
                LOGGER.info("yt-dlp at {} is already the newest release", target);
                return Refresh.KEPT;
            }
            place(client, target, latest, RELEASE_BASE + asset.assetName(), DOWNLOAD_HOSTS, nowMs);
            LOGGER.info("yt-dlp at {} was replaced with the newest release", target);
            return Refresh.REPLACED;
        } catch (IOException | RuntimeException e) {
            failed(nowMs, target, "Could not look for a newer yt-dlp; the one at {} stays: {}", e);
            return Refresh.KEPT;
        } finally {
            IN_USE.writeLock().unlock();
        }
    }

    private static boolean failedJustNow(Path target, long now) {
        return lastFailure != null && target.equals(lastFailure.target) && now - lastFailure.at < RETRY_COOLDOWN_MS;
    }

    private static void failed(LongSupplier nowMs, Path target, String message, Exception e) {
        lastFailure = new Failure(target, nowMs.getAsLong());
        LOGGER.warn(message, target, e.toString());
    }

    /** 公式のチェックサムの一覧から、一番新しいリリースの資産 {@code assetName} の SHA-256 を読む。 */
    static String latestHash(HttpFetcher client, String assetName, String checksumsUrl, Set<String> trustedHosts) throws IOException {
        byte[] sums = client.fetchBytesFromTrustedHosts(checksumsUrl, MAX_CHECKSUM_BYTES, trustedHosts);
        String hash = parseChecksum(new String(sums, StandardCharsets.UTF_8), assetName);
        if (hash == null) throw new IOException("SHA2-256SUMS has no entry for " + assetName);
        return hash;
    }

    /**
     * 資産を取り、SHA-256 が {@code expected} と合うものだけを {@code target} へ置き、控えを書く。
     * テストから差し替えられるよう、URL と信頼ホストを引数にしている。
     */
    static void place(HttpFetcher client, Path target, String expected, String assetUrl, Set<String> trustedHosts, LongSupplier nowMs) throws IOException {
        Path parent = target.getParent();
        Files.createDirectories(parent);
        Path temp = Files.createTempFile(parent, "yt-dlp-", ".part");
        try {
            client.downloadFromTrustedHosts(assetUrl, MAX_BINARY_BYTES, trustedHosts, temp);
            if (!expected.equals(sha256(temp))) throw new IOException("yt-dlp checksum mismatch");
            move(temp, target);
            makeExecutable(target);
            long now = nowMs.getAsLong();
            new Placed(expected, now, now).write(target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** {@code SHA2-256SUMS} から、指定した資産名の SHA-256 を完全一致で探す。 */
    static String parseChecksum(String sums, String assetName) {
        if (sums == null || assetName == null) return null;
        String text = sums.startsWith("\uFEFF") ? sums.substring(1) : sums;
        for (String line : text.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            String[] parts = trimmed.split("\\s+", 2);
            if (parts.length != 2) continue;
            String hash = parts[0];
            String name = parts[1].trim();
            if (name.startsWith("*")) name = name.substring(1);
            if (name.equals(assetName) && isSha256Hex(hash)) {
                return hash.toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }

    private static boolean isUsable(Path path) {
        try {
            return Files.isRegularFile(path) && Files.size(path) > 0;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isSha256Hex(String value) {
        if (value.length() != 64) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!((c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F'))) {
                return false;
            }
        }
        return true;
    }

    private static String sha256(Path path) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is unavailable", e);
        }
        try (InputStream in = Files.newInputStream(path)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        StringBuilder result = new StringBuilder(64);
        for (byte b : digest.digest()) {
            result.append(String.format("%02x", b & 0xFF));
        }
        return result.toString();
    }

    private static void move(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void makeExecutable(Path path) {
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) return;
        try {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(path);
            if (permissions.add(PosixFilePermission.OWNER_EXECUTE)) {
                Files.setPosixFilePermissions(path, permissions);
            }
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows / FAT など POSIX 権限を持たないファイルシステム
        }
    }
}
