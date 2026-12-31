package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.SurfaceImage;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** 画像のファイルを画素にする（EF3-16）。サンプルは、同じファイルを中身のまま渡したときの、エンジンの絵。 */
class ImageFileTest {
    private static final int W = 80, H = 64;

    /** 四隅の色が違う、縦横の違う絵。JPEG でもにじまないように、色の境を 16 画素ごとにする。 */
    private static BufferedImage corners(int type) {
        BufferedImage image = new BufferedImage(48, 32, type);
        Color[] colors = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.BLACK, Color.CYAN};
        var g = image.createGraphics();
        for (int i = 0; i < 6; i++) {
            g.setColor(colors[i]);
            g.fillRect(i % 3 * 16, i / 3 * 16, 16, 16);
        }
        g.dispose();
        return image;
    }

    private static byte[] file(BufferedImage image, String format) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    /** 向きのタグだけを持つ TIFF の頭。 */
    private static byte[] tiff(int orientation, ByteOrder order) {
        return ByteBuffer.allocate(26).order(order).put((byte) (order == ByteOrder.LITTLE_ENDIAN ? 'I' : 'M')).put((byte) (order == ByteOrder.LITTLE_ENDIAN ? 'I' : 'M'))
                .putShort((short) 42).putInt(8).putShort((short) 1).putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientation).array();
    }

    private static byte[] join(byte[] file, int at, byte[] part) {
        return ByteBuffer.allocate(file.length + part.length).put(file, 0, at).put(part).put(file, at, file.length - at).array();
    }

    private static byte[] jpeg(int orientation, ByteOrder order) throws Exception {
        byte[] tiff = tiff(orientation, order);
        byte[] exif = ByteBuffer.allocate(10 + tiff.length).putShort((short) 0xFFE1).putShort((short) (8 + tiff.length)).put(new byte[] {'E', 'x', 'i', 'f', 0, 0}).put(tiff).array();
        return join(file(corners(BufferedImage.TYPE_INT_RGB), "jpg"), 2, exif);
    }

    private static byte[] chunk(int orientation) {
        byte[] tiff = tiff(orientation, ByteOrder.BIG_ENDIAN);
        ByteBuffer chunk = ByteBuffer.allocate(12 + tiff.length).putInt(tiff.length).put(new byte[] {'e', 'X', 'I', 'f'}).put(tiff);
        CRC32 crc = new CRC32();
        crc.update(chunk.array(), 4, 4 + tiff.length);
        return chunk.putInt((int) crc.getValue()).array();
    }

    /** 見出し（IHDR）のすぐ後に向きを入れた PNG。 */
    private static byte[] png(int orientation) throws Exception {
        return join(file(corners(BufferedImage.TYPE_INT_ARGB), "png"), 33, chunk(orientation));
    }

    /** エンジンが描いた画素。 */
    private static int[] drawn(HostImage image) throws Exception {
        assertNotNull(image);
        try (View v = BulixEngine.html("<body style='margin:0;background:#fff'><img src='a:b' style='display:block'>").size(W, H).clearColor(0xFFFFFFFF).images(src -> image).build()) {
            int[] blank = new int[W * H], pixels = blank;
            Arrays.fill(blank, 0xFFFFFFFF);
            for (int i = 0; i < 400 && (i == 0 || Arrays.equals(blank, pixels)); i++) {
                v.frame(16L * i, true);
                pixels = v.pixels().clone();
                if (Arrays.equals(blank, pixels)) Thread.sleep(5);
            }
            return pixels;
        }
    }

    private static void sameAsTheEngine(byte[] file, String what) throws Exception {
        HostImage read = ImageFile.read(file, 1 << 20);
        assertInstanceOf(SurfaceImage.class, read, what);
        int[] expected = drawn(new EncodedImage(file)), actual = drawn(read);
        for (int i = 0; i < expected.length; i++) {
            assertEquals(Integer.toHexString(expected[i]), Integer.toHexString(actual[i]), what + " の (" + i % W + ", " + i / W + ")");
        }
    }

    @Test
    void aPhotoIsTurnedAsTheEngineTurnsIt() throws Exception {
        for (int orientation = 0; orientation <= 9; orientation++) {
            sameAsTheEngine(jpeg(orientation, ByteOrder.LITTLE_ENDIAN), "JPEG の向き " + orientation);
            sameAsTheEngine(jpeg(orientation, ByteOrder.BIG_ENDIAN), "JPEG（MM）の向き " + orientation);
            sameAsTheEngine(png(orientation), "PNG の向き " + orientation);
        }
    }

    @Test
    void anOrientationAfterThePixelsIsIgnored() throws Exception {
        byte[] png = file(corners(BufferedImage.TYPE_INT_ARGB), "png");
        sameAsTheEngine(join(png, png.length - 12, chunk(6)), "画素の後ろの向き");
    }

    @Test
    void aBrokenOrientationIsNoOrientation() throws Exception {
        byte[] jpeg = jpeg(6, ByteOrder.LITTLE_ENDIAN);
        for (int at = 6; at < 38; at++) { // APP1 の中のどのバイトが壊れても、読むか、向き無しにする
            byte[] broken = jpeg.clone();
            broken[at] = (byte) 0xFF;
            sameAsTheEngine(broken, at + " バイト目の壊れた向き");
        }
    }

    /** エンジンの復号は、白黒の画像を明るくする（61 が 134 になる）。 */
    @Test
    void aGrayscaleJpegKeepsItsColour() throws Exception {
        BufferedImage gray = new BufferedImage(8, 8, BufferedImage.TYPE_BYTE_GRAY);
        for (int i = 0; i < 64; i++) gray.getRaster().setSample(i % 8, i / 8, 0, 61);
        assertEquals("ff3d3d3d", Integer.toHexString(assertInstanceOf(SurfaceImage.class, ImageFile.read(file(gray, "jpg"), 64)).argb()[0]));
    }

    @Test
    void aBrokenOrTooLargeJpegIsRefused() throws Exception {
        byte[] jpeg = file(corners(BufferedImage.TYPE_INT_RGB), "jpg");
        assertNull(ImageFile.read(jpeg, 48 * 32 - 1), "画素の数の上限");
        assertNull(ImageFile.read(Arrays.copyOf(jpeg, 10), 1 << 20), "途中で切れた見出し");
    }

    /** 動く GIF は、エンジンが中身から動かす。 */
    @Test
    void aGifStaysAFile() throws Exception {
        assertInstanceOf(EncodedImage.class, ImageFile.read(file(corners(BufferedImage.TYPE_INT_RGB), "gif"), 1 << 20));
    }
}
