package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.core.kernel.Clock;
import com.nishiyu.enderframelib.core.media.VideoFeed;
import com.nishiyu.enderframelib.core.media.VideoSource;
import com.nishiyu.enderframelib.core.media.os.OsVideoSource;

import java.io.IOException;

/**
 * MOD の動画の復号の口の新しい経路（計画書 §3.8 M6i ③）: エンジンの Java の分離器と OS のデコーダ（{@link OsVideoSource}）を
 * JNA 版の {@link JnaNativeCall} で呼ぶ。取得は {@link MediaHttp} の {@code SafeHttpClient#streamRange}（許可の判定・公開のアドレスだけ）で、
 * 中継（{@link VideoStreamServer}）を通さない。YouTube の URL は、設定で許したときだけ {@link YtDlpResolver} で直リンクに解く。
 *
 * <p>既定は同梱の DLL（{@link LunexVideoDecoder}）のまま。全ての形式を Windows・Linux で確かめた後の ④ で、既定をこちらへ切り替えて
 * DLL と中継を消す。それまでは JVM の引数 {@code -Denderframelib.video=os} のときだけ使う。
 */
final class OsVideoDecoder implements VideoSource {
    private final OsVideoSource engine = new OsVideoSource(new JnaNativeCall(), MediaHttp.shared()::streamRange, Clock.SYSTEM);

    @Override
    public VideoFeed open(String src) throws IOException {
        String stream = YtDlpResolver.isYouTubeUrl(src)
                ? YtDlpResolver.resolve(src, MediaSettings::isUrlSafe, MediaSettings.dataDirectory(), MediaHttp.shared(),
                        MediaSettings::ytDlpEnabled)
                : src;
        if (stream == null || stream.isBlank()) return null;
        return engine.open(stream);
    }

    @Override
    public boolean supported() {
        return engine.supported();
    }
}
