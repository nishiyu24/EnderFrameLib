package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.WebSessionScreen;
import io.github.bulixengine.core.media.MediaControls;
import io.github.bulixengine.core.media.VideoPlayer;
import io.github.bulixengine.core.media.VideoSource;
import io.github.bulixengine.core.net.MediaUrls;
import com.nishiyu.enderframelib.client.SessionFrame;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 再生中の動画の一覧と、その寿命（M6e で {@code WebMediaManager} から分けた）。開いているページ・ホットバーの面・
 * ブロックの面にある動画を毎ティック進め、描かれなくなった動画を閉じる。復号は {@link OsVideoDecoder}（エンジンの Java の分離器と OS のデコーダ。M6i）。
 */
public final class WebVideos {

    private static final Logger LOGGER = LoggerFactory.getLogger(WebVideos.class);

    private WebVideos() {}

    // 動画を開く（ネットワーク・yt-dlp・OS のデコーダの初期化）・閉じる仕事は、画像・SVG の取得と同じプールを塞がない
    private static final ExecutorService VIDEO_IO_EXECUTOR = Executors.newFixedThreadPool(2, WebImages.daemonThreads("EnderFrameLib-VideoWorker-"));

    private static final Map<String, WebVideo> ACTIVE_VIDEOS = new ConcurrentHashMap<>();
    private static final Map<BlockPos, List<BlockPos>> SCREEN_AUDIO_LINKS = new ConcurrentHashMap<>();
    private static final Map<String, Long> VIDEO_RETRY_AT = new ConcurrentHashMap<>();
    private static final long VIDEO_RETRY_COOLDOWN_MS = 60_000L;
    private static final AtomicBoolean YT_DLP_PREFETCH_SCHEDULED = new AtomicBoolean(false);

    static {
        try {
            NeoForge.EVENT_BUS.addListener(WebVideos::onClientTick);
            NeoForge.EVENT_BUS.addListener(WebVideos::onLevelUnload);
        } catch (Throwable t) {
            LOGGER.warn("Failed to register WebVideos event listeners: {}", t.getMessage(), t);
        }
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        cleanup();
    }

