package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.core.kernel.Clock;
import com.nishiyu.enderframelib.core.media.VideoFeed;
import com.nishiyu.enderframelib.core.media.UnsupportedVideoException;
import com.nishiyu.enderframelib.core.media.VideoSource;
import com.nishiyu.enderframelib.core.media.os.OsVideoSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/**
 * MOD の動画の復号の口（計画書 §3.8 M6i）: エンジンの Java の分離器と OS のデコーダ（{@link OsVideoSource}。Windows は Media Foundation・
 * Linux は GStreamer）を JNA 版の {@link JnaNativeCall} で呼ぶ。取得は {@link MediaHttp} の {@code SafeHttpClient#streamRange}
 * （許可の判定・公開のアドレスだけ。読む位置の上限は {@link MediaSettings#maxVideoDownloadBytes}）で、MOD はネイティブを同梱しない。
 * YouTube の URL は、設定で許したときだけ {@link YtDlpResolver} で直リンクに解く。macOS と、OS にデコーダが無い形式は「再生できない」と描く。
 * 開けなかった動画はページの URL と理由をログに書く（エンジンの {@code VideoPlayer} は失敗を画で示すだけで、理由を残さない）。
 */
final class OsVideoDecoder implements VideoSource {
    private static final Logger LOGGER = LoggerFactory.getLogger(OsVideoDecoder.class);
    private final OsVideoSource engine = new OsVideoSource(new JnaNativeCall(), MediaHttp.shared()::streamRange, Clock.SYSTEM,
            () -> MediaSettings.maxVideoDownloadBytes);

    @Override
    public VideoFeed open(String src) throws IOException {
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

    @Override
    public boolean supported() {
        return engine.supported();
    }
}
