package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.bulixengine.platform.media.UnsupportedVideoException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * MOD の動画の復号の口 {@link OsVideoDecoder}: 入れ物の形式が分からないファイルは、OS のデコーダを呼ぶ前に {@link UnsupportedVideoException}
 * （取得の失敗と分けた「再生できない」）で断る（どの OS でも同じ）。M6f-7G-4 で OS のデコーダは公開の作り手
 * {@code OfficialDecoders#osVideo}、例外は公開の {@code platform.media.UnsupportedVideoException} へ移した（内部の型を名指さない）。
 */
class OsVideoDecoderTest {

    @Test
    void anUnknownContainerIsUnsupportedNotAFetchFailure(@TempDir Path dir) throws IOException {
        Path notAVideo = dir.resolve("note.mp4");
        Files.writeString(notAVideo, "this is not a video container", StandardCharsets.US_ASCII);
        OsVideoDecoder decoder = new OsVideoDecoder();
        boolean was = MediaSettings.allowExternalMedia;
        MediaSettings.allowExternalMedia = true; // 外部メディアを許さない間は開かない（M6f-7G-3）
        try {
            assertThrows(UnsupportedVideoException.class, () -> decoder.open(notAVideo.toUri().toString()));
        } finally {
            MediaSettings.allowExternalMedia = was;
        }
    }
}
