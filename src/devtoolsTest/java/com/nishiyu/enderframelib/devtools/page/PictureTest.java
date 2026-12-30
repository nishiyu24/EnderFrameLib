package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** 撮った絵を比べる（EF13-4）。 */
class PictureTest {
    private static Picture plain(int argb) {
        int[] pixels = new int[6 * 4];
        java.util.Arrays.fill(pixels, argb);
        return new Picture(6, 4, pixels);
    }

    private static Picture with(Picture base, int x, int y, int argb) {
        int[] pixels = base.pixels().clone();
        pixels[y * base.width() + x] = argb;
        return new Picture(base.width(), base.height(), pixels);
    }

    @Test
    @DisplayName("違う画素の数と、囲む箱と、赤い印が分かる")
    void findsWhereTheyDiffer() {
        Picture before = plain(0xFF336699), after = with(with(before, 1, 1, 0xFF000000), 4, 2, 0xFFFFFFFF);
        assertNull(before.from(plain(0xFF336699), 0));
        Picture.Difference d = after.from(before, 2);
        assertEquals("2 at 1,1 4x2", d.pixels() + " at " + d.x() + "," + d.y() + " " + d.width() + "x" + d.height());
        assertEquals(0xFFFF0000, d.marked().pixels()[1 * 6 + 1]);
    }

    @Test
    @DisplayName("許した差までは同じとみなす。透けた所は、見える分だけ比べる")
    void allowsSmallDifferences() {
        Picture before = plain(0xFF336699);
        assertNull(with(before, 0, 0, 0xFF35689B).from(before, 2));
        assertEquals(1, with(before, 0, 0, 0xFF36669A).from(before, 2).pixels());
        assertNull(plain(0x01FF0000).from(plain(0x0100FF00), 2), "ほとんど見えない色の違い");
        assertEquals(24, plain(0x80FF0000).from(plain(0x8000FF00), 2).pixels());
        assertThrows(IllegalArgumentException.class, () -> before.from(new Picture(1, 1, new int[1]), 0));
    }

    @Test
    @DisplayName("PNG に書いて読むと、透けた所も同じ絵に戻る")
    void survivesAFile(@TempDir Path folder) throws IOException {
        Picture picture = with(with(plain(0xFF336699), 2, 2, 0x80402010), 3, 3, 0);
        picture.write(folder.resolve("a/b.png"));
        assertEquals(picture, Picture.read(folder.resolve("a/b.png")));
    }

    @Test
    @DisplayName("前乗算の画素を、普通の色に戻す")
    void undoesPremultiplying() { assertEquals(0x80FF0000, Picture.ofPremultiplied(1, 1, new int[] {0x80800000}).pixels()[0]); }
}
