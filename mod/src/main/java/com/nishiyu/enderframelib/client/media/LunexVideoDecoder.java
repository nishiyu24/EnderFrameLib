package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.api.spi.VideoDecoder;
import com.nishiyu.enderframelib.api.spi.VideoStream;
import com.sun.jna.WString;

import java.io.IOException;
import java.util.function.Supplier;

/**
 * エンジンの復号の口 {@link VideoDecoder} の MOD の実装（M6e）。同梱の {@code lunex_video.dll}（{@link LunexVideoApi}）で復号する。
 *
 * <p>DLL には外部の URL を渡さず、{@link VideoStreamServer} が検証して中継するループバックの URL だけを渡す（本文はディスクへ保存しない）。
 * YouTube の URL は、設定で許したときだけ {@link YtDlpResolver} で再生用の直リンクに解く。
 */
public final class LunexVideoDecoder implements VideoDecoder {

    /** 同梱の DLL を使う既定の実例（DLL は初めて使うときに読み込む）。 */
    public static final LunexVideoDecoder SHARED = new LunexVideoDecoder(LunexVideoApi::shared);

    private final Supplier<LunexVideoApi> api;

    /** @param api 呼ぶたびに読むデコーダ（使えない環境では null を返す） */
    LunexVideoDecoder(Supplier<LunexVideoApi> api) {
        this.api = api;
    }

    @Override
    public boolean supported() {
        return api.get() != null;
    }

    @Override
    public VideoStream open(String src) throws IOException {
        LunexVideoApi native0 = api.get();
        if (native0 == null) return null;
        String stream = YtDlpResolver.isYouTubeUrl(src)
                ? YtDlpResolver.resolve(src, MediaSettings::isUrlSafe, MediaSettings.dataDirectory(), MediaHttp.shared(),
                        MediaSettings::ytDlpEnabled)
                : src;
        if (stream == null || stream.isBlank()) return null;
        // ネイティブには外部 URL を渡さず、検証済みのストリームを中継するループバック・リレーの URL だけを渡す
        VideoStreamServer.Handle relay = VideoStreamServer.register(MediaHttp.shared(), stream, MediaSettings.maxVideoDownloadBytes);
        long handle = 0L;
        LunexVideoStream opened = null;
        try {
            native0.setVideoProxyPort(VideoStreamServer.port());
            handle = native0.initVideo(new WString(relay.loopbackUrl()));
            if (handle == 0L) return null;
            opened = new LunexVideoStream(native0, handle, relay);
            return opened;
        } finally {
            if (opened == null) { // 開けなかった・寸法を読めなかった: 確保した分を返す
                try {
                    if (handle != 0L) native0.closeVideo(handle);
                } finally {
                    relay.close();
                }
            }
        }
    }
}
