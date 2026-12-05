package com.nishiyu.enderframelib.client.media;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** yt-dlp へ渡す URL の判定と出力の読み取り（M6e で :core の MediaUrlsTest から移した）。 */
class YtDlpResolverTest {

    @Test @DisplayName("YouTube のホスト判定は末尾ドットを許し、似たホストを許さない")
    void youtube() {
        assertTrue(YtDlpResolver.isYouTubeUrl("https://www.youtube.com/watch?v=1"));
        assertTrue(YtDlpResolver.isYouTubeUrl("https://youtu.be/abc"));
        assertTrue(YtDlpResolver.isYouTubeUrl("https://YouTube.com./x"));
        assertFalse(YtDlpResolver.isYouTubeUrl("https://notyoutube.com/x"));
        assertFalse(YtDlpResolver.isYouTubeUrl("https://youtube.com.evil.test/x"));
        assertFalse(YtDlpResolver.isYouTubeUrl("nonsense"));
    }

    @Test @DisplayName("yt-dlp の出力から最初の http(s) 行を取る")
    void firstHttpLine() {
        String out = "WARNING: x\n  https://cdn.test/v.mp4  \nhttps://second\n";
        assertEquals("https://cdn.test/v.mp4",
                YtDlpResolver.readFirstHttpUrl(new ByteArrayInputStream(out.getBytes(StandardCharsets.UTF_8))));
        String[] reason = new String[1];
        assertNull(YtDlpResolver.readFirstHttpUrl(new ByteArrayInputStream("ERROR: [youtube] x: Requested format is not available\n\n".getBytes(StandardCharsets.UTF_8)), reason));
        assertEquals("ERROR: [youtube] x: Requested format is not available", reason[0], "URL が無いときは yt-dlp の最後の行を理由に残す");
        assertNull(YtDlpResolver.readFirstHttpUrl(new ByteArrayInputStream("none".getBytes(StandardCharsets.UTF_8))));
    }

    @Test @DisplayName("無効・YouTube 以外・安全でない URL では yt-dlp を起動しない")
    void resolverGuards() {
        assertNull(YtDlpResolver.resolve("https://e.test/x", u -> true, new java.io.File("."), null, () -> true));
        assertNull(YtDlpResolver.resolve("https://youtu.be/x", u -> true, new java.io.File("."), null, () -> false));
        assertNull(YtDlpResolver.resolve("https://youtu.be/x", u -> false, new java.io.File("."), null, () -> true));
    }
}
