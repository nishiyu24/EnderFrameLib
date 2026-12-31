package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;

import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.function.Consumer;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/** 毎フレーム、映っているものの中から決めた色の画素を探す。ページに塗った目印が、どのフレームでどこに出たかが分かる。 */
final class Marks implements AutoCloseable {
    /** 色の画素を囲む四角（窓の画素。左上が原点で、右と下は含まない）。 */
    record Box(int left, int top, int right, int bottom) {}

    private final int[] colors;
    private final Consumer<@Nullable Box[]> each;
    private final Consumer<RenderFrameEvent.Post> after = event -> look();
    private ByteBuffer bytes = ByteBuffer.allocateDirect(0);
    private int[] pixels = {};

    /** 1 フレームを描き終えるたびに、{@code colors}（{@code 0xRRGGBB}）の四角を {@code each} へ渡す（出ていない色は null）。 */
    Marks(Consumer<@Nullable Box[]> each, int... colors) {
        this.each = each;
        this.colors = colors;
        doing(() -> NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, after));
    }

    @Override
    public void close() { doing(() -> NeoForge.EVENT_BUS.unregister(after)); }

    private void look() {
        int[] size = Picture.size();
        int w = size[0], h = size[1];
        if (pixels.length != w * h) {
            pixels = new int[w * h];
            bytes = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.LITTLE_ENDIAN);
        }
        Picture.read(bytes);
        IntBuffer from = bytes.asIntBuffer();
        from.get(pixels);
        Box[] found = new Box[colors.length];
        for (int i = 0; i < colors.length; i++) found[i] = find(colors[i], w, h);
        each.accept(found);
    }

    private @Nullable Box find(int rgb, int w, int h) {
        int want = rgb >> 16 & 0xFF | rgb & 0xFF00 | (rgb & 0xFF) << 16; // 読んだ画素は、下の位から赤・緑・青
        int left = w, right = -1, low = h, high = -1;
        for (int y = 0, at = 0; y < h; y++) for (int x = 0; x < w; x++, at++) {
            if ((pixels[at] & 0xFFFFFF) != want) continue;
            left = Math.min(left, x);
            right = Math.max(right, x);
            low = Math.min(low, y);
            high = Math.max(high, y);
        }
        return right < 0 ? null : new Box(left, h - 1 - high, right + 1, h - low);
    }
}
