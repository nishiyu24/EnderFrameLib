package com.nishiyu.enderframelib.client.media;

import com.sun.net.httpserver.HttpServer;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.SurfaceImage;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.platform.media.VideoDecoder;
import io.github.bulixengine.platform.media.VideoStream;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MOD のビューの画像の口（{@link McImages}。M6f-7G-1）を公開の {@code View} で確かめる: 資源パックの画像と SVG はビューごとの読み手から引いて
 * エンジンが採寸・描画する、{@code http(s)} の画像は MOD の通信の規則で 1 度だけ取り、届いたら待っていた開いているビューだけが組み直す、
 * 閉じたビューへの遅い知らせ・取得の失敗で何も壊れず取り直さない。以前は MOD の起動が global の文脈へ固有サイズの解決と SVG の取得元を
 * 入れ、全てのビューが同じ名前を同じ資源に解き、届くたびに全てのビューを組み直した。
 */
class McImagesTest {
    private static final int W = 120, H = 60;

    private boolean savedAllow;
    private boolean savedBlock;
    private Set<String> savedConfigAllowed;
    private HttpServer server;
    private final Map<String, AtomicInteger> requests = new ConcurrentHashMap<>();
    private final CountDownLatch release = new CountDownLatch(1);

    @BeforeEach
    void setUp() throws Exception {
        savedAllow = MediaSettings.allowExternalMedia;
        savedBlock = MediaSettings.blockPrivateNetworkAccess;
        savedConfigAllowed = MediaSettings.CONFIG_ALLOWED_DOMAINS;
        MediaSettings.allowExternalMedia = true;
        MediaSettings.blockPrivateNetworkAccess = false; // 試験の取得先は手元の 127.0.0.1
        MediaSettings.CONFIG_ALLOWED_DOMAINS = Set.of();
        byte[] png = png(4, 3, 0xFF00FF00), huge = png(5000, 5000, 0xFF00FF00);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            requests.computeIfAbsent(path, k -> new AtomicInteger()).incrementAndGet();
            try {
                if (path.startsWith("/slow")) release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (path.endsWith(".png") && !path.contains("missing")) {
                ex.getResponseHeaders().add("Content-Type", "image/png");
                byte[] body = path.contains("huge") ? huge : png;
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
            } else {
                ex.sendResponseHeaders(404, -1);
            }
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        release.countDown();
        server.stop(0);
        MediaSettings.allowExternalMedia = savedAllow;
        MediaSettings.blockPrivateNetworkAccess = savedBlock;
        MediaSettings.CONFIG_ALLOWED_DOMAINS = savedConfigAllowed;
    }

    private String url(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path + "?t=" + System.nanoTime();
    }

    private static byte[] png(int w, int h, int argb) throws Exception {
        java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) img.setRGB(x, y, argb);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(img, "png", out);
        return out.toByteArray();
    }

    private static View view(String body, McImages images) {
        View v = BulixEngine.html("<html><body style='margin:0;background:#fff'>" + body + "</body></html>").size(W, H)
                .clearColor(0xFFFFFFFF).images(images).build();
        images.attach(v);
        return v;
    }

    private static DOMRect rect(View v, String id) {
        AtomicReference<DOMRect> r = new AtomicReference<>();
        v.post(w -> r.set(w.getDocument().getElementById(id).getBoundingClientRect())).join();
        return r.get();
    }

    private static McImages images(java.util.function.Function<String, byte[]> pack) {
        return new McImages(new PackImages(pack), new ServerImages(), n -> n);
    }

    /** 画像の取得のスレッドが答え（か失敗）を覚えるまで待つ（条件で待つ。時刻は進めない）。 */
    private static void awaitFetched(String url) throws InterruptedException {
        for (int i = 0; i < 1000 && WebImages.pending(url); i++) Thread.sleep(10);
        assertTrue(!WebImages.pending(url), "取得が終わらない: " + url);
    }

