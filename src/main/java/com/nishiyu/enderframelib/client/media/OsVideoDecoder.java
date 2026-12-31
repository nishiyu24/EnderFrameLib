package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.OfficialDecoders;
import io.github.bulixengine.platform.media.UnsupportedVideoException;
import io.github.bulixengine.platform.media.VideoDecoder;
import io.github.bulixengine.platform.media.VideoStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * MOD の動画の復号の口（公開の {@link VideoDecoder}。M6f-7G-3 で MOD のエンジンへ {@code BulixEngine.Builder#videoDecoder} で渡すようにした。
 * 再生・音の出口・ページの操作はエンジンの標準の {@code <video>} が受け持つ）: エンジンの公式の OS のデコーダ（{@link OfficialDecoders#osVideo}。
 * Java の分離器と、Windows は Media Foundation・Linux は GStreamer。M6f-7G-4 で公開の作り手へ移した）を JNA 版の {@link JnaNativeCall} で呼ぶ。
 * 取得は {@link MediaHttp} の公開の取得の口の範囲取得（許可の判定・公開のアドレスだけ。読む位置の上限は {@link MediaSettings#maxVideoDownloadBytes}）で、MOD は
 * ネイティブを同梱しない。外部メディアを許していなければ {@code http(s)} は開かない（要素は何も描かない）。MOD と資源パックの動画
 * （{@code 名前空間:パス}）は設定に依らず開き（{@link ResourceVideos}。M6f-7H-7B）、ページが指す {@code file:} は開かない。YouTube の URL は、設定で許したときだけ
 * {@link YtDlpResolver} で直リンクに解き、映像と音が別々なら 2 本を開いて {@link PairedVideoStream} で組む（7H-7D の V-6）。macOS と、OS にデコーダが無い形式は「再生できない」と描く。開けなかった動画はページの URL と理由を
 * ログに書く（エンジンの再生は失敗を画で示すだけで、理由を残さない）。
 */
public final class OsVideoDecoder implements VideoDecoder {
    private static final Logger LOGGER = LoggerFactory.getLogger(OsVideoDecoder.class);
    /** yt-dlp の配置を裏で始めたか（{@link #prepareYtDlp}）。 */
    private static final AtomicBoolean YT_DLP_PREFETCH = new AtomicBoolean();

    private final VideoDecoder engine;
    private final ResourceVideos resources;
    /** YouTube の URL を再生用の URL にする（解けなければ null）。 */
    private final Function<String, YtDlpResolver.Streams> youtube;

    public OsVideoDecoder() {
        this(officialDecoder(), ResourceVideos.game(), OsVideoDecoder::resolveYouTube);
    }

    /** 試験: 公式の復号器・資源の読み手・コピーの置き場所を差し替える。 */
    OsVideoDecoder(VideoDecoder engine, Function<String, InputStream> resources, Supplier<Path> cacheDir) {
        this(engine, resources, cacheDir, OsVideoDecoder::resolveYouTube);
    }

    /** 試験: YouTube の URL の解き方も差し替える（yt-dlp を起動しない）。 */
    OsVideoDecoder(VideoDecoder engine, Function<String, InputStream> resources, Supplier<Path> cacheDir,
                   Function<String, YtDlpResolver.Streams> youtube) {
        this(engine, new ResourceVideos(resources, cacheDir, () -> MediaSettings.maxVideoDownloadBytes), youtube);
    }

    private OsVideoDecoder(VideoDecoder engine, ResourceVideos resources, Function<String, YtDlpResolver.Streams> youtube) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.resources = resources;
        this.youtube = youtube;
    }

    private static YtDlpResolver.Streams resolveYouTube(String src) {
        return YtDlpResolver.resolve(src, MediaSettings::isUrlSafe, MediaSettings.dataDirectory(), MediaHttp.shared(),
                MediaSettings::ytDlpEnabled);
    }

    /** エンジンの公式の OS のデコーダ（JNA で OS を呼び、MOD の取得の口で読む）。 */
    static VideoDecoder officialDecoder() {
        return OfficialDecoders.osVideo(new JnaNativeCall(), MediaHttp.shared(), () -> MediaSettings.maxVideoDownloadBytes);
    }

    /**
     * {@code src} の形で分ける（M6f-7H-7B）: MOD と資源パックの動画（{@code 名前空間:パス}）は外部メディアの設定に依らず開き、
     * {@code http(s)} は外部メディアを許したときだけ開く。ページが指すローカルのファイル（{@code file:}）とそれ以外の形は開かない
     * （サーバーが送るページが利用者の機械のファイルを読まない）。
     */
    @Override
    public VideoStream open(String src) throws IOException {
        if (src == null || src.isBlank()) return null;
        if (src.regionMatches(true, 0, "http://", 0, 7) || src.regionMatches(true, 0, "https://", 0, 8)) return openExternal(src);
        if (!ResourceVideos.isResourceName(src)) {
            if (src.regionMatches(true, 0, "file:", 0, 5)) LOGGER.warn("Video not opened (pages cannot read local files): {}", src);
            return null;
        }
        Path file = resources.file(src);
        if (file == null) {
            LOGGER.warn("Video not opened (no such resource, or larger than the video limit): {}", src);
            return null;
        }
        return openStream(file.toUri().toString(), src);
    }

    private VideoStream openExternal(String src) throws IOException {
        if (!MediaSettings.allowExternalMedia) return null;
        if (!YtDlpResolver.isYouTubeUrl(src)) return openStream(src, src);
        YtDlpResolver.Streams streams = youtube.apply(src);
        if (streams == null) {
            LOGGER.warn("Video not opened (yt-dlp gave no stream URL): {}", src);
            return null;
        }
        VideoStream video = openStream(streams.video(), src);
        if (video == null || streams.audio() == null) return video;
        VideoStream audio = openSound(streams.audio(), src);
        return audio == null ? video : new PairedVideoStream(video, audio);
    }

    /** 映像と別の音の流れを開く。開けない・音が無ければログに書いて null（映像だけで流す）。 */
    private VideoStream openSound(String stream, String src) {
        try {
            VideoStream audio = engine.open(stream);
            if (audio != null && audio.hasAudio()) return audio;
            if (audio != null) audio.close();
            LOGGER.warn("Video plays without sound (no sound in the audio stream): {}", src);
        } catch (IOException | RuntimeException | LinkageError e) {
            LOGGER.warn("Video plays without sound ({}: {}): {}", e.getClass().getSimpleName(), e.getMessage(), src);
        }
        return null;
    }

    /** 公式の復号器で開く（{@code src} はログに書くページの URL）。 */
    private VideoStream openStream(String stream, String src) throws IOException {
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

    /** 資源を読み直した: 次に開くときに、中身を読み直す。 */
    public void resourcesReloaded() { resources.forget(); }

    /** 使わなくなった動画のコピーを、裏で消す（エンジンを作ったときに 1 度。EF4-3）。 */
    public void dropOldCopies() {
        if (net.minecraft.client.Minecraft.getInstance() == null) return; // 試験: ゲームのフォルダーが無い
        Thread t = new Thread(() -> {
            try {
                resources.dropOld(System.currentTimeMillis());
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Failed to remove old video copies", e);
            }
        }, "EnderFrameLib-VideoCopies");
        t.setDaemon(true);
        t.start();
    }

    /**
     * YouTube の再生を許してあれば、yt-dlp を裏で用意する: 無ければ置き、古ければ新しくする（ゲームの起動と、設定で許したとき。走っている間は
     * 重ねない）。取得は {@link YtDlpProvisioner} が直列にするので、動画を開く途中の配置と重なっても 2 度は取らない。失敗しても、動画を開くときに
     * 試し直す。
     */
    public static void prepareYtDlp() {
        if (!MediaSettings.ytDlpEnabled() || !YT_DLP_PREFETCH.compareAndSet(false, true)) return;
        Thread t = new Thread(() -> {
            try {
                if (MediaSettings.ytDlpEnabled()) {
                    YtDlpProvisioner.prepare(MediaSettings.dataDirectory(), MediaHttp.shared(), MediaSettings::ytDlpEnabled, System::currentTimeMillis);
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
