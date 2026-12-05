package com.nishiyu.enderframelib.client.media;

import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.core.net.MediaUrls;
import com.nishiyu.enderframelib.core.raster.svg.SvgImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * {@code http(s)://} の画像と SVG の取得と記憶（M6e で {@code WebMediaManager} から分けた）。取得は共有のスレッドで行い、
 * 届いたら Minecraft のスレッドでテクスチャを登録して、固有の寸法を {@link ClientImageRegistry} に置く（レイアウトをやり直す合図）。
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

    public record ImageInfo(ResourceLocation textureId, int width, int height) {}

    private static final int MAX_CACHED_IMAGES = 256;
    private static final Map<String, ImageInfo> IMG_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, ImageInfo>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, ImageInfo> eldest) {
                    if (size() > MAX_CACHED_IMAGES) {
                        ImageInfo removed = eldest.getValue();
                        if (removed != null && removed.textureId() != null) {
                            try {
                                Minecraft.getInstance().getTextureManager().release(removed.textureId());
                            } catch (Exception ignored) {}
                        }
                        return true;
                    }
                    return false;
                }
            }
    );
    private static final ConcurrentHashMap<String, Boolean> IMG_DOWNLOADING = new ConcurrentHashMap<>();

    /** 取得済みの画像。未取得なら取りに行って null（届いたら固有サイズを登録してレイアウトし直す）。 */
    public static ImageInfo getImage(String urlString) {
        if (urlString == null || urlString.isEmpty() || !MediaSettings.allowExternalMedia) return null;
        ImageInfo cached = IMG_CACHE.get(urlString);
        if (cached != null) return cached;
        if (IMG_DOWNLOADING.putIfAbsent(urlString, Boolean.TRUE) == null) {
            downloadImageAsync(urlString);
        }
        return null;
    }

    // ==========================================
    // SVG（画像としての SVG はビットマップではなく、描く大きさで毎回ラスタライズする）
    // ==========================================
    private static final Map<String, SvgImage> SVG_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<String, SvgImage>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, SvgImage> eldest) {
                    return size() > 64;
                }
            });
    private static final ConcurrentHashMap<String, Boolean> SVG_DOWNLOADING = new ConcurrentHashMap<>();

    /** 取得済みの SVG。未取得なら取りに行って null（届いたら固有サイズを登録してレイアウトし直す）。 */
    public static SvgImage getSvg(String urlString) {
        if (urlString == null || urlString.isEmpty() || !MediaSettings.allowExternalMedia) return null;
        SvgImage cached = SVG_CACHE.get(urlString);
        if (cached != null) return cached;
        if (SVG_DOWNLOADING.putIfAbsent(urlString, Boolean.TRUE) == null) {
            downloadSvgAsync(urlString);
        }
        return null;
    }

    private static void downloadSvgAsync(String originalUrl) {
        MEDIA_IO_EXECUTOR.submit(() -> {
            try {
                String directUrl = MediaUrls.convertToDirectLink(originalUrl);
                long limit = Math.min(MediaSettings.maxImageDownloadBytes, SvgImage.MAX_BYTES);
                byte[] bytes = MediaHttp.fetchBytes(directUrl, limit);
                SvgImage svg = SvgImage.parse(new String(bytes, StandardCharsets.UTF_8));
                if (svg == null) return;
                Minecraft.getInstance().execute(() -> {
                    SVG_CACHE.put(originalUrl, svg);
                    ClientImageRegistry.setSize(originalUrl, (int) Math.max(1, Math.round(svg.width())),
                            (int) Math.max(1, Math.round(svg.height())));
                });
            } catch (Exception ignored) {
                // 取れない SVG は描かない（再試行は SVG_DOWNLOADING を外した次回の参照）
            } finally {
                SVG_DOWNLOADING.remove(originalUrl);
            }
        });
    }

    private static void downloadImageAsync(String originalUrl) {
        MEDIA_IO_EXECUTOR.submit(() -> {
            try {
                String directUrlString = MediaUrls.convertToDirectLink(originalUrl);
                byte[] bytes = MediaHttp.fetchBytes(directUrlString, MediaSettings.maxImageDownloadBytes);

                NativeImage nativeImage = NativeImage.read(new ByteArrayInputStream(bytes));
                int imgW = nativeImage.getWidth();
                int imgH = nativeImage.getHeight();
                String safeHash = MediaUrls.urlHash(originalUrl);

                Minecraft.getInstance().execute(() -> {
                    DynamicTexture texture = new DynamicTexture(nativeImage);
                    ResourceLocation id = ResourceLocation.fromNamespaceAndPath("enderframelib", "webimg_" + safeHash);
                    Minecraft.getInstance().getTextureManager().register(id, texture);

                    IMG_CACHE.put(originalUrl, new ImageInfo(id, imgW, imgH));
                    IMG_DOWNLOADING.remove(originalUrl);
                    ClientImageRegistry.setSize(originalUrl, imgW, imgH);
                });
            } catch (Exception e) {
                IMG_DOWNLOADING.remove(originalUrl);
            }
        });
    }
}