    @Test
    void eachViewReadsResourcePackImagesThroughItsOwnReader() throws Exception {
        byte[] small = png(4, 3, 0xFFFF0000), wide = png(6, 2, 0xFF0000FF);
        byte[] svg = "<svg xmlns='http://www.w3.org/2000/svg' width='30' height='15'><rect width='30' height='15' fill='red'/></svg>"
                .getBytes(StandardCharsets.UTF_8);
        String body = "<img id='p' src='enderframelib:textures/pic.png'><img id='s' src='enderframelib:icons/b.svg'>";
        try (View a = view(body, images(name -> name.endsWith(".png") ? small : name.endsWith(".svg") ? svg : null));
             View b = view(body, images(name -> name.endsWith(".png") ? wide : null))) {
            a.frame(0, true);
            b.frame(0, true);
            assertEquals(4.0, rect(a, "p").getWidth(), 0.01, "資源パックの PNG の固有の大きさ");
            assertEquals(3.0, rect(a, "p").getHeight(), 0.01);
            assertEquals(6.0, rect(b, "p").getWidth(), 0.01, "同じ名前を別のビューは自分の読み手で解く");
            assertEquals(30.0, rect(a, "s").getWidth(), 0.01, "資源パックの SVG はエンジンが文書の寸法で読む");
            assertEquals(15.0, rect(a, "s").getHeight(), 0.01);
        }
    }

    /** サーバーのページの画像（EF11-5）: 手元に無い分だけを頼み、届いたら出て、替わったら替わる。無い画像には {@code error} が届く。 */
    @Test
    void imagesOfTheServerAppearWhenTheyArrive() throws Exception {
        byte[] local = png(4, 3, 0xFFFF0000), first = png(12, 6, 0xFF00FF00), second = png(20, 10, 0xFF0000FF);
        ServerImages server = new ServerImages(Runnable::run);
        ImageNames names = new ImageNames() {
            @Override
            public String here(String src) { return src.startsWith("pages:") ? null : src; }

            @Override
            public String atServer(String src) { return src; }

            @Override
            public String page() { return "shop"; }
        };
        McImages images = new McImages(new PackImages(name -> name.equals("mymod:local.png") ? local : null), server, names);
        List<com.nishiyu.enderframelib.network.RequestImageC2SPacket> asked = new java.util.ArrayList<>();
        try (View v = view("<img id='a' src='mymod:local.png'><img id='b' src='pages:b.png'><img id='c' src='pages:c.png'>", images)) {
            List<String> errors = new CopyOnWriteArrayList<>();
            v.post(w -> {
                for (String id : List.of("a", "b", "c")) w.getDocument().getElementById(id).addEventListener("error", e -> errors.add(id));
            }).join();
            v.frame(0, true);
            for (int t = 0; t < 4; t++) {
                server.tick(t * 50, p -> {
                    asked.add(p);
                    server.received(p.name().equals("pages:b.png") ? com.nishiyu.enderframelib.network.ImageS2CPacket.part(p.name(), first, 1, p.from())
                            : com.nishiyu.enderframelib.network.ImageS2CPacket.none(p.name(), p.from()), 0);
                });
            }
            v.frame(0.1, true);
            // 無い画像は、エンジンが裏のスレッドで読んで確かめてから error を送る。何フレーム後かは決まっていないので、ゲームと同じに進め続ける
            for (int i = 0; i < 1000 && errors.isEmpty(); i++) {
                v.frame(0.2 + i * 0.0001, true);
                Thread.sleep(5);
            }
            assertEquals(4.0, rect(v, "a").getWidth(), 0.01);
            assertEquals(12.0, rect(v, "b").getWidth(), 0.01);
            assertEquals(List.of("c"), errors);
            assertEquals(List.of("pages:b.png", "pages:c.png"), asked.stream().map(p -> p.name()).toList());
            assertTrue(server.received(com.nishiyu.enderframelib.network.ImageS2CPacket.changed("pages:b.png"), 0));
            v.invalidate().images();
            v.frame(0.3, true);
            server.tick(300, p -> server.received(com.nishiyu.enderframelib.network.ImageS2CPacket.part(p.name(), second, 2, p.from()), 0));
            v.frame(0.4, true);
            v.frame(0.5, true);
            assertEquals(20.0, rect(v, "b").getWidth(), 0.01);
        }
    }

    @Test
    void aResourcePackReloadMakesTheViewReadTheNewContents() throws Exception {
        AtomicReference<byte[]> pack = new AtomicReference<>(png(4, 3, 0xFFFF0000));
        PackImages files = new PackImages(name -> pack.get());
        McImages images = new McImages(files, new ServerImages(), n -> n);
        try (View v = view("<img id='p' src='enderframelib:textures/pic.png'>", images)) {
            v.frame(0, true);
            assertEquals(4.0, rect(v, "p").getWidth(), 0.01);
            pack.set(png(6, 2, 0xFF0000FF));
            v.frame(16, true);
            assertEquals(4.0, rect(v, "p").getWidth(), 0.01, "読み直すまでは覚えた画像のまま（描くたびに資源を読まない）");
            files.forget();
            images.resourcesReloaded(); // ClientViews#resourcesReloaded が開いている全てのビューの口へ渡す
            v.frame(32, true);
            assertEquals(6.0, rect(v, "p").getWidth(), 0.01, "資源パックを読み直したら同じ名前の新しい中身で組み直す");
            assertEquals(2.0, rect(v, "p").getHeight(), 0.01);
        }
    }

