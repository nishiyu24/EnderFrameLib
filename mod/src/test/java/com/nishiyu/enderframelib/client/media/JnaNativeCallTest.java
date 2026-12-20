package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import io.github.bulixengine.platform.media.NativeCall;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * MOD の JNA 版の {@link NativeCall}（OS のデコーダを呼ぶ口）の契約: 開けないライブラリ・無い関数は 0、同じライブラリは同じ番号、
 * 確保した領域の読み書き、署名の文字どおりの呼び出し。M6f-1 の台帳で {@code platform.media.NativeCall} は platform の装置の契約へ移す
 * （M6f-7）ので、そのときこの試験で移した口を確かめる。
 */
class JnaNativeCallTest {
    private static final String LIBC = System.getProperty("os.name").toLowerCase(Locale.ROOT).contains("win") ? "msvcrt" : "c";

    @Test
    void missingLibrariesAndFunctionsAreZero() {
        NativeCall c = new JnaNativeCall();
        assertEquals(0, c.open("bulix-no-such-library-" + System.nanoTime()));
        long lib = c.open(LIBC);
        assertNotEquals(0, lib, "C の実行時ライブラリは開ける");
        assertEquals(lib, c.open(LIBC), "同じライブラリは同じ番号を使い回す");
        assertEquals(0, c.find(lib, "bulix_no_such_function"));
        assertEquals(0, c.find(lib + 1000, "strlen"), "開いていない番号からは引かない");
    }

    @Test
    void memoryAndCallsFollowTheSignature() {
        NativeCall c = new JnaNativeCall();
        byte[] text = "bulix\0".getBytes(StandardCharsets.US_ASCII);
        long p = c.malloc(16);
        try {
            assertEquals(0, c.getLong(p), "確保した領域は 0 で埋める");
            c.putInt(p, 0x12345678);
            assertEquals(0x12345678, c.getInt(p));
            c.write(p, text, 0, text.length);
            byte[] back = new byte[text.length];
            c.read(p, back, 0, back.length);
            assertArrayEquals(text, back);
            long strlen = c.find(c.open(LIBC), "strlen");
            assertNotEquals(0, strlen);
            assertEquals(5, c.call(strlen, "j:p", p), "形「戻り:引数」（戻り値 j・引数 p）で呼ぶ");
        } finally {
            c.free(p);
        }
    }
}
