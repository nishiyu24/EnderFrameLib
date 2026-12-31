package com.nishiyu.enderframelib.client.media;

import com.sun.net.httpserver.HttpServer;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.platform.media.VideoDecoder;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ページの画像・動画が、プレイヤーの設定のせいで出ないことに気付き、許したらページを読み直さずに出す（EF5-3）。 */
class RefusedMediaTest {
    private boolean external, ytDlp, blockPrivate;
    private Set<String> sites;
    private HttpServer server;

    @BeforeEach
    void remember() throws Exception {
        external = MediaSettings.allowExternalMedia;
        ytDlp = MediaSettings.allowYtDlp;
        blockPrivate = MediaSettings.blockPrivateNetworkAccess;
        sites = MediaSettings.CONFIG_ALLOWED_DOMAINS;
        allow(false, false);
        MediaSettings.blockPrivateNetworkAccess = false; // 試験の取得先は手元の 127.0.0.1
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        BufferedImage green = new BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 12; i++) green.setRGB(i % 4, i / 4, 0x00FF00);
        javax.imageio.ImageIO.write(green, "png", png);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            if (path.startsWith("/moved")) {
                ex.getResponseHeaders().add("Location", "http://localhost:" + server.getAddress().getPort() + "/pic.png");
                ex.sendResponseHeaders(302, -1);
            } else if (path.startsWith("/pic")) {
                ex.sendResponseHeaders(200, png.size());
                ex.getResponseBody().write(png.toByteArray());
            } else {
                ex.sendResponseHeaders(404, -1);
            }
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void restore() {
        server.stop(0);
        MediaSettings.allowExternalMedia = external;
        MediaSettings.allowYtDlp = ytDlp;
        MediaSettings.blockPrivateNetworkAccess = blockPrivate;
        MediaSettings.CONFIG_ALLOWED_DOMAINS = sites;
    }

    private static void allow(boolean external, boolean ytDlp, String... sites) {
        MediaSettings.allowExternalMedia = external;
        MediaSettings.allowYtDlp = ytDlp;
        MediaSettings.CONFIG_ALLOWED_DOMAINS = Set.of(sites);
    }

    private String url(String path) { return "http://127.0.0.1:" + server.getAddress().getPort() + path + "?t=" + System.nanoTime(); }

    private static View view(String body, McImages images, VideoDecoder videos) {
        View v = BulixEngine.builder().videoDecoder(videos).build().createView().size(40, 40).videos(true).images(images)
                .html("<body style='margin:0;background:#fff'>" + body + "</body>").build();
        images.attach(v);
        v.load("<body style='margin:0;background:#fff'>" + body + "</body>"); // 結んだ後の文書から見る（ゲームと同じ）
        return v;
    }

    private static void framesUntil(View v, BooleanSupplier done, String what) throws InterruptedException { framesUntil(v, true, done, what); }

    private static void framesUntil(View v, boolean force, BooleanSupplier done, String what) throws InterruptedException {
        for (int i = 0; i < 1000; i++) {
            v.frame((force ? 0 : 30_000) + 16L * i, force);
            if (done.getAsBoolean()) return;
            Thread.sleep(5);
        }
        throw new AssertionError(what);
    }

    private static int pixel(View v) { return v.pixels()[2 * v.pixelWidth() + 2] & 0xFFFFFF; }

    @Test
    @DisplayName("外部のメディアを切っている間は、画像のサイトを挙げる。<img> でも背景でも、同じサイトは 1 度")
    void aSiteIsNamedWhileExternalMediaIsOff() {
        assertEquals(new Refusal(RefusalReason.SITE, "example.com"), Refusal.ofImage("https://Example.COM./a.png"));
        assertEquals(new Refusal(RefusalReason.SITE, "example.com"), Refusal.ofVideo("https://example.com/a.mp4"));
        McImages images = new McImages(new PackImages(n -> null), new ServerImages(), n -> n);
        try (View v = view("<img src='https://example.com/a.png'><img src='https://example.com/b.gif'>"
                + "<div style='width:9px;height:9px;background:url(https://cdn.test/c.png)'></div><img src='mymod:none.png'>", images, VideoDecoder.UNSUPPORTED)) {
            v.frame(0, true);
            v.frame(16, true);
            assertEquals(Set.of(new Refusal(RefusalReason.SITE, "example.com"), new Refusal(RefusalReason.SITE, "cdn.test")), Set.copyOf(images.refused().found()));
        }
    }

    @Test
    @DisplayName("許しているサイトの画像が無い・壊れているのは、設定では直らないので挙げない")
    void brokenImagesAreNotTheSettingsFault() throws Exception {
        allow(true, false);
        assertNull(Refusal.ofImage("https://example.com/a.png"));
        McImages images = new McImages(new PackImages(n -> null), new ServerImages(), n -> n);
        String missing = url("/missing.png");
        try (View v = view("<img src='" + missing + "'>", images, VideoDecoder.UNSUPPORTED)) {
            v.frame(0, true);
            framesUntil(v, () -> !WebImages.pending(missing) && !WebImages.awaited(missing), "取得が終わらない");
            for (int i = 0; i < 3; i++) v.frame(9000 + i, true);
            assertEquals(List.of(), images.refused().found());
        }
        allow(true, false, "example.com");
        assertNull(Refusal.ofImage("https://img.example.com/a.png"), "サブドメインも許している");
        assertEquals(new Refusal(RefusalReason.SITE, "example.org"), Refusal.ofImage("https://example.org/a.png"));
    }