    @Test
    void anHttpImageIsFetchedOnceAndArrivesInTheOpenViewsThatAskedForIt() throws Exception {
        String url = url("/slow/a.png");
        View a = view("<img id='i' src='" + url + "'>", images(n -> null));
        View b = view("<img id='i' src='" + url + "'>", images(n -> null));
        try {
            a.frame(0, true);
            b.frame(0, true);
            double pending = rect(a, "i").getWidth();
            assertNotEquals(4.0, pending, "届くまでは固有の大きさが無い");
            b.close(); // 届く前に閉じたビューへの知らせは何もしない
            release.countDown();
            awaitFetched(url);
            assertEquals(1, requests.get("/slow/a.png").get(), "2 つのビューが待っても取得は 1 度");
            boolean arrived = false;
            for (int i = 0; i < 200 && !arrived; i++) { // 知らせ（invalidate().images()）は取得のスレッドから。届いた次のフレームで組み直す
                a.frame(16L * (i + 1), true);
                arrived = rect(a, "i").getWidth() == 4.0;
                if (!arrived) Thread.sleep(5);
            }
            assertTrue(arrived, "待っていたビューは届いた画像の固有の大きさで組み直す");
            assertEquals(3.0, rect(a, "i").getHeight(), 0.01);
            try (View c = view("<img id='i' src='" + url + "'>", images(n -> null))) {
                c.frame(0, true);
                assertEquals(4.0, rect(c, "i").getWidth(), 0.01, "後から開いたビューは覚えた画像をすぐ使う");
            }
            assertEquals(1, requests.get("/slow/a.png").get());
        } finally {
            a.close();
            b.close();
        }
    }

    @Test
    void aFailedFetchIsRememberedAndNotRetriedEveryFrame() throws Exception {
        String url = url("/missing.png");
        try (View v = view("<img id='i' src='" + url + "'>", images(n -> null))) {
            v.frame(0, true);
            awaitFetched(url);
            for (int i = 1; i <= 5; i++) v.frame(16L * i, true);
            assertEquals(1, requests.get("/missing.png").get(), "失敗した画像を描くたびに取り直さない");
            assertNull(WebImages.get(url, null));
        }
    }

    /** ページの Java が {@code <img>} を足し、届いた成否のイベントを順に書く。 */
    private static List<String> watched(View v, String url) {
        List<String> events = new CopyOnWriteArrayList<>();
        v.post(w -> {
            Element img = w.getDocument().createElement("img");
            for (String type : List.of("load", "error")) img.addEventListener(type, e -> events.add(type));
            img.setAttribute("src", url);
            w.getDocument().getBody().appendChild(img);
        }).join();
        return events;
    }

    /** {@code events} に何か届くまでフレームを進め、その後の数フレームも見る。 */
    private static void framesUntilAnEvent(View v, List<String> events) throws InterruptedException {
        long t = 100;
        for (int i = 0; i < 400 && events.isEmpty(); i++) {
            v.frame(16 * t++, true);
            if (events.isEmpty()) Thread.sleep(5);
        }
        for (int i = 0; i < 5; i++) v.frame(16 * t++, true);
    }

    /** 取得の途中は、成否を決めない。届いたら {@code load} が 1 度だけ届く（途中だと答えなければ、エンジンはすぐに {@code error} を送る）。 */
    @Test
    void anImageStillBeingFetchedIsNotReportedAsBroken() throws Exception {
        String url = url("/slow/b.png");
        try (View v = view("", images(n -> null))) {
            List<String> events = watched(v, url);
            for (int i = 0; i < 5; i++) v.frame(16L * i, true);
            assertEquals(List.of(), events, "取得の途中で成否を知らせた");
            release.countDown();
            framesUntilAnEvent(v, events);
            assertEquals(List.of("load"), events);
        }
    }

