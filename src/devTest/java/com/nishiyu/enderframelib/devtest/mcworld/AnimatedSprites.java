package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import org.jetbrains.annotations.Nullable;

/**
 * 動く絵（水・溶岩・火ほか）だけの 1 枚。エンジンの画像は中身を変えられないので、使っている絵のコマが進んだときに 1 枚を作り直す。
 * 小さく保つため、動かない絵とは分ける。コマの時間と補間は {@code SpriteContents.Ticker} と同じ。置き方（縮小版の並べ方）は {@link BlockAtlas} と同じ。
 */
final class AnimatedSprites {
    /** 1 つの動く絵。 */
    private static final class Moving {
        final int w, h, levels;
        /** 並びの順の、コマの番号と長さ（刻み）。 */
        final int[] frame, time;
        final boolean smooth;
        /** {@code [コマ][段]} の画素。 */
        final int[][][] pixels;
        int x, y;

        Moving(int w, int h, int levels, int[] frame, int[] time, boolean smooth, int[][][] pixels) {
            this.w = w;
            this.h = h;
            this.levels = levels;
            this.frame = frame;
            this.time = time;
            this.smooth = smooth;
            this.pixels = pixels;
        }

        int total() { return Arrays.stream(time).sum(); }
    }

    /** 絵を集めて置き場所を決める。 */
    static final class Builder {
        private final List<Moving> all = new ArrayList<>();

        /** 動く絵なら足して番号を、動かなければ -1 を返す。 */
        int add(SpriteContents c, AnimationMetadataSection motion, int levels, float densest) {
            NativeImage img = c.getOriginalImage();
            int across = img.getWidth() / c.width(), count = across * (img.getHeight() / c.height());
            List<int[]> order = new ArrayList<>();
            motion.forEachFrame((index, time) -> { if (time > 0 && index >= 0 && index < count) order.add(new int[] {index, time}); });
            if (order.isEmpty()) for (int i = 0; i < count; i++) order.add(new int[] {i, Math.max(1, motion.getDefaultFrameTime())});
            if (order.size() <= 1) return -1;
            int[][][] pixels = new int[count][][];
            for (int[] o : order) {
                int f = o[0];
                if (pixels[f] != null) continue;
                pixels[f] = new int[levels + 1][];
                for (int k = 0; k <= levels; k++) {
                    int w = c.width() >> k, h = c.height() >> k;
                    pixels[f][k] = new int[w * h];
                    BlockAtlas.copy(c.byMipLevel[k], f % across * c.width() >> k, f / across * c.height() >> k, w, h, pixels[f][k], 0, w, densest);
                }
            }
            all.add(new Moving(c.width(), c.height(), levels, order.stream().mapToInt(o -> o[0]).toArray(), order.stream().mapToInt(o -> o[1]).toArray(),
                    motion.isInterpolatedFrames(), pixels));
            return all.size() - 1;
        }

        AnimatedSprites build() { return new AnimatedSprites(all.toArray(new Moving[0])); }
    }

    private final Moving[] all;
    /** 元の大きさの絵を並べた所の大きさと、縮小版を含む 1 枚の大きさ。 */
    private final int width, height;
    final int pageWidth, pageHeight, levels;

    private AnimatedSprites(Moving[] all) {
        this.all = all;
        int most = 0, area = 0, widest = 16;
        for (Moving m : all) {
            most = Math.max(most, m.levels);
            area += m.w * m.h;
            widest = Math.max(widest, m.w);
        }
        int w = widest;
        while (w * w < area) w *= 2;
        // 高い順に棚へ並べる。縮小版の画素がそろうよう、幅も高さも 2^段 の倍数の所へ置く
        int unit = 1 << most, x = 0, y = 0, shelf = 0;
        for (Moving m : Arrays.stream(all).sorted(Comparator.comparingInt(m -> -m.h)).toList()) {
            int mw = up(m.w, unit), mh = up(m.h, unit);
            if (x + mw > w) {
                x = 0;
                y += shelf;
                shelf = 0;
            }
            m.x = x;
            m.y = y;
            x += mw;
            shelf = Math.max(shelf, mh);
        }
        width = w;
        height = Math.max(unit, y + shelf);
        levels = most + 1;
        pageWidth = BlockAtlas.pageWidth(width, levels);
        pageHeight = height;
    }

    private static int up(int v, int unit) { return (v + unit - 1) / unit * unit; }

    int count() { return all.length; }

    /** 動く絵 {@code number} の、絵の中の位置（画素）を、1 枚の中の uv へ直す。 */
    float pageU(int number, float px, int level) { return (BlockAtlas.originX(width, level) + (all[number].x + px) / (1 << level)) / pageWidth; }

    float pageV(int number, float py, int level) { return (BlockAtlas.originY(height, level) + (all[number].y + py) / (1 << level)) / pageHeight; }

    // ------------------------------------------------------------------ コマ（論理の側）

    private int @Nullable [] page;
    /** 絵ごとの、最後に置いた見え方（コマ・次のコマ・混ぜる割合）。 */
    private long[] shown = {};

    /**
     * {@code used} の絵を、始まりから {@code tick} 刻みの見え方にした 1 枚（前に渡した 1 枚と同じなら null）。返した配列は次に呼ぶまで使える。
     */
    int @Nullable [] at(long tick, int[] used) {
        boolean first = page == null;
        if (first) {
            page = new int[pageWidth * pageHeight];
            shown = new long[all.length];
            Arrays.fill(shown, -1);
        }
        boolean changed = first;
        for (int i = 0; i < all.length; i++) {
            if (!first && used[i] <= 0) continue;
            Moving m = all[i];
            int t = (int) Math.floorMod(tick, (long) m.total()), f = 0;
            while (t >= m.time[f]) t -= m.time[f++];
            int from = m.frame[f], to = m.frame[(f + 1) % m.frame.length], mix = m.smooth && t > 0 && from != to ? 256 * t / m.time[f] : 0;
            long look = (long) from << 40 | (long) (mix == 0 ? from : to) << 16 | mix;
            if (shown[i] == look) continue;
            shown[i] = look;
            changed = true;
            for (int k = 0; k <= m.levels; k++) put(m, k, m.pixels[from][k], m.pixels[to][k], mix);
        }
        return changed ? page : null;
    }

    private void put(Moving m, int k, int[] a, int[] b, int mix) {
        int w = m.w >> k, h = m.h >> k, at = (BlockAtlas.originY(height, k) + (m.y >> k)) * pageWidth + BlockAtlas.originX(width, k) + (m.x >> k);
        for (int y = 0; y < h; y++) {
            for (int x = 0, i = y * w, o = at + y * pageWidth; x < w; x++, i++, o++) page[o] = mix == 0 ? a[i] : mix(a[i], b[i], mix);
        }
    }

    /** 色だけを混ぜる（不透明さは今のコマのまま。Minecraft と同じ）。 */
    private static int mix(int a, int b, int k) {
        int r = (a >> 16 & 255) * (256 - k) + (b >> 16 & 255) * k >> 8, g = (a >> 8 & 255) * (256 - k) + (b >> 8 & 255) * k >> 8;
        return a & 0xFF000000 | r << 16 | g << 8 | (a & 255) * (256 - k) + (b & 255) * k >> 8;
    }
}