    private static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) closeAll();
    }

    public static void closeAll() {
        for (WebVideo video : ACTIVE_VIDEOS.values()) video.close();
        ACTIVE_VIDEOS.clear();
        SCREEN_AUDIO_LINKS.clear();
    }

    /** 動画の復号の口: エンジンの Java の分離器と OS のデコーダ（Windows は Media Foundation・Linux は GStreamer）を JNA で呼ぶ（M6i）。 */
    private static final VideoSource DECODER = new OsVideoDecoder();

    public static VideoSource decoder() {
        return DECODER;
    }

    /** クライアントスレッドへ処理を渡す口。テストでは差し替えて、どのスレッドで走るかを確かめる。 */
    static volatile java.util.function.Consumer<Runnable> clientThreadExecutor =
            task -> Minecraft.getInstance().execute(task);

    /** 分かった動画の固有の大きさ（URL → {@code [w, h]}。古いものから忘れる）。 */
    private static final Map<String, int[]> VIDEO_SIZES = java.util.Collections.synchronizedMap(
            new java.util.LinkedHashMap<String, int[]>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, int[]> eldest) {
                    return size() > 512;
                }
            });

    /** 動画 {@code url} の固有の大きさ {@code [w, h]}（まだ分からなければ null）。ビューの画像の読み方が {@code <img>} の採寸に引く。 */
    public static int[] videoSize(String url) {
        return url == null ? null : VIDEO_SIZES.get(url);
    }

    /**
     * 動画の固有サイズを登録して、開いているビューに画像を引き直させる（{@code invalidate().images()}。M6f-7G-1。以前は global の固有サイズの
     * 登録簿 {@code ClientImageRegistry}）。登録と知らせはクライアントスレッドで行う（デコード用スレッドから直接呼ばない）。
     */
    static void publishVideoSize(String url, int width, int height) {
        clientThreadExecutor.accept(() -> {
            int[] was = VIDEO_SIZES.get(url);
            if (was != null && was[0] == width && was[1] == height) return;
            VIDEO_SIZES.put(url, new int[]{width, height});
            com.nishiyu.enderframelib.client.ClientViews.imagesChanged();
        });
    }

    /**
     * {@code url} の動画（無ければ開き始める）。外部メディアが無効・{@code http(s)} でない・この環境で再生できない・
     * 失敗して取り直しを待っている間は null。
     */
    public static WebVideo get(String url) {
        if (url == null || url.isEmpty() || !MediaSettings.allowExternalMedia) return null;
        // 動画として受け付けるのは HTTP(S) だけ。file: や mod: をそのまま分離器へ渡すと、HTML からローカルファイルを読む経路になる
        if (!MediaUrls.isSupportedExternalVideoUrl(url)) return null;
        VideoSource decoder = decoder();
        if (!decoder.supported()) return null;
        long now = System.currentTimeMillis();
        Long retryAt = VIDEO_RETRY_AT.get(url);
        if (retryAt != null) {
            if (now < retryAt) return null;
            VIDEO_RETRY_AT.remove(url);
        }
        WebVideo existing = ACTIVE_VIDEOS.get(url);
        // この環境では解けない形式: 取り直さずに残し、描く側が「再生できない」の画を描く
        if (existing != null && existing.isUnsupported() && !existing.isClosed()) return existing;
        if (existing != null && (existing.isClosed() || existing.isFailed())) {
            ACTIVE_VIDEOS.remove(url);
            // 失敗した動画を毎フレーム作り直すと、サーバーエラーの再試行とログが止まらない。
            if (existing.isFailed() && !existing.isClosed()) {
                existing.close();
                VIDEO_RETRY_AT.put(url, now + VIDEO_RETRY_COOLDOWN_MS);
                return null;
            }
        }
        return ACTIVE_VIDEOS.computeIfAbsent(url, k -> new WebVideo(url, new VideoPlayer(decoder, url, false, VIDEO_IO_EXECUTOR), now));
    }

    public static void linkScreenToSpeakers(BlockPos screenPos, List<BlockPos> speakers) {
        if (speakers == null || speakers.isEmpty()) {
            SCREEN_AUDIO_LINKS.remove(screenPos);
        } else {
            List<BlockPos> existing = SCREEN_AUDIO_LINKS.get(screenPos);
            if (existing != null && existing.equals(speakers)) return;
            SCREEN_AUDIO_LINKS.put(screenPos, new ArrayList<>(speakers));
        }
    }

    static List<BlockPos> speakersOf(BlockPos screenPos) {
        return SCREEN_AUDIO_LINKS.get(screenPos);
    }

    /** セッションのビューの再生の操作の表（{@code Element#play}・{@code #pause} ほか。M6i ⑤）。セッションが無ければ null。 */
    public static MediaControls controlsOf(String sessionId) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        return session == null ? null : io.github.bulixengine.common.HostedViews.media(session.view());
    }

    /** セッションが確定したフレームのシーンにある動画（消えたセッション・まだ確定していなければ空。M3f-9b）。 */
    private static List<SessionFrame.Video> elementsOf(String sessionId) {
        SessionContext session = ClientWebManager.getSession(sessionId); // 確定したフレームは一度置かれたら null に戻らない
        return session != null && session.frame() != null ? session.frame().videos() : List.of(); // 動画の指定は論理の側が公開の DOM から集めた値
    }

    public static void cleanup() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused() || mc.level == null || mc.player == null) return;

        long now = System.currentTimeMillis();
        List<String> activeIps = new ArrayList<>();
        MediaSettings.ExternalVideoContext ctx = MediaSettings.externalContext;
        if (ctx != null) activeIps.addAll(ctx.getActiveSessionIdsFromHotbar());
        // 開いているページのメディアは、スクロールなどで描画されなくなっても閉じるまで維持して進める（Web と同じ）。
        // 描画のたびにしか進めないと、画面外の間に音声が溜まり、映像だけが先へ進んで音がずれる。
        if (mc.screen instanceof WebSessionScreen host) {
            String screenSession = host.getWebSessionId();
            if (screenSession != null && !screenSession.isEmpty() && !activeIps.contains(screenSession)) {
                activeIps.add(screenSession);
            }
        }

        for (String sessionKey : activeIps) {
            for (SessionFrame.Video el : elementsOf(sessionKey)) {
                // まだ一度も描画されていない（折り返しの下にある）メディアもページを開いた時点で始める
                WebVideo video = get(el.src());
                if (video != null) {
                    video.applyMediaAttributes(el.loop(), el.muted());
                    video.applyControls(controlsOf(sessionKey));
                    video.keepAlive2D(sessionKey);
                    video.updateFrame();
                }
            }
        }

        ACTIVE_VIDEOS.entrySet().removeIf(entry -> {
            WebVideo video = entry.getValue();
            video.activeIps.removeIf(sessionKey -> {
                for (SessionFrame.Video el : elementsOf(sessionKey)) {
                    if (video.url.equals(el.src())) return false;
                }
                return true;
            });

            video.active2DAudioIps.entrySet().removeIf(e -> (now - e.getValue()) > 1500L);
            video.activeAudioPositions.entrySet().removeIf(e -> {
                BlockPos pos = e.getKey();
                if (!mc.level.isLoaded(pos)) return false;
                if (ctx != null && ctx.isScreenOrSpeaker(pos)) {
                    for (SessionFrame.Video el : elementsOf("block:" + pos.getX() + "," + pos.getY() + "," + pos.getZ())) {
                        if (video.url.equals(el.src())) {
                            video.activeAudioPositions.put(pos, now);
                            return false;
                        }
                    }
                }
                return (now - e.getValue()) > 1000L;
            });

            if (!video.activeIps.isEmpty() || !video.activeAudioPositions.isEmpty() || !video.active2DAudioIps.isEmpty()) {
                video.lastRenderTime = now;
            }

            long timeout = video.isOpen() ? 1500L : 30000L;
            if (now - video.lastRenderTime > timeout) {
                video.close();
                return true;
            }
            return false;
        });

        YtDlpResolver.expire();
    }

    /**
     * 設定で YouTube 再生が有効になった時点で、yt-dlp の配置をバックグラウンドで始める。
     * 実際の取得は {@link YtDlpProvisioner} が直列化するため、動画初期化と競合しても
     * 二重ダウンロードにはならない。
     */
    public static void ensureYtDlpAvailableAsync() {
        if (!MediaSettings.ytDlpEnabled()) return;
        if (!YT_DLP_PREFETCH_SCHEDULED.compareAndSet(false, true)) return;
        try {
            VIDEO_IO_EXECUTOR.submit(() -> {
                try {
                    if (!MediaSettings.ytDlpEnabled()) return;
                    YtDlpProvisioner.ensureAvailable(MediaSettings.dataDirectory(), MediaHttp.shared(), MediaSettings::ytDlpEnabled);
                } catch (Throwable t) {
                    LOGGER.warn("Failed to prepare yt-dlp: {}", t.getMessage());
                } finally {
                    YT_DLP_PREFETCH_SCHEDULED.set(false);
                }
            });
        } catch (RejectedExecutionException e) {
            YT_DLP_PREFETCH_SCHEDULED.set(false);
        }
    }
}