    /**
     * 取得に失敗したら、待っていたビューに {@code error} が 1 度だけ届く。覚えた失敗は、後から開いたビューにもすぐ届く。外部の画像を許さなければ、
     * 取りに行かずに {@code error} になる。
     */
    @Test
    void aFailedFetchIsReportedOnce() throws Exception {
        String url = url("/slow/missing.png");
        try (View v = view("", images(n -> null))) {
            List<String> events = watched(v, url);
            for (int i = 0; i < 5; i++) v.frame(16L * i, true);
            assertEquals(List.of(), events, "取得の途中で成否を知らせた");
            release.countDown();
            framesUntilAnEvent(v, events);
            assertEquals(List.of("error"), events);
        }
        try (View v = view("", images(n -> null))) {
            List<String> again = watched(v, url);
            framesUntilAnEvent(v, again);
            assertEquals(List.of("error"), again, "覚えた失敗");
            MediaSettings.allowExternalMedia = false;
            List<String> off = watched(v, url("/slow/c.png"));
            framesUntilAnEvent(v, off);
            assertEquals(List.of("error"), off, "外部の画像を許さない");
        }
        assertEquals(1, requests.get("/slow/missing.png").get());
        assertNull(requests.get("/slow/c.png"));
    }

    /** 映像の 1 枚だけの動画。 */
    private static final class Still implements VideoStream {
        @Override public int width() { return 4; }

        @Override public int height() { return 3; }

        @Override
        public boolean readFrame(int[] argb) {
            java.util.Arrays.fill(argb, 0xFF00FF00);
            return true;
        }

        @Override public void close() { }
    }

    /** 遠くの GIF は動画として開くので、画像の口が答えなくても、開くまでは成否を決めない。開けたら {@code load}、開けなければ {@code error}。 */
    @Test
    void aRemoteGifIsReportedByItsPlayback() throws Exception {
        for (boolean opens : new boolean[] {true, false}) {
            CountDownLatch opened = new CountDownLatch(1);
            VideoDecoder decoder = src -> {
                try {
                    opened.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return opens ? new Still() : null;
            };
            McImages images = images(n -> null);
            // MOD のビューと同じ組み立て（ClientViews）: 画像は MOD の口、動画だけをエンジンが再生
            try (BulixEngine engine = BulixEngine.builder().videoDecoder(decoder).build();
                 View v = engine.createView().size(W, H).videos(true).images(images).html("<body></body>").build()) {
                images.attach(v);
                List<String> events = watched(v, url("/anim.gif"));
                for (int i = 0; i < 5; i++) v.frame(16L * i, true);
                assertEquals(List.of(), events, "開く前に成否を知らせた");
                opened.countDown();
                framesUntilAnEvent(v, events);
                assertEquals(List.of(opens ? "load" : "error"), events);
            }
        }
        assertNull(requests.get("/anim.gif"), "画像としては取らない");
    }

    /** 画像を引いて、届くまで待つ。 */
    private static HostImage fetched(McImages images, String url) throws InterruptedException {
        images.load(url);
        awaitFetched(url);
        return images.load(url);
    }

    /** 中身のまま渡すと、エンジンの復号が済むまで、描画のスレッドが待つ。 */
    @Test
    void aWebPngArrivesAsPixels() throws Exception {
        assertInstanceOf(SurfaceImage.class, fetched(images(n -> null), url("/a.png")));
    }

    @Test
    void pagesShareThePixelsOfAPackImage() throws Exception {
        byte[] file = png(4, 3, 0xFF336699);
        AtomicInteger reads = new AtomicInteger();
        PackImages pack = new PackImages(name -> {
            reads.incrementAndGet();
            return file;
        });
        HostImage first = new McImages(pack, new ServerImages(), n -> n).load("enderframelib:textures/pic.png");
        assertEquals(first, new McImages(pack, new ServerImages(), n -> n).load("enderframelib:textures/pic.png"), "同じ配列なら、エンジンは画素を 1 組だけ持つ");
        assertEquals(1, reads.get());
    }

    @Test
    void aHugeWebImageIsRefusedBeforeItIsDecoded() throws Exception {
        assertNull(fetched(images(n -> null), url("/huge.png")), "5000×5000 は、画素にすると 100 MB");
    }

    /** エンジンの復号は、白黒の画像を明るくする。 */
    @Test
    void aGrayscalePngKeepsItsColour() throws Exception {
        java.awt.image.BufferedImage gray = new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) gray.getRaster().setSample(x, y, 0, 61);
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(gray, "png", file);
        assertEquals(0, file.toByteArray()[25], "白黒の PNG");
        try (View v = view("<img src='minecraft:textures/block/anvil.png' style='display:block'>", images(n -> file.toByteArray()))) {
            int pixel = 0xFFFFFFFF;
            for (int i = 0; i < 200 && pixel == 0xFFFFFFFF; i++) {
                v.frame(16L * i, true);
                pixel = v.pixels()[4 * W + 4];
                if (pixel == 0xFFFFFFFF) Thread.sleep(5);
            }
            assertEquals("ff3d3d3d", Integer.toHexString(pixel));
        }
    }

