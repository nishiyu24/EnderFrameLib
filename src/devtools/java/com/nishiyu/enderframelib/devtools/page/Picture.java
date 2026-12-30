package com.nishiyu.enderframelib.devtools.page;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.jetbrains.annotations.Nullable;

/**
 * 撮った絵。
 *
 * @param pixels 画素（前乗算でない ARGB。行は上から）
 */
public record Picture(int width, int height, int[] pixels) {
    /**
     * 2 枚の違い。
     *
     * @param pixels 違う画素の数
     * @param x      違う所を囲む箱（{@code y}・{@code width}・{@code height} も）
     * @param marked 後の絵を薄くし、違う画素を赤くしたもの
     */
    public record Difference(int pixels, int x, int y, int width, int height, Picture marked) {}

    public Picture {
        if (width < 1 || height < 1 || pixels.length != width * height) throw new IllegalArgumentException(width + " x " + height + ", " + pixels.length);
    }

    static Picture ofPremultiplied(int width, int height, int[] pixels) {
        int[] straight = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            int p = pixels[i], a = p >>> 24;
            straight[i] = a == 255 ? p : a == 0 ? 0 : a << 24 | undo(p >> 16 & 255, a) << 16 | undo(p >> 8 & 255, a) << 8 | undo(p & 255, a);
        }
        return new Picture(width, height, straight);
    }

    private static int undo(int c, int a) { return Math.min(255, (c * 255 + a / 2) / a); }

    /**
     * 前の絵 {@code before} との違い（無ければ null）。色と不透明度の差が、どれも {@code tolerance}（0〜255）までなら同じとみなす。大きさの違う絵は
     * 比べない（{@link IllegalArgumentException}）。
     */
    public @Nullable Difference from(Picture before, int tolerance) {
        if (before.width != width || before.height != height) throw new IllegalArgumentException("the pictures differ in size");
        int count = 0, left = width, top = height, right = -1, bottom = -1;
        int[] marked = new int[pixels.length];
        for (int i = 0; i < pixels.length; i++) {
            if (same(before.pixels[i], pixels[i], tolerance)) {
                marked[i] = faint(pixels[i]);
                continue;
            }
            marked[i] = 0xFFFF0000;
            int x = i % width, y = i / width;
            count++;
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
        return count == 0 ? null : new Difference(count, left, top, right - left + 1, bottom - top + 1, new Picture(width, height, marked));
    }

    private static boolean same(int a, int b, int tolerance) {
        if (a == b) return true;
        int aa = a >>> 24, ba = b >>> 24;
        if (Math.abs(aa - ba) > tolerance) return false;
        for (int shift = 0; shift <= 16; shift += 8) if (Math.abs((a >> shift & 255) * aa - (b >> shift & 255) * ba) > tolerance * 255) return false; // 透けた所の色は、見える分だけ比べる
        return true;
    }

    /** 白に 3 割だけ重ねた灰色。 */
    private static int faint(int p) {
        int grey = ((p >> 16 & 255) * 3 + (p >> 8 & 255) * 6 + (p & 255)) / 10, on = 255 - (255 - grey) * (p >>> 24) / 255 * 3 / 10;
        return 0xFF000000 | on << 16 | on << 8 | on;
    }

    /** 左上が（{@code x}, {@code y}）の所を切り取る。絵の外は切り、残らなければ null。 */
    public @Nullable Picture part(int x, int y, int w, int h) {
        int left = Math.max(0, x), top = Math.max(0, y), right = Math.min(width, x + w), bottom = Math.min(height, y + h);
        if (right <= left || bottom <= top) return null;
        int[] out = new int[(right - left) * (bottom - top)];
        for (int row = top; row < bottom; row++) System.arraycopy(pixels, row * width + left, out, (row - top) * (right - left), right - left);
        return new Picture(right - left, bottom - top, out);
    }

    /** 透けた所の後ろに、色 {@code argb} を敷く。 */
    public Picture on(int argb) {
        int[] out = new int[pixels.length];
        for (int i = 0; i < out.length; i++) {
            int p = pixels[i], a = p >>> 24, mixed = 0xFF000000;
            for (int shift = 0; shift <= 16; shift += 8) mixed |= ((p >> shift & 255) * a + (argb >> shift & 255) * (255 - a) + 127) / 255 << shift;
            out[i] = mixed;
        }
        return new Picture(width, height, out);
    }

    /** 長い辺が {@code side} に収まる大きさに縮める（収まっていれば、そのまま）。 */
    public Picture within(int side) {
        int most = Math.max(width, height);
        if (most <= side) return this;
        int w = Math.max(1, Math.round((float) width * side / most)), h = Math.max(1, Math.round((float) height * side / most));
        BufferedImage small = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = small.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(image(), 0, 0, w, h, null);
        g.dispose();
        return new Picture(w, h, small.getRGB(0, 0, w, h, null, 0, w));
    }

    private BufferedImage image() {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        return image;
    }

    public byte[] png() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image(), "png", out)) throw new IOException("no PNG writer");
        return out.toByteArray();
    }

    public void write(Path png) throws IOException {
        Files.createDirectories(png.toAbsolutePath().getParent());
        Files.write(png, png());
    }

    public static Picture read(Path png) throws IOException {
        BufferedImage image;
        try (var in = Files.newInputStream(png)) {
            image = ImageIO.read(in);
        }
        if (image == null) throw new IOException("not a picture: " + png);
        int w = image.getWidth(), h = image.getHeight();
        return new Picture(w, h, image.getRGB(0, 0, w, h, null, 0, w));
    }

    @Override public boolean equals(Object o) { return o instanceof Picture p && p.width == width && p.height == height && Arrays.equals(p.pixels, pixels); }

    @Override public int hashCode() { return 31 * width + Arrays.hashCode(pixels); }

    @Override public String toString() { return "Picture[" + width + " x " + height + "]"; }
}
