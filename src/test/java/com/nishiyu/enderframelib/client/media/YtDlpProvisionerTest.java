package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.HttpFetcher;
import io.github.bulixengine.host.NetworkPolicy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * yt-dlp の自動配置が、同意ゲート・SHA-256 検証・失敗時の後始末を守ることを固定する。
 * 実ネットワークへは出ず、ローカル HTTP サーバーを公式リリースに見立てる。
 */
public class YtDlpProvisionerTest {

    private static final byte[] BINARY = "fake yt-dlp binary".getBytes(StandardCharsets.UTF_8);
    private static final String BINARY_HASH = sha256Hex(BINARY);
    private static final String BAD_HASH = "0".repeat(64);

    @TempDir
    Path tempDir;

    private HttpServer server;
    private String baseUrl;
    private final HttpFetcher client = HttpFetcher.create(NetworkPolicy.permissive());
    private volatile boolean allowExternal;
    private volatile boolean allowYtDlp;

    @BeforeEach
    void setUp() throws Exception {

        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0);
        server.createContext("/yt-dlp.exe", exchange -> respond(exchange, 200, BINARY));
        server.createContext("/SHA2-256SUMS", exchange -> respond(exchange, 200,
                (BINARY_HASH + "  yt-dlp.exe\n").getBytes(StandardCharsets.UTF_8)));
        server.createContext("/mismatched-sums", exchange -> respond(exchange, 200,
                (BAD_HASH + "  yt-dlp.exe\n").getBytes(StandardCharsets.UTF_8)));
        server.createContext("/missing-sums", exchange -> respond(exchange, 200,
                ("not-a-hash  another-file.exe\n").getBytes(StandardCharsets.UTF_8)));
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) server.stop(0);
    }

    @Test
    @DisplayName("SHA2-256SUMS は資産名の完全一致で読み、コメントや別名を拾わない")
    void parsesChecksumsByExactAssetName() {
        String sums = "\uFEFF# generated\n"
                + "a".repeat(64) + "  yt-dlp.exe\n"
                + "b".repeat(64) + " *yt-dlp_linux\n"
                + "not-a-hash  yt-dlp\n";

        assertEquals("a".repeat(64), YtDlpProvisioner.parseChecksum(sums, "yt-dlp.exe"));
        assertEquals("b".repeat(64), YtDlpProvisioner.parseChecksum(sums, "yt-dlp_linux"));
        assertNull(YtDlpProvisioner.parseChecksum(sums, "yt-dlp"));
        assertNull(YtDlpProvisioner.parseChecksum(null, "yt-dlp.exe"));
    }

    @Test
    @DisplayName("検証済みのバイナリだけを最終パスへ配置する")
    void installsVerifiedBinary() throws IOException {
        Path target = tempDir.resolve("enderframelib").resolve("yt-dlp.exe");

        install(target, "/SHA2-256SUMS");

        assertTrue(Files.isRegularFile(target));
        assertArrayEquals(BINARY, Files.readAllBytes(target));
    }

    @Test
    @DisplayName("チェックサム不一致なら実行ファイルを残さず、一時ファイルも消す")
    void rejectsChecksumMismatch() throws IOException {
        Path target = tempDir.resolve("enderframelib").resolve("yt-dlp.exe");

        assertThrows(IOException.class, () -> install(target, "/mismatched-sums"));

        assertFalse(Files.exists(target));
        try (Stream<Path> entries = Files.list(target.getParent())) {
            assertTrue(entries.noneMatch(path -> path.getFileName().toString().endsWith(".part")),
                    "検証に失敗した .part を残さないこと");
        }
    }

    @Test
    @DisplayName("チェックサム一覧に資産が無ければ配置しない")
    void rejectsMissingChecksumEntry() {
        Path target = tempDir.resolve("enderframelib").resolve("yt-dlp.exe");

        assertThrows(IOException.class, () -> install(target, "/missing-sums"));

        assertFalse(Files.exists(target));
    }

    @Test
    @DisplayName("同意ゲートが片方でも無効なら配置せず、有効なら自動配置する")
    void ensureAvailableHonorsConsentGate() throws IOException {
        FakeReleases releases = new FakeReleases("first");
        allowExternal = false;
        allowYtDlp = true;

        assertNull(YtDlpProvisioner.ensureAvailable(tempDir.toFile(), releases, () -> allowExternal && allowYtDlp));
        assertEquals(0, releases.sums + releases.downloads, "外部メディアが無効ならダウンロードしないこと");

        allowExternal = true;
        File installed = YtDlpProvisioner.ensureAvailable(tempDir.toFile(), releases, () -> allowExternal && allowYtDlp);

        assertNotNull(installed);
        assertEquals(1, releases.downloads);
        assertEquals(YtDlpProvisioner.assetForCurrentPlatform().fileName(), installed.getName());
        assertArrayEquals(releases.binary, Files.readAllBytes(installed.toPath()));
    }

    @Test
    @DisplayName("文書に書いた <ゲームのフォルダ>/enderframelib/ に手で置いたファイルを使う（EF5-4）")
    void aFileInTheDocumentedFolderIsUsed() throws IOException {
        Path documented = tempDir.resolve("enderframelib").resolve(YtDlpProvisioner.assetForCurrentPlatform().fileName());
        Files.createDirectories(documented.getParent());
        Files.write(documented, BINARY);
        FakeReleases releases = new FakeReleases("official");
        assertEquals(documented.toFile(), YtDlpProvisioner.ensureAvailable(MediaSettings.dataDirectory(tempDir.toFile()), releases, () -> true));
        assertEquals(0, releases.sums + releases.downloads);
    }

    private static final long DAY = 24 * 3_600_000L, HOUR = 3_600_000L;
    private long now = 1_700_000_000_000L;

    private YtDlpProvisioner.Refresh refresh(FakeReleases releases) { return YtDlpProvisioner.refreshAfterFailure(tempDir.toFile(), releases, () -> true, () -> now, now); }

    private String placedText() throws IOException { return Files.readString(YtDlpProvisioner.binaryPath(tempDir.toFile())); }

    /** EnderFrameLib が今置く。 */
    private FakeReleases placed(String text) {
        FakeReleases releases = new FakeReleases(text);
        assertNotNull(YtDlpProvisioner.ensureAvailable(tempDir.toFile(), releases, () -> true, () -> now));
        releases.sums = releases.downloads = 0;
        return releases;
    }

    @Test
    @DisplayName("ゲームの起動では、無ければ置き、1 日に 1 度まで確かめて、動画を開く前に新しいリリースに取り直す（EF5-4）")
    void theFileIsBroughtUpToDateWhenTheGameStarts() throws IOException {
        FakeReleases releases = new FakeReleases("old");
        startGame(releases, false);
        assertEquals(0, releases.sums, "許していない");
        startGame(releases, true);
        assertEquals("old", placedText());
        assertEquals(1, releases.sums, "置いたばかりのものを、確かめ直さない");
        releases.release("new");
        now += DAY - 1;
        startGame(releases, true);
        assertEquals(1, releases.sums, "今日はもう確かめた");
        now += 1;
        startGame(releases, false);
        assertEquals(1, releases.sums, "許しを切った");
        startGame(releases, true);
        assertEquals("new", placedText());
        now += DAY;
        releases.offline = true;
        startGame(releases, true);
        assertEquals("new", placedText(), "網が無ければ、前のファイルのまま");

        Files.writeString(YtDlpProvisioner.binaryPath(tempDir.toFile()), "mine");
        releases.offline = false;
        releases.sums = 0;
        now += DAY;
        startGame(releases, true);
        assertEquals("mine", placedText());
        assertEquals(0, releases.sums, "利用者のファイル");
    }

    private void startGame(FakeReleases releases, boolean allowed) { YtDlpProvisioner.prepare(tempDir.toFile(), releases, () -> allowed, () -> now); }

    @Test
    @DisplayName("起動の後に解けなくなったら、1 時間に 1 度まで確かめて取り直す。同じなら本体は取らない（EF5-4）")
    void anOldFileIsReplacedAfterAFailure() throws IOException {
        FakeReleases releases = placed("old");
        releases.release("new");
        now += HOUR - 1;
        assertEquals(YtDlpProvisioner.Refresh.KEPT, refresh(releases));
        assertEquals(0, releases.sums, "1 時間たつまでは尋ねない");
        now += 1;
        assertEquals(YtDlpProvisioner.Refresh.REPLACED, refresh(releases));
        assertEquals("new", placedText());

        releases.sums = releases.downloads = 0;
        now += HOUR;
        assertEquals(YtDlpProvisioner.Refresh.KEPT, refresh(releases), "もう一番新しい");
        now += HOUR - 1;
        assertEquals(YtDlpProvisioner.Refresh.KEPT, refresh(releases));
        assertEquals(1, releases.sums, "確かめた時刻から 1 時間");
        assertEquals(0, releases.downloads, "同じ中身は取らない");
        releases.release("newer");
        now += 1;
        assertEquals(YtDlpProvisioner.Refresh.REPLACED, refresh(releases), "確かめた後も、EnderFrameLib のファイルのまま");
    }

    @Test
    @DisplayName("利用者が置いたファイルと、EnderFrameLib のものを置き換えたファイルは、取り直さない（EF5-4）")
    void aFileFromThePlayerIsNeverReplaced() throws IOException {
        Path file = YtDlpProvisioner.binaryPath(tempDir.toFile());
        FakeReleases releases = new FakeReleases("new");
        Files.writeString(file, "mine");
        assertEquals(YtDlpProvisioner.Refresh.NOT_OURS, refresh(releases));

        Files.delete(file);
        releases = placed("old");
        releases.release("new");
        Files.writeString(file, "mine");
        now += 9 * DAY;
        assertEquals(YtDlpProvisioner.Refresh.NOT_OURS, refresh(releases));
        assertEquals("mine", placedText());
        assertEquals(0, releases.sums, "尋ねもしない");
    }

    @Test
    @DisplayName("取り直しに失敗したら前のファイルを残し、1 分は取りに行かない。直れば取り直す（EF5-4）")
    void aFailedReplacementKeepsTheOldFile() throws IOException {
        FakeReleases releases = placed("old");
        releases.release("new");
        now += DAY;
        releases.offline = true;
        assertEquals(YtDlpProvisioner.Refresh.KEPT, refresh(releases));
        now += 59_000;
        assertEquals(YtDlpProvisioner.Refresh.KEPT, refresh(releases));
        assertEquals(1, releases.sums);
        now += 1_000;
        releases.offline = false;
        releases.broken = true;
        assertEquals(YtDlpProvisioner.Refresh.KEPT, refresh(releases), "中身が一覧と違う");
        assertEquals("old", placedText());
        now += 60_000;
        releases.broken = false;
        assertEquals(YtDlpProvisioner.Refresh.REPLACED, refresh(releases));
        assertEquals("new", placedText());
    }

    @Test
    @DisplayName("並べた動画が一斉に失敗しても、取り直すのは 1 度（EF5-4）")
    void videosThatFailTogetherShareOneReplacement() {
        FakeReleases releases = placed("old");
        releases.release("new");
        now += DAY;
        long since = now;
        now += 5_000; // 解けないと分かるまで
        for (int i = 0; i < 4; i++) assertEquals(YtDlpProvisioner.Refresh.REPLACED, YtDlpProvisioner.refreshAfterFailure(tempDir.toFile(), releases, () -> true, () -> now, since));
        assertEquals(1, releases.downloads);
        assertEquals(YtDlpProvisioner.Refresh.KEPT, refresh(releases), "新しいファイルで解けなかった動画は、もう待たない");
    }

    @Test
    @DisplayName("許しを切った後は、取り直さない。時計が戻っても、確かめられなくならない（EF5-4）")
    void theConsentAndTheClockAreChecked() {
        FakeReleases releases = placed("old");
        releases.release("new");
        now += DAY;
        assertEquals(YtDlpProvisioner.Refresh.KEPT, YtDlpProvisioner.refreshAfterFailure(tempDir.toFile(), releases, () -> false, () -> now, now));
        assertEquals(0, releases.sums);
        now -= 100 * DAY;
        assertEquals(YtDlpProvisioner.Refresh.REPLACED, YtDlpProvisioner.refreshAfterFailure(tempDir.toFile(), releases, () -> true, () -> now, Long.MAX_VALUE));
    }

    private void install(Path target, String sums) throws IOException {
        Set<String> local = Set.of("127.0.0.1");
        YtDlpProvisioner.place(client, target, YtDlpProvisioner.latestHash(client, "yt-dlp.exe", baseUrl + sums, local), baseUrl + "/yt-dlp.exe", local, System::currentTimeMillis);
    }

    @Test
    @DisplayName("公式ダウンロード先は GitHub の配布ホストだけに固定されている")
    void officialDownloadHostsAreFixed() {
        assertTrue(YtDlpProvisioner.CHECKSUMS_URL.startsWith(
                "https://github.com/yt-dlp/yt-dlp/releases/latest/download/"));
        assertTrue(YtDlpProvisioner.DOWNLOAD_HOSTS.contains("github.com"));
        assertTrue(YtDlpProvisioner.DOWNLOAD_HOSTS.contains("release-assets.githubusercontent.com"));
        assertFalse(YtDlpProvisioner.DOWNLOAD_HOSTS.contains("localhost"));
        assertFalse(YtDlpProvisioner.DOWNLOAD_HOSTS.contains("127.0.0.1"));
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            StringBuilder result = new StringBuilder(64);
            for (byte b : digest.digest(bytes)) {
                result.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
            }
            return result.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void respond(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
        exchange.close();
    }
}