    @Test
    void remoteGifsAreLeftToTheVideoPlayback() {
        McImages images = images(n -> null);
        assertNull(images.load(url("/anim.gif")), "遠くの GIF は動画の再生が動かす");
        assertTrue(WebImages.isSvgName("https://e.test/a.SVG?x=1#f"));
        assertTrue(WebImages.isGifName("https://e.test/a.gif?x"));
        assertEquals(false, WebImages.isSvgName("https://e.test/a.svg.png"));
    }

    /** ページが今使っている外部の画像の合計を抑える（EF4-5）: 超えた画像は {@code error} になり、要らなくなった画像の分はまた使える。 */
    @Test
    void aPageUsesOnlySoManyWebImages() throws Exception {
        McImages images = new McImages(new PackImages(name -> null), new ServerImages(), n -> n, 2 * 4 * 3 * 4); // 4×3 の画像 2 枚
        List<String> events = new CopyOnWriteArrayList<>();
        String[] urls = {url("/a.png"), url("/b.png"), url("/c.png"), url("/d.png"), url("/e.png"), url("/f.png"), url("/g.png")};
        double[] now = {0};
        try (View v = BulixEngine.html("<div style='height:500px'></div>").size(W, H).manualTime().images(images).build()) { // 待つ時間も試験が進める
            images.attach(v);
            for (int i = 0; i < 3; i++) show(v, images, urls[i], events, now);
            assertEquals(List.of("load a", "load b", "error c"), events);
            assertTrue(images.full());
            assertEquals(2 * 48, images.bytes());

            show(v, images, urls[3], events, now);
            assertEquals(List.of("load a", "load b", "error c", "error d"), events, "断った画像に、もう 1 度は知らせない");
            WebImages.forget(); // 使わせない画像は、溢れた記憶から消えていく
            v.post(w -> v.invalidate().images()).join();
            v.frame(now[0] += 16, false);
            for (String used : List.of(urls[0], urls[1])) awaitFetched(used);
            for (int i = 0; i < 6; i++) v.frame(now[0] += McImages.RECOUNT_MS / 2, false);
            assertEquals(List.of(2, 2, 1, 1), java.util.stream.Stream.of("a", "b", "c", "d").map(n -> requests.get("/" + n + ".png").get()).toList(), "断った画像は取り直さない");
            for (int i = 0; i < 2; i++) v.post(w -> w.getDocument().querySelector("img:last-child").remove()).join();
            for (int round = 0; round < 6; round++) { // 1 枚ずつ替え続ける。使っているのは、いつも 2 枚まで
                events.clear();
                v.post(w -> w.getDocument().querySelector("img").remove()).join();
                String next = urls[new int[]{4, 5, 6, 0, 1, 4}[round]];
                show(v, images, next, events, now);
                assertEquals(List.of("load " + name(next)), events, "round " + round);
            }
            assertTrue(images.bytes() <= 2 * 48);
        }
    }

    private static String name(String url) { return url.replaceAll(".*/(\\w+)\\.png.*", "$1"); }

    /** 画像をページの終わりに足し、成否が決まるまで進める。 */
    private static void show(View v, McImages images, String url, List<String> events, double[] now) throws Exception {
        v.post(w -> {
            Element img = w.getDocument().createElement("img");
            for (String type : List.of("load", "error")) img.addEventListener(type, e -> events.add(type + " " + name(url)));
            img.setAttribute("src", url);
            w.getDocument().getBody().append(img);
            images.swapped(); // ページの見張り（PageElements）の代わり
        }).join();
        v.frame(now[0] += 16, false);
        awaitFetched(url);
        for (int i = 0; i < 6; i++) v.frame(now[0] += McImages.RECOUNT_MS / 2, false);
    }
}
