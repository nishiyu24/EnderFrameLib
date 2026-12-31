package com.nishiyu.enderframelib.client.media;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * メディア取得の SSRF 防御（REFACTORING_PLAN Phase 0 / 監査 2026-10-25）。
 *
 * <p>リダイレクト先は {@link MediaSettings#isUrlSafe} を通ってから辿られる。ここでは
 * 「リダイレクト先として現れ得る URL 表記」がすべて遮断されること、取得が検証済み IP へ
 * 直接接続する共通クライアントに一本化されていることを固定する（動画も同じクライアントの範囲取得で読む。M6i）。
 * :core の取得口（公開の {@code HttpFetcher}。エンティティの {@code SafeHttpClient}）の形は :core の {@code SafeFetchSourceTest} が見る（M6a-2・M6f-7G-4）。</p>
 */
public class MediaRedirectTest {

    private static final Path SOURCE = Path.of("src/main/java/com/nishiyu/enderframelib/client/media/WebImages.java");
    private static final Path YT_DLP_SOURCE = Path.of("src/main/java/com/nishiyu/enderframelib/client/media/YtDlpProvisioner.java");
    private static final Path CLIENT_INIT_SOURCE = Path.of("src/main/java/com/nishiyu/enderframelib/client/boot/EnderFrameClientInit.java");

    private boolean savedBlock;
    private boolean savedAllow;
    private Set<String> savedConfigAllowed;

    @BeforeEach
    void setUp() {
        savedBlock = MediaSettings.blockPrivateNetworkAccess;
        savedAllow = MediaSettings.allowExternalMedia;
        savedConfigAllowed = MediaSettings.CONFIG_ALLOWED_DOMAINS;
        MediaSettings.blockPrivateNetworkAccess = true;
        MediaSettings.allowExternalMedia = true;
        MediaSettings.ALLOWED_DOMAINS.clear();
        MediaSettings.CONFIG_ALLOWED_DOMAINS = Set.of();
    }

    @AfterEach
    void tearDown() {
        MediaSettings.blockPrivateNetworkAccess = savedBlock;
        MediaSettings.allowExternalMedia = savedAllow;
        MediaSettings.CONFIG_ALLOWED_DOMAINS = savedConfigAllowed;
    }

    @Test
    @DisplayName("リダイレクト先がループバック・プライベート・リンクローカルの IP リテラルなら遮断される")
    void privateRedirectTargetsAreRejected() {
        List<String> targets = List.of(
                "http://127.0.0.1/admin",
                "http://127.0.0.1:25565/",
                "http://localhost/secret",
                "http://10.0.0.5/a.png",
                "http://172.16.0.1/a.png",
                "http://192.168.1.1/router.png",
                "http://169.254.169.254/latest/meta-data/",
                "http://0.0.0.0/",
                "http://[::1]/",
                "http://[::ffff:127.0.0.1]/",
                "http://[fe80::1]/",
                "http://internal.local/x",
                "http://service.internal/x");
        for (String target : targets) {
            assertFalse(MediaSettings.isUrlSafe(target), "遮断されるべき: " + target);
        }
    }

    @Test
    @DisplayName("IPv4 の別表記（10 進整数・16 進・8 進・省略形）のループバックも遮断される")
    void obfuscatedLoopbackIsRejected() {
        for (String target : List.of(
                "http://2130706433/",      // 127.0.0.1 の 10 進
                "http://0x7f000001/",      // 16 進
                "http://017700000001/",    // 8 進
                "http://127.1/"            // 省略形 （Java は 0177.0.0.1 を 10 進の 177.0.0.1 と読むので、8 進の個別表記は対象外）
        )) {
            assertFalse(MediaSettings.isUrlSafe(target), "遮断されるべき: " + target);
        }
    }

    @Test
    @DisplayName("http(s) 以外のスキームと、ホストの無い相対 Location は遮断される")
    void nonHttpAndRelativeLocationsAreRejected() {
        for (String target : List.of(
                "file:///etc/passwd", "ftp://example.com/a.png", "jar:file:/x.jar!/a", "gopher://example.com/",
                "/relative/path.png", "//no-scheme.example.com/a.png", "", "   ")) {
            assertFalse(MediaSettings.isUrlSafe(target), "遮断されるべき: " + target);
        }
        assertFalse(MediaSettings.isUrlSafe(null));
    }

    @Test
    @DisplayName("外部メディアを無効にすると、安全な見た目の URL でも遮断される")
    void externalMediaSwitchBlocksEverything() {
        MediaSettings.allowExternalMedia = false;
        assertFalse(MediaSettings.isUrlSafe("https://example.com/a.png"));
    }

    @Test
    @DisplayName("許可ドメインを設定すると、そのサブドメイン以外へのリダイレクトは遮断される")
    void allowedDomainsRestrictRedirectTargets() {
        MediaSettings.ALLOWED_DOMAINS.add("example.com");
        try {
            assertFalse(MediaSettings.isUrlSafe("https://evil.test/a.png"));
            assertFalse(MediaSettings.isUrlSafe("https://notexample.com/a.png"));
            assertFalse(MediaSettings.isUrlSafe("https://example.com.evil.test/a.png"));
        } finally {
            MediaSettings.ALLOWED_DOMAINS.clear();
        }
    }

    /** IPv6 のユニークローカル（fc00::/7）は {@code isSiteLocalAddress} に含まれず、現状は素通りする。 */
    @Test
    @DisplayName("IPv6 ユニークローカル（fc00::/7）宛てのリダイレクトも遮断される")
    void uniqueLocalIpv6IsRejected() {
        for (String target : List.of("http://[fd00::1]/", "http://[fc00::1]/", "http://[fdff:ffff::1]/")) {
            assertFalse(MediaSettings.isUrlSafe(target), "遮断されるべき: " + target);
        }
    }

    @Test
    @DisplayName("画像・SVG の取得は検証済み IP へ接続する共通クライアントだけを使う")
    void mediaDownloadsUsePinnedSafeClient() throws IOException {
        String source = Files.readString(SOURCE);
        // 画像と SVG は 1 つの取得（M6f-7G-1）
        String fetch = source.substring(source.indexOf("HostImage fetch("), source.indexOf("static String directLink"));
        assertTrue(fetch.contains("isSvgName(url)"), "SVG とラスタの画像を同じ取得で分ける");
        assertEquals(2, fetch.split("MediaHttp.fetchBytes", -1).length - 1, "画像も SVG も MediaHttp（公開の取得の口 HttpFetcher）経由で取得すること");
        assertFalse(source.contains("openConnection"), "画像・SVG の取得に openConnection を使わないこと");
    }

    @Test
    @DisplayName("yt-dlp の自動配置は両方の同意設定が揃ったときだけ始まり、取得元は固定ホストに限る")
    void ytDlpProvisioningIsGatedAndPinned() throws IOException {
        String init = Files.readString(CLIENT_INIT_SOURCE);
        assertTrue(init.contains("engineReady.thenRun(OsVideoDecoder::prepareYtDlp)"), "ゲームの起動で、エンジンの準備の後に始めること");
        assertTrue(init.contains("OsVideoDecoder.prepareYtDlp()"), "設定で許したときに始めること");
        boolean external = MediaSettings.allowExternalMedia, ytDlp = MediaSettings.allowYtDlp;
        try {
            for (int i = 0; i < 4; i++) {
                MediaSettings.allowExternalMedia = (i & 1) != 0;
                MediaSettings.allowYtDlp = (i & 2) != 0;
                assertEquals(i == 3, MediaSettings.ytDlpEnabled(), "外部メディアと yt-dlp の両方が有効なときだけ");
            }
        } finally {
            MediaSettings.allowExternalMedia = external;
            MediaSettings.allowYtDlp = ytDlp;
        }

        String provisioner = Files.readString(YT_DLP_SOURCE);
        assertTrue(provisioner.contains("client.fetchBytesFromTrustedHosts"),
                "チェックサム取得は固定ホスト用の安全なクライアントを使うこと");
        assertTrue(provisioner.contains("client.downloadFromTrustedHosts"),
                "本体取得は固定ホスト用の安全なクライアントを使うこと");
        assertTrue(provisioner.contains("SHA2-256SUMS"), "公式チェックサムと照合すること");
        assertFalse(provisioner.contains("openConnection"), "自動配置に自動追従の HTTP クライアントを使わないこと");
    }
}