    @Test
    @DisplayName("名前に使えない文字や、サイトの無い URL は挙げない")
    void onlyPlainNamesAreShown() {
        for (String src : List.of("https:///a.png", "https://a_b.test/x.png", "https://例.test/x.png", "https://[::1]/x.png", "https://a b/x", "http://"))
            assertNull(Refusal.ofImage(src), src);
    }

    @Test
    @DisplayName("許したサイトが一覧に無いサイトへ転送したら、転送の先を挙げる。許すと、ページを読み直さずに映る")
    void theRedirectTargetIsNamedAndShownOnceAllowed() throws Exception {
        allow(true, false, "127.0.0.1");
        McImages images = new McImages(new PackImages(n -> null), new ServerImages(), n -> n);
        try (View v = view("<img src='" + url("/moved") + "' style='display:block;width:20px;height:20px'>", images, VideoDecoder.UNSUPPORTED)) {
            framesUntil(v, () -> !images.refused().found().isEmpty(), "転送の先に気付かない");
            assertEquals(List.of(new Refusal(RefusalReason.SITE, "localhost")), images.refused().found());
            for (int i = 0; i < 20; i++) v.frame(20_000 + 16L * i, false);
            assertEquals(0xFFFFFF, pixel(v));
            allow(true, false, "127.0.0.1", "localhost");
            WebImages.forgetFailures();
            images.allowanceChanged();
            framesUntil(v, false, () -> pixel(v) == 0x00FF00, "許しても映らない"); // 描き直しを強いると、それだけで引き直す
            assertEquals(List.of(), images.refused().found());
        }
    }

    @Test
    @DisplayName("開けなかった <video> のサイトを挙げ、許すと開き直す")
    void aVideoIsNamedAndOpenedAgainOnceAllowed() throws Exception {
        List<String> opened = new java.util.concurrent.CopyOnWriteArrayList<>();
        VideoDecoder decoder = src -> {
            opened.add(src);
            return null;
        };
        McImages images = new McImages(new PackImages(n -> null), new ServerImages(), n -> n);
        try (View v = view("<video src='https://media.test/a.mp4' style='display:block;width:20px;height:20px'></video>", images, decoder)) {
            framesUntil(v, () -> !images.refused().found().isEmpty(), "動画に気付かない");
            assertEquals(List.of(new Refusal(RefusalReason.SITE, "media.test")), images.refused().found());
            int before = opened.size();
            allow(true, false, "media.test");
            images.allowanceChanged();
            framesUntil(v, () -> opened.size() > before, "許しても開き直さない");
            for (int i = 0; i < 5; i++) v.frame(20_000 + 16L * i, true);
            assertEquals(List.of(), images.refused().found(), "許したサイトの動画が開けないのは、設定のせいではない");
        }
    }

    @Test
    @DisplayName("YouTube は、足りない許しがあれば 1 つにまとめて挙げ、全て許して失敗したときは別に挙げる")
    void youTubeNeedsEveryPermission() {
        String video = "https://www.youtube.com/watch?v=refused" + System.nanoTime();
        Refusal off = new Refusal(RefusalReason.YOUTUBE, "youtube.com");
        assertEquals(off, Refusal.ofVideo(video));
        allow(true, false);
        assertEquals(off, Refusal.ofVideo(video));
        allow(true, true, "youtube.com");
        assertEquals(off, Refusal.ofVideo(video), "動画を流すサイトが一覧に無い");
        allow(true, true, "youtube.com", "googlevideo.com");
        assertNull(Refusal.ofVideo(video), "まだ尋ねていない");
        // yt-dlp を置けない所に頼んで失敗させる（取得は断る）
        YtDlpResolver.resolve(video, u -> true, new java.io.File(System.getProperty("java.io.tmpdir"), "ef-no-ytdlp-" + System.nanoTime()), new NoFetch(), () -> true);
        assertEquals(new Refusal(RefusalReason.YOUTUBE_FAILED, "youtube.com"), Refusal.ofVideo(video));
        assertEquals(new Refusal(RefusalReason.SITE, "img.youtube.com"), refusedThumbnail(), "サンプルの絵は、ただの画像");
    }

    private static Refusal refusedThumbnail() {
        allow(false, false);
        return Refusal.ofImage("https://img.youtube.com/vi/x/0.jpg");
    }

    /** 何も取れない口。 */
    private static final class NoFetch implements io.github.bulixengine.host.HttpFetcher {
        @Override public boolean isUrlAllowed(String url) { return false; }

        @Override public byte[] fetchBytes(String url, long max) throws java.io.IOException { throw new java.io.IOException("off"); }

        @Override public byte[] fetchBytesFromTrustedHosts(String url, long max, Set<String> hosts) throws java.io.IOException { throw new java.io.IOException("off"); }

        @Override public void downloadFromTrustedHosts(String url, long max, Set<String> hosts, java.nio.file.Path target) throws java.io.IOException { throw new java.io.IOException("off"); }

        @Override public void streamRange(String url, long max, String range, StreamConsumer consumer) throws java.io.IOException { throw new java.io.IOException("off"); }
    }
}
