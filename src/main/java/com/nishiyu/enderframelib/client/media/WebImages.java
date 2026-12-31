package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.EnderFrameLib;
import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.jetbrains.annotations.Nullable;

/**
 * {@code http(s)://} の画像と SVG の取得と記憶（M6e で {@code WebMediaManager} から分けた）。取得は共有のスレッドで MOD の通信の規則
 * （{@link MediaHttp}・{@link MediaSettings}）に従って行い、エンジンへ渡す答え（{@link HostImage}）にして覚える。待っていたビューの画像の口
 * （{@link McImages}）へ届いたことを知らせ、そのビューだけが画像の要素を組み直す（M6f-7G-1。以前は Minecraft のテクスチャに登録し、
 * global の固有サイズの登録簿 {@code ClientImageRegistry} から全てのビューを組み直していた）。
 *
 * <p>PNG と JPEG は取得のスレッドで画素にし、ほかの形式と SVG は中身のまま渡す（{@link ImageFile}）。覚える量は {@link ImageMemory} が抑える。</p>
 */
public final class WebImages {

    private WebImages() {}

    // 共通非同期メディアI/Oスレッドプール（無制限なスレッド生成を防止）
    private static final ExecutorService MEDIA_IO_EXECUTOR = Executors.newFixedThreadPool(4, daemonThreads("EnderFrameLib-MediaWorker-"));

    /** 画像を取り寄せるスレッドで {@code job} を動かす。 */
    static void inBackground(Runnable job) { MEDIA_IO_EXECUTOR.execute(job); }

    /** 名前に通し番号を付けた daemon のスレッドを作る（番号は作り手ごと。プロセスの static に置かない）。 */
    static java.util.concurrent.ThreadFactory daemonThreads(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return r -> {
            Thread t = new Thread(r, prefix + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
    }

    /** 画像としての SVG の本文の上限（エンジンが読む SVG の文書の上限と同じ 4 MiB）。 */
    static final int MAX_SVG_BYTES = 4 * 1024 * 1024;
    /** 1 枚の画素の数の上限（画素にすると 64 MB）。何を取り寄せるかは、サーバーのページが決める。 */
    static final long MAX_PIXELS = 4096L * 4096;
    /** 強く持つのは、ヒープの 1/16（64〜128 MB）まで。 */
    private static final ImageMemory MEMORY = new ImageMemory(Math.clamp(Runtime.getRuntime().maxMemory() / 16, 64L << 20, 128L << 20));

    /**
     * 取得済みの画像。未取得なら取りに行って null を返し、届くか失敗したら {@code onArrival} を呼ぶ（取得のスレッドから。失敗も知らせないと、
     * 待っている {@code <img>} に {@code error} が届かない）。
     * 外部の画像が無効なら null。
     */
    public static HostImage get(String url, Runnable onArrival) {
        if (url == null || url.isEmpty() || !MediaSettings.allowExternalMedia) return null;
        return MEMORY.get(url, onArrival, () -> MEDIA_IO_EXECUTOR.execute(() -> download(url)));
    }

    private static void download(String url) {
        HostImage image = null;
        String refused = null;
        try {
            image = fetch(url);
        } catch (Exception | LinkageError | OutOfMemoryError e) { // 取れない画像は描かない（しばらく取り直さない）
            if (e instanceof MediaHttp.SiteRefused r) refused = r.host;
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] web image not loaded ({}): {}", e.toString(), url);
        }
        for (Runnable waiter : MEMORY.arrived(url, image, refused)) waiter.run();
    }

    private static @Nullable HostImage fetch(String url) throws Exception {
        String direct = directLink(url);
        if (isSvgName(url)) {
            byte[] svg = MediaHttp.fetchBytes(direct, Math.min(MediaSettings.maxImageDownloadBytes, MAX_SVG_BYTES));
            return svg.length == 0 ? null : new EncodedImage(svg);
        }
        HostImage image = ImageFile.read(MediaHttp.fetchBytes(direct, MediaSettings.maxImageDownloadBytes), MAX_PIXELS);
        if (image == null) EnderFrameLib.LOGGER.warn("[EnderFrameLib] {} is not an image that can be shown, or has more than {} pixels", url, MAX_PIXELS);
        return image;
    }

    /** Google Drive の共有リンク（{@code drive.google.com/file/d/<id>/…}）を直接の取得の URL にする。それ以外はそのまま（MOD の取得の規則）。 */
    static String directLink(String url) {
        int at = url.indexOf("drive.google.com/file/d/");
        if (at < 0) return url;
        String rest = url.substring(at + "drive.google.com/file/d/".length());
        int end = 0;
        while (end < rest.length() && rest.charAt(end) != '/' && rest.charAt(end) != '?' && rest.charAt(end) != '#') end++;
        return end == 0 ? url : "https://drive.google.com/uc?export=download&id=" + rest.substring(0, end);
    }

    /** SVG の名前の URL か（パスが {@code .svg} で終わる。問い合わせ・断片は見ない。エンジンが画像を SVG と判定する規則と同じ）。 */
    static boolean isSvgName(String url) {
        return pathEndsWith(url, ".svg");
    }

    /** GIF の名前の URL か（動画だけの面のエンジンが復号の口 {@link OsVideoDecoder} へ動画として渡すので、画像としては取らない。M6f-7G-3）。 */
    static boolean isGifName(String url) {
        return pathEndsWith(url, ".gif");
    }

    private static boolean pathEndsWith(String url, String suffix) {
        if (url == null) return false;
        int end = url.length();
        int q = url.indexOf('?');
        if (q >= 0) end = q;
        int f = url.indexOf('#');
        if (f >= 0 && f < end) end = f;
        return end >= suffix.length() && url.regionMatches(true, end - suffix.length(), suffix, 0, suffix.length());
    }

    /** {@code url} を取得中か（届くか失敗するまで）。 */
    static boolean pending(String url) {
        return MEMORY.pending(url);
    }

    /**
     * {@link #get} が null を返した {@code url} の答えを、待ち手に知らせるところか（取得の途中か、{@code null} を返した直後に届いた）。失敗したものと、
     * 外部の画像が無効のときは待たない。
     */
    static boolean awaited(String url) {
        return MediaSettings.allowExternalMedia && MEMORY.expected(url);
    }

    /** 取りに行って、許すサイトの一覧で止まったホスト（転送の先のことがある。止まっていなければ null）。 */
    static @Nullable String refusedRedirect(String url) { return MEMORY.refusedHost(url); }

    /** 外部のメディアの許可が変わった: 失敗だけを忘れ、次に引かれたら取り直す。 */
    public static void forgetFailures() { MEMORY.forgetFailures(); }

    /** 資源の再読込: 失敗も含めて忘れ、次に引かれたら取り直す。 */
    public static void forget() {
        MEMORY.clear();
    }

    /** ワールドを離れた: ページが使っている画像だけを残す。 */
    public static void leaveWorld() {
        MEMORY.letGo();
    }
}
