package com.nishiyu.enderframelib.client.media;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.SurfaceImage;

import java.io.ByteArrayInputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@code http(s)://} の画像と SVG の取得と記憶（M6e で {@code WebMediaManager} から分けた）。取得は共有のスレッドで MOD の通信の規則
 * （{@link MediaHttp}・{@link MediaSettings}）に従って行い、エンジンへ渡す答え（{@link HostImage}）にして覚える。待っていたビューの画像の口
 * （{@link McImages}）へ届いたことを知らせ、そのビューだけが画像の要素を組み直す（M6f-7G-1。以前は Minecraft のテクスチャに登録し、
 * global の固有サイズの登録簿 {@code ClientImageRegistry} から全てのビューを組み直していた）。
 *
 * <p>ラスタの画像は取得のスレッドで復号した画素（{@link SurfaceImage}。PNG 以外で Minecraft の復号器が読めない形式はファイルの中身のまま
 * {@link EncodedImage} で渡し、エンジンが復号する）、SVG の名前の URL は中身（{@link EncodedImage}。エンジンが描く大きさでラスタライズする）。
 * 取得に失敗した URL は覚えて取り直さない（同じ文書を描くたびに取り直さない）。</p>
 */
public final class WebImages {

    private WebImages() {}

    // 共通非同期メディアI/Oスレッドプール（無制限なスレッド生成を防止）
    private static final ExecutorService MEDIA_IO_EXECUTOR = Executors.newFixedThreadPool(4, daemonThreads("EnderFrameLib-MediaWorker-"));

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
    private static final int MAX_CACHED_IMAGES = 256;
    private static final HostImage FAILED = new EncodedImage(new byte[] {0});

    /** URL → 答え（取得に失敗したものは {@link #FAILED}）。 */
    private static final Map<String, HostImage> CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, HostImage>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, HostImage> eldest) {
                    return size() > MAX_CACHED_IMAGES;
                }
            });
    /** 取得中の URL → 届いたら知らせる待ち手（ビューの画像の口。同じ待ち手は 1 度だけ）。 */
    private static final ConcurrentHashMap<String, Set<Runnable>> WAITING = new ConcurrentHashMap<>();

    /**
     * 取得済みの画像。未取得なら取りに行って null を返し、届くか失敗したら {@code onArrival} を呼ぶ（取得のスレッドから。失敗も知らせないと、
     * 待っている {@code <img>} に {@code error} が届かない）。
     * 外部の画像が無効なら null。
     */
    public static HostImage get(String url, Runnable onArrival) {
        if (url == null || url.isEmpty() || !MediaSettings.allowExternalMedia) return null;
        HostImage cached = CACHE.get(url);
        if (cached != null) return cached == FAILED ? null : cached;
        boolean[] started = {false};
        WAITING.compute(url, (k, waiters) -> {
            if (waiters == null) {
                waiters = ConcurrentHashMap.newKeySet();
                started[0] = true;
            }
            if (onArrival != null) waiters.add(onArrival);
            return waiters;
        });
        if (started[0]) MEDIA_IO_EXECUTOR.submit(() -> download(url));
        return null;
    }

    private static void download(String url) {
        HostImage answer = FAILED;
        try {
            answer = fetch(url);
        } catch (Exception | LinkageError ignored) {
            // 取れない画像は描かない（失敗を覚えて取り直さない）
        }
        CACHE.put(url, answer == null ? FAILED : answer);
        Set<Runnable> waiters = WAITING.remove(url);
        if (waiters == null) return;
        for (Runnable r : waiters) r.run();
    }

    private static HostImage fetch(String url) throws Exception {
        String direct = directLink(url);
        if (isSvgName(url)) {
            byte[] bytes = MediaHttp.fetchBytes(direct, Math.min(MediaSettings.maxImageDownloadBytes, MAX_SVG_BYTES));
            return bytes.length == 0 ? null : new EncodedImage(bytes);
        }
        byte[] bytes = MediaHttp.fetchBytes(direct, MediaSettings.maxImageDownloadBytes);
        if (bytes.length == 0) return null;
        return decode(bytes);
    }

    /**
     * ラスタの画像の中身 {@code bytes} を答えにする: Minecraft の復号器（PNG）で読めれば画素、読めなければ中身のまま（エンジンの復号器が
     * JPEG・GIF などを読む）。
     */
    /** Google Drive の共有リンク（{@code drive.google.com/file/d/<id>/…}）を直接の取得の URL にする。それ以外はそのまま（MOD の取得の規則）。 */
    static String directLink(String url) {
        int at = url.indexOf("drive.google.com/file/d/");
        if (at < 0) return url;
        String rest = url.substring(at + "drive.google.com/file/d/".length());
        int end = 0;
        while (end < rest.length() && rest.charAt(end) != '/' && rest.charAt(end) != '?' && rest.charAt(end) != '#') end++;
        return end == 0 ? url : "https://drive.google.com/uc?export=download&id=" + rest.substring(0, end);
    }

    static HostImage decode(byte[] bytes) {
        try (NativeImage image = NativeImage.read(new ByteArrayInputStream(bytes))) {
            int w = image.getWidth(), h = image.getHeight();
            int[] argb = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int abgr = image.getPixelRGBA(x, y);
                    argb[y * w + x] = (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >> 16) & 0xFF);
                }
            }
            return SurfaceImage.of(w, h, argb);
        } catch (Exception | LinkageError e) {
            return bytes.length <= EncodedImage.MAX_BYTES ? new EncodedImage(bytes) : null;
        }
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
        return WAITING.containsKey(url);
    }

    /**
     * {@link #get} が null を返した {@code url} の答えを、待ち手に知らせるところか（取得の途中か、{@code null} を返した直後に届いた）。失敗したものと、
     * 外部の画像が無効のときは待たない。
     */
    static boolean awaited(String url) {
        if (!MediaSettings.allowExternalMedia) return false;
        if (pending(url)) return true;
        HostImage arrived = CACHE.get(url);
        return arrived != null && arrived != FAILED;
    }

    /** 覚えた答えと取得の失敗を忘れる（資源の再読込・試験）。取得中のものは届けば覚える。 */
    static void clear() {
        CACHE.clear();
    }
}
