package com.nishiyu.enderframelib.client.media;

import com.mojang.blaze3d.platform.NativeImage;
import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.SurfaceImage;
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
    /** PNG の先頭から、幅と高さまでのバイト数。 */
    private static final int PNG_SIZE_END = 24;

    private ImageFile() {}

    /**
     * PNG は呼んだスレッドで画素にする。中身のまま渡すと、エンジンの復号が済むまで描画のスレッドが待つ（4K で約 150 ms）。Minecraft の復号器が
     * 読まない形式（JPEG・GIF ほか）は、中身のまま渡す。寸法は復号の前に確かめる。
     *
     * @return 画像でない・画素が {@code maxPixels} より多いなら null
     */
    static @Nullable HostImage read(byte[] file, long maxPixels) {
        if (file.length > EncodedImage.MAX_BYTES) return null;
        try {
            ByteBuffer head = ByteBuffer.wrap(file);
            boolean png = file.length >= PNG_SIZE_END && head.getLong() == PNG;
            long pixels = png ? pixels(head.getInt(16), head.getInt(20)) : pixelsInHeader(file);
            if (pixels <= 0 || pixels > maxPixels) return null;
            return png ? decode(file) : new EncodedImage(file);
        } catch (IOException | RuntimeException e) {
            return null; // 壊れた画像
        }
    }

    private static long pixels(int width, int height) {
        return width <= 0 || height <= 0 ? 0 : (long) width * height;
    }

    private static long pixelsInHeader(byte[] file) throws IOException {
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(file))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return 0;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return pixels(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        }
    }

    private static HostImage decode(byte[] png) throws IOException {
        try (NativeImage image = NativeImage.read(new ByteArrayInputStream(png))) {
            int[] argb = image.getPixelsRGBA();
            for (int i = 0; i < argb.length; i++) {
                int abgr = argb[i];
                argb[i] = abgr & 0xFF00FF00 | (abgr & 0xFF) << 16 | abgr >> 16 & 0xFF;
            }
            return SurfaceImage.of(image.getWidth(), image.getHeight(), argb);
        }
    }
}
