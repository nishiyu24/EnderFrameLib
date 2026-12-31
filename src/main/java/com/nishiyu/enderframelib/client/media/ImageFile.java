package com.nishiyu.enderframelib.client.media;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.SurfaceImage;
import java.awt.AlphaComposite;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.jetbrains.annotations.Nullable;

/** 画像のファイルを、エンジンに渡せる画像にする。 */
final class ImageFile {
    private static final long PNG = 0x89504E470D0A1A0AL;
    private static final short JPEG = (short) 0xFFD8;
    /** PNG の先頭から、幅と高さまでのバイト数。 */
    private static final int PNG_SIZE_END = 24;

    private ImageFile() {}

    /**
     * PNG と JPEG は、呼んだスレッドで画素にし、写真の向きに直す。中身のまま渡すと、エンジンの復号が済むまで描画のスレッドが待つ（4K で約
     * 150 ms）。ほかの形式は中身のまま渡す（動く GIF は、エンジンが中身から動かす）。寸法は復号の前に確かめる。
     *
     * <p>画素で渡した画像には、CSS の {@code image-orientation: none}（保存された向きのまま見せる）は効かない。</p>
     *
     * @return 画像でない・画素が {@code maxPixels} より多いなら null
     */
    static @Nullable HostImage read(byte[] file, long maxPixels) {
        if (file.length > EncodedImage.MAX_BYTES) return null;
        try {
            ByteBuffer head = ByteBuffer.wrap(file);
            boolean png = file.length >= PNG_SIZE_END && head.getLong() == PNG;
            long pixels = png ? pixels(head.getInt(16), head.getInt(20)) : read(file, r -> pixels(r.getWidth(0), r.getHeight(0)));
            if (pixels <= 0 || pixels > maxPixels) return null;
            if (png) return png(file);
            return head.getShort(0) == JPEG ? jpeg(file) : new EncodedImage(file);
        } catch (IOException | RuntimeException e) {
            return null; // 壊れた画像
        }
    }

    private static long pixels(int width, int height) {
        return width <= 0 || height <= 0 ? 0 : (long) width * height;
    }

    private interface Reading<T> {
        T from(ImageReader reader) throws IOException;
    }

    /** JDK の復号器で読む（読める復号器が無ければ {@link IOException}）。 */
    private static <T> T read(byte[] file, Reading<T> how) throws IOException {
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw new IOException("no reader");
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return how.from(reader);
            } finally {
                reader.dispose();
            }
        }
    }

    /** 復号器はエンジンと同じ。{@code getRGB} は白黒の画像を明るくする（61 が 134 になる）ので、描いてコピーする。 */
    private static HostImage jpeg(byte[] file) throws IOException {
        BufferedImage stored = read(file, r -> r.read(0));
        BufferedImage argb = new BufferedImage(stored.getWidth(), stored.getHeight(), BufferedImage.TYPE_INT_ARGB);
        var g = argb.createGraphics();
        g.setComposite(AlphaComposite.Src);
        g.drawImage(stored, 0, 0, null);
        g.dispose();
        return shown(file, argb.getWidth(), argb.getHeight(), ((DataBufferInt) argb.getRaster().getDataBuffer()).getData());
    }

    private static HostImage shown(byte[] file, int width, int height, int[] stored) {
        int orientation = PhotoOrientation.of(file);
        int[] argb = PhotoOrientation.turn(stored, width, height, orientation);
        return PhotoOrientation.swapsSides(orientation) ? SurfaceImage.of(height, width, argb) : SurfaceImage.of(width, height, argb);
    }

    private static HostImage png(byte[] png) throws IOException {
        try (NativeImage image = NativeImage.read(new ByteArrayInputStream(png))) {
            int[] argb = image.getPixelsRGBA();
            for (int i = 0; i < argb.length; i++) {
                int abgr = argb[i];
                argb[i] = abgr & 0xFF00FF00 | (abgr & 0xFF) << 16 | abgr >> 16 & 0xFF;
            }
            return shown(png, image.getWidth(), image.getHeight(), argb);
        }
    }
}
