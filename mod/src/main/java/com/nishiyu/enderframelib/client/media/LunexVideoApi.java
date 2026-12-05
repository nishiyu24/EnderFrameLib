package com.nishiyu.enderframelib.client.media;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.WString;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;

/**
 * 同梱の動画デコーダ（{@code lunex_video.dll}）の JNA 定義。M6e で {@code :core} の {@code NativeVideoApi} と
 * MOD の {@code WebMediaManager.NativeVideoAPI} の 2 つを、この 1 つにまとめて MOD へ移した。
 *
 * <p>制約: 同梱のデコーダは Windows x86_64 用のみ。それ以外では {@link #shared()} が null を返し、
 * {@code <video>} には「この環境では再生できない」と描く（{@link LunexVideoDecoder#supported()}）。
 * README の "Not supported" と NOTICE の第三者表記と対応。
 */
public interface LunexVideoApi extends Library {

    void setVideoProxyPort(int port);
    long initVideo(WString url);
    int getVideoWidth(long handle);
    int getVideoHeight(long handle);
    int copyNewVideoFrame(long handle, ByteBuffer dst);
    // DLL は一時停止・速さ・位置の関数（setVideoPaused・setVideoSpeed・seekVideo ほか）も出すが、エンジンの口に無いので結ばない
    void setVideoLoop(long handle, int loop);
    int hasAudio(long handle);
    int getAudioSampleRate(long handle);
    int getAudioChannels(long handle);
    int fetchAudioData(long handle, ByteBuffer dst, int max);
    void clearAudioBuffer(long handle);
    void closeVideo(long handle);

    /** 共有のデコーダ。初回だけ同梱の DLL をゲームのディレクトリへ展開して読み込む。使えなければ（非対応の環境・読み込み失敗）null。 */
    static LunexVideoApi shared() {
        return Holder.INSTANCE;
    }

    /** 同梱の DLL を読み込む環境か（Windows の x86_64 だけ）。 */
    static boolean platformSupported(String osName, String osArch) {
        String os = osName.toLowerCase(Locale.ROOT), arch = osArch.toLowerCase(Locale.ROOT);
        boolean x64 = (arch.contains("64") || arch.contains("amd64")) && !arch.contains("aarch64") && !arch.contains("arm");
        return os.contains("win") && x64;
    }

    /** 読み込み（初めて {@link #shared()} を呼んだときに 1 度だけ）。インターフェースの公開面に出さないための入れ子。 */
    final class Holder {
        private static final Logger LOGGER = LoggerFactory.getLogger(LunexVideoApi.class);
        private static final String NAME = "lunex_video";
        private static final LunexVideoApi INSTANCE = load();

        private Holder() {}

        private static LunexVideoApi load() {
            String os = System.getProperty("os.name", ""), arch = System.getProperty("os.arch", "");
            if (!platformSupported(os, arch)) {
                LOGGER.warn("Native video playback is not supported on this platform: os.name='{}', os.arch='{}' (requires Windows x86_64)", os, arch);
                return null;
            }
            try {
                File dir = MediaSettings.dataDirectory();
                if (!dir.exists()) dir.mkdirs();
                File lib = new File(dir, NAME + ".dll");
                byte[] bundled = null;
                try (InputStream in = LunexVideoApi.class.getResourceAsStream("/assets/enderframelib/natives/" + NAME + ".dll")) {
                    if (in != null) bundled = in.readAllBytes();
                } catch (Exception e) {
                    LOGGER.warn("Failed to read embedded native library: {}", e.getMessage());
                }
                if (bundled != null) {
                    boolean copy = true;
                    if (lib.exists()) {
                        try {
                            copy = !Arrays.equals(bundled, Files.readAllBytes(lib.toPath()));
                        } catch (Exception e) {
                            copy = true; // 読めなければ書き直す
                        }
                    }
                    if (copy) {
                        try {
                            Files.write(lib.toPath(), bundled);
                        } catch (Exception e) {
                            LOGGER.warn("Could not write native library to {}: {}", lib.getAbsolutePath(), e.getMessage());
                        }
                    }
                }
                NativeLibrary.addSearchPath(NAME, dir.getAbsolutePath());
                return Native.load(NAME, LunexVideoApi.class);
            } catch (Throwable t) {
                LOGGER.warn("Failed to load native video library: {}", t.getMessage(), t);
                return null;
            }
        }
    }
}
