package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.api.spi.VideoStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MOD の復号の口 {@link LunexVideoDecoder}（M6e）を偽の DLL（JNA の口を {@link Proxy} で作る）で確かめる:
 * DLL には外部の URL を渡さずループバックの中継の URL だけを渡すこと・開けなかった分と閉じた分の資源を返すこと・
 * 再生できない環境を「再生できない」と答えること。
 */
class LunexVideoDecoderTest {

    private boolean savedAllow;
    private boolean savedBlock;

    @BeforeEach
    void setUp() {
        savedAllow = MediaSettings.allowExternalMedia;
        savedBlock = MediaSettings.blockPrivateNetworkAccess;
        MediaSettings.allowExternalMedia = true;
        MediaSettings.blockPrivateNetworkAccess = false; // 上流の例をループバックにするため
        MediaSettings.ALLOWED_DOMAINS.clear();
        MediaSettings.CONFIG_ALLOWED_DOMAINS = Set.of();
    }

    @AfterEach
    void tearDown() {
        MediaSettings.allowExternalMedia = savedAllow;
        MediaSettings.blockPrivateNetworkAccess = savedBlock;
    }

    /** 呼ばれた口と引数を覚える偽の DLL。 */
    static final class FakeDll {
        final List<String> calls = new ArrayList<>();
        volatile String initUrl;
        volatile long handle = 42L;
        volatile int width = 2;
        volatile int height = 1;

        LunexVideoApi api() {
            return (LunexVideoApi) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{LunexVideoApi.class},
                    (proxy, m, a) -> {
                        synchronized (calls) {
                            calls.add(m.getName());
                        }
                        switch (m.getName()) {
                            case "initVideo": initUrl = a[0].toString(); return handle;
                            case "getVideoWidth": return width;
                            case "getVideoHeight": return height;
                            case "hasAudio": return 0;
                            case "copyNewVideoFrame": {
                                ByteBuffer b = (ByteBuffer) a[1];
                                b.put(0, (byte) 0x11).put(1, (byte) 0x22).put(2, (byte) 0x33).put(3, (byte) 0x7F);
                                b.put(4, (byte) 0xFF).put(5, (byte) 0x00).put(6, (byte) 0x80).put(7, (byte) 0x00);
                                return 1;
                            }
                            default:
                                Class<?> t = m.getReturnType();
                                if (t == int.class) return 0;
                                if (t == long.class) return 0L;
                                if (t == double.class) return 0.0;
                                return null;
                        }
                    });
        }

        boolean called(String name) {
            synchronized (calls) {
                return calls.contains(name);
            }
        }
    }

    private static int status(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setConnectTimeout(2000);
        c.setReadTimeout(2000);
        try {
            return c.getResponseCode();
        } finally {
            c.disconnect();
        }
    }

    @Test
    @DisplayName("DLL には外部の URL でなく、ループバックの中継の URL だけを渡し、閉じると中継も外れる")
    void decoderHandsOnlyTheLoopbackRelayToTheDll() throws IOException {
        FakeDll dll = new FakeDll();
        LunexVideoDecoder decoder = new LunexVideoDecoder(dll::api);
        assertTrue(decoder.supported());

        String raw = "http://127.0.0.1:9/clip.mp4";
        VideoStream stream = decoder.open(raw);
        assertNotNull(stream);
        assertTrue(dll.called("setVideoProxyPort"), "DLL に中継のポートを教える");
        assertNotEquals(raw, dll.initUrl, "生の URL を DLL へ渡さない");
        assertTrue(dll.initUrl.startsWith("http://127.0.0.1:" + VideoStreamServer.port() + "/v/"), dll.initUrl);
        assertEquals(2, stream.width());
        assertEquals(1, stream.height());

        int[] argb = new int[2];
        assertTrue(stream.readFrame(argb));
        assertEquals(0xFF112233, argb[0], "RGBA のバイト列を不透明の ARGB にする（アルファは捨てる）");
        assertEquals(0xFFFF0080, argb[1]);

        stream.close();
        assertTrue(dll.called("closeVideo"));
        assertEquals(404, status(dll.initUrl), "閉じた後は中継の URL が外れる");
        stream.close(); // 2 度目は何もしない
    }

    @Test
    @DisplayName("DLL が開けなかったら null を返し、中継を外す")
    void failedInitReleasesTheRelay() throws IOException {
        FakeDll dll = new FakeDll();
        dll.handle = 0L;
        VideoStream stream = new LunexVideoDecoder(dll::api).open("http://127.0.0.1:9/clip.mp4");
        assertNull(stream);
        assertNotNull(dll.initUrl);
        assertFalse(dll.called("closeVideo"), "ハンドルが無ければ閉じない");
        assertEquals(404, status(dll.initUrl), "開けなかった中継は外れる");
    }

    @Test
    @DisplayName("寸法を読めずに投げたら、ハンドルと中継を返してから投げ直す")
    void throwingDuringOpenReleasesHandleAndRelay() throws IOException {
        FakeDll dll = new FakeDll();
        LunexVideoApi base = dll.api();
        LunexVideoApi broken = (LunexVideoApi) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{LunexVideoApi.class},
                (proxy, m, a) -> {
                    if (m.getName().equals("getVideoWidth")) throw new IllegalStateException("native failure");
                    return m.invoke(base, a);
                });
        assertThrows(IllegalStateException.class, () -> new LunexVideoDecoder(() -> broken).open("http://127.0.0.1:9/clip.mp4"));
        assertTrue(dll.called("closeVideo"));
        assertEquals(404, status(dll.initUrl));
    }

    @Test
    @DisplayName("外部のメディアを許していなければ中継へ登録せず、DLL を開かない")
    void disallowedUrlsNeverReachTheDll() {
        MediaSettings.allowExternalMedia = false;
        FakeDll dll = new FakeDll();
        assertThrows(IOException.class, () -> new LunexVideoDecoder(dll::api).open("http://127.0.0.1:9/clip.mp4"));
        assertFalse(dll.called("initVideo"));
    }

    @Test
    @DisplayName("DLL が使えない環境は「再生できない」と答え、何も開かない")
    void missingDllIsUnsupported() throws IOException {
        LunexVideoDecoder decoder = new LunexVideoDecoder(() -> null);
        assertFalse(decoder.supported());
        assertNull(decoder.open("http://127.0.0.1:9/clip.mp4"));
    }

    @Test
    @DisplayName("同梱の DLL は Windows の x86_64 だけで読み込む")
    void bundledDllIsWindowsX64Only() {
        assertTrue(LunexVideoApi.platformSupported("Windows 11", "amd64"));
        assertFalse(LunexVideoApi.platformSupported("Windows 11", "aarch64"));
        assertFalse(LunexVideoApi.platformSupported("Linux", "amd64"));
        assertFalse(LunexVideoApi.platformSupported("Mac OS X", "x86_64"));
    }

    @Test
    @DisplayName("RGBA から不透明の ARGB への変換")
    void rgbaToOpaqueArgb() {
        ByteBuffer b = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
        b.put(0, (byte) 1).put(1, (byte) 2).put(2, (byte) 3).put(3, (byte) 0);
        int[] out = new int[1];
        LunexVideoStream.toOpaqueArgb(b, out, 1);
        assertEquals(0xFF010203, out[0]);
    }
}
