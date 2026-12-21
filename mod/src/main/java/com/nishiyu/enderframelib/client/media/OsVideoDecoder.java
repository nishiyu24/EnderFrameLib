package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.OfficialDecoders;
import io.github.bulixengine.platform.media.UnsupportedVideoException;
import io.github.bulixengine.platform.media.VideoDecoder;
import io.github.bulixengine.platform.media.VideoStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * MOD の動画の復号の口（公開の {@link VideoDecoder}。M6f-7G-3 で MOD のエンジンへ {@code BulixEngine.Builder#videoDecoder} で渡すようにした。
 * 再生・音の出口・ページの操作はエンジンの標準の {@code <video>} が受け持つ）: エンジンの公式の OS のデコーダ（{@link OfficialDecoders#osVideo}。
 * Java の分離器と、Windows は Media Foundation・Linux は GStreamer。M6f-7G-4 で公開の作り手へ移した）を JNA 版の {@link JnaNativeCall} で呼ぶ。
 * 取得は {@link MediaHttp} の公開の取得の口の範囲取得（許可の判定・公開のアドレスだけ。読む位置の上限は {@link MediaSettings#maxVideoDownloadBytes}）で、MOD は
 * ネイティブを同梱しない。外部メディアを許していなければ開かない（要素は何も描かない）。YouTube の URL は、設定で許したときだけ
 * {@link YtDlpResolver} で直リンクに解く。macOS と、OS にデコーダが無い形式は「再生できない」と描く。開けなかった動画はページの URL と理由を
 * ログに書く（エンジンの再生は失敗を画で示すだけで、理由を残さない）。
 */
public final class OsVideoDecoder implements VideoDecoder {
    private static final Logger LOGGER = LoggerFactory.getLogger(OsVideoDecoder.class);
    /** yt-dlp の配置を裏で始めたか（{@link #prepareYtDlp}）。 */
    private static final AtomicBoolean YT_DLP_PREFETCH = new AtomicBoolean();

    private final VideoDecoder engine = OfficialDecoders.osVideo(new JnaNativeCall(), MediaHttp.shared(),
            () -> MediaSettings.maxVideoDownloadBytes);

    @Override
    public VideoStream open(String src) throws IOException {
        if (!MediaSettings.allowExternalMedia) return null;
        String stream = YtDlpResolver.isYouTubeUrl(src)
                ? YtDlpResolver.resolve(src, MediaSettings::isUrlSafe, MediaSettings.dataDirectory(), MediaHttp.shared(),
                        MediaSettings::ytDlpEnabled)
                : src;
        if (stream == null || stream.isBlank()) {
            LOGGER.warn("Video not opened (yt-dlp gave no stream URL): {}", src);
            return null;
        }
        try {
            return engine.open(stream);
        } catch (UnsupportedVideoException e) {
            LOGGER.info("Video format not playable here ({}): {}", e.getMessage(), src);
            throw e;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Video open failed ({}: {}): {}", e.getClass().getSimpleName(), e.getMessage(), src);
            throw e;
        }
    }

    /** OS のデコーダが無い環境は「再生できない」と描く（外部メディアを許していない間は開かないだけで、その画は描かない）。 */
    @Override
    public boolean supported() {
        return !MediaSettings.allowExternalMedia || engine.supported();
    }

    /**
     * 設定で YouTube の再生を許したときに、yt-dlp の配置を裏で始める（設定の反映のたび。走っている間は重ねない）。実際の取得は
     * {@link YtDlpProvisioner} が直列にするので、動画を開く途中の配置と重なっても 2 度は取らない。
     */
    public static void prepareYtDlp() {
        if (!MediaSettings.ytDlpEnabled() || !YT_DLP_PREFETCH.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                if (MediaSettings.ytDlpEnabled()) {
                    YtDlpProvisioner.ensureAvailable(MediaSettings.dataDirectory(), MediaHttp.shared(), MediaSettings::ytDlpEnabled);
                }
            } catch (Throwable e) {
                LOGGER.warn("Failed to prepare yt-dlp: {}", e.getMessage());
            } finally {
                YT_DLP_PREFETCH.set(false);
            }
        }, "EnderFrameLib-YtDlpPrefetch");
        t.setDaemon(true);
        t.start();
    }
}
