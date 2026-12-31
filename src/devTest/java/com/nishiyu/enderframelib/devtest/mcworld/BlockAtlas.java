package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;

/**
 * ブロックのアトラスのコピー（不変）。エンジンの画像は縮小版（ミップマップ）を持てないので、アトラスと、Minecraft が作った縮小版を 1 枚に並べ
 * （左に元の大きさ、右に 1/2 からの縮小版を縦に）、面ごとに使う段を uv で選ぶ。動く絵は {@link AnimatedSprites} の別の 1 枚に置く。
 * 絵はリソースパックを読み終えたプレイヤーの Minecraft から実行時に取り、どこにも保存しない。
 */
final class BlockAtlas {
    /** 1 枚の画像の画素の上限（エンジンの {@code createTexture}）。 */
    private static final int MAX_PIXELS = 4096 * 4096;

    /** 絵 1 つ。 */
    static final class Sprite {
        final String name;
        /** アトラスの中の位置と大きさ（画素）。 */
        final int x, y, w, h;
        /** 描く画素の平均の色（表示の値 0〜1。光を掛けるときの基準 {@link LightBasis}）。 */
        final float r, g, b;
        /** 描く画素の平均の不透明さと、最も濃い画素の不透明さ（0〜1）。最も濃い画素が 1 になるように伸ばして置き、頂点の不透明さで戻す（{@link LightBasis.Bake#through}）。 */
        final float alpha, densest;
        /** 全ての画素が不透明か（切り抜きの下限を掛けても絵が変わらない）。 */
        final boolean solid;
        /** 薄い画素が無いか（切り抜きの下限が 0.1 でも 0.5 でも同じ絵になる）。 */
        final boolean sharp;
        /** 使える縮小の段の上限。 */
        final int levels;
        /** 動く絵なら {@link AnimatedSprites} の番号、動かなければ -1。 */
        final int animated;

        Sprite(String name, int x, int y, int w, int h, float[] mean, boolean solid, boolean sharp, int levels, int animated) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.r = mean[0];
            this.g = mean[1];
            this.b = mean[2];
            this.alpha = mean[3];
            this.densest = mean[4];
            this.solid = solid;
            this.sharp = sharp;
            this.levels = levels;
            this.animated = animated;
        }
    }

    /** アトラスの大きさ（画素）。 */
    final int width, height;
    /** 並べた 1 枚（{@code 0xAARRGGBB}）。 */
    final int[] page;
    final int pageWidth, pageHeight;
    /** 段の数（1 = 縮小版なし）と、最も細かい段（大きいリソースパックでは 1 以上から並べる）。 */
    final int levels, finest;
    final Sprite[] sprites;
    final AnimatedSprites animated;
    /** マス目 → 絵の番号 + 1。 */
    private final short[] cells;
    private final int cell, across;

    /** {@link #capture} と試験が使う。 */
    BlockAtlas(int width, int height, int[] page, int pageWidth, int pageHeight, int levels, int finest, Sprite[] sprites, AnimatedSprites animated,
                       short[] cells, int cell) {
        this.width = width;
        this.height = height;
        this.page = page;
        this.pageWidth = pageWidth;
        this.pageHeight = pageHeight;
        this.levels = levels;
        this.finest = finest;
        this.sprites = sprites;
        this.animated = animated;
        this.cells = cells;
        this.cell = cell;
        this.across = (width + cell - 1) / cell;
    }

    /** 今のアトラスをコピーする（Minecraft のスレッド）。 */
    static BlockAtlas capture(TextureAtlas atlas) {
        List<TextureAtlasSprite> all = new ArrayList<>(atlas.getTextures().values());
        int width = 0, height = 0, levels = 1, cell = 0;
        for (TextureAtlasSprite s : all) {
            SpriteContents c = s.contents();
            width = Math.max(width, Math.round(c.width() / (s.getU1() - s.getU0())));
            height = Math.max(height, Math.round(c.height() / (s.getV1() - s.getV0())));
            levels = Math.max(levels, c.byMipLevel.length);
            cell = gcd(gcd(gcd(gcd(cell, s.getX()), s.getY()), c.width()), c.height());
        }
        int finest = 0;
        while (finest < levels - 1 && pixels(width >> finest, height >> finest, levels - finest) > MAX_PIXELS) finest++;
        int baseW = width >> finest, baseH = height >> finest, kept = levels - finest;
        int pageW = pageWidth(baseW, kept), pageH = baseH;
        int[] page = new int[pageW * pageH];
        Sprite[] sprites = new Sprite[all.size()];
        AnimatedSprites.Builder moving = new AnimatedSprites.Builder();
        int across = (width + cell - 1) / cell;
        short[] cells = new short[across * ((height + cell - 1) / cell)];
        for (int i = 0; i < sprites.length; i++) {
            TextureAtlasSprite s = all.get(i);
            SpriteContents c = s.contents();
            int most = 0;
            while (most + 1 < c.byMipLevel.length && c.width() >> most + 1 > 0 && c.height() >> most + 1 > 0) most++;
            AnimationMetadataSection motion = c.metadata().getSection(AnimationMetadataSection.SERIALIZER).orElse(AnimationMetadataSection.EMPTY);
            float[] mean = new float[5];
            boolean solid = measure(c, mean);
            int number = moving.add(c, motion, most, mean[4]);
            sprites[i] = new Sprite(c.name().toString(), s.getX(), s.getY(), c.width(), c.height(), mean, solid, sharp(c.getOriginalImage()), most, number);
            for (int k = finest; k <= most && number < 0; k++) {
                int w = c.width() >> k, h = c.height() >> k;
                int ox = originX(baseW, k - finest) + (s.getX() >> k), oy = originY(baseH, k - finest) + (s.getY() >> k);
                copy(c.byMipLevel[k], 0, 0, w, h, page, oy * pageW + ox, pageW, mean[4]);
            }
            for (int y = s.getY() / cell; y < (s.getY() + c.height()) / cell; y++) {
                for (int x = s.getX() / cell; x < (s.getX() + c.width()) / cell; x++) cells[y * across + x] = (short) (i + 1);
            }
        }
        return new BlockAtlas(width, height, page, pageW, pageH, levels, finest, sprites, moving.build(), cells, cell);
    }

    private static int gcd(int a, int b) { return b == 0 ? a : gcd(b, a % b); }

    private static long pixels(int w, int h, int levels) { return (long) pageWidth(w, levels) * h; }

    // ------------------------------------------------------------------ 段の置き方（AnimatedSprites も同じ）

    static int pageWidth(int w, int levels) { return levels > 1 ? w + (w + 1) / 2 : w; }

    static int originX(int w, int level) { return level == 0 ? 0 : w; }

    static int originY(int h, int level) { return level == 0 ? 0 : h - (h >> level - 1); }

    /** 画像の一部を {@code 0xAARRGGBB} へ直し、不透明さを {@code densest} で割ってコピーする。 */
    static void copy(NativeImage from, int x0, int y0, int w, int h, int[] to, int at, int stride, float densest) {
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = argb(from.getPixelRGBA(x0 + x, y0 + y));
            to[at + y * stride + x] = densest == 1 ? p : p & 0xFFFFFF | Math.min(255, Math.round((p >>> 24) / densest)) << 24;
        }
    }

    static int argb(int abgr) { return abgr & 0xFF00FF00 | (abgr & 255) << 16 | abgr >> 16 & 255; }

    /** 全てのコマに、{@link Layer#CUTOUT} の下限と {@link Layer#MIPPED} の下限の間の画素が無いか。 */
    private static boolean sharp(NativeImage img) {
        for (int y = 0; y < img.getHeight(); y++) for (int x = 0; x < img.getWidth(); x++) {
            double a = (img.getPixelRGBA(x, y) >>> 24) / 255.0;
            if (a >= Layer.CUTOUT.alphaTest && a < Layer.MIPPED.alphaTest) return false;
        }
        return true;
    }

    private static boolean measure(SpriteContents c, float[] mean) {
        NativeImage img = c.getOriginalImage();
        double r = 0, g = 0, b = 0, n = 0;
        int drawn = 0, most = 0;
        boolean solid = true;
        for (int y = 0; y < c.height(); y++) for (int x = 0; x < c.width(); x++) {
            int p = img.getPixelRGBA(x, y), a = p >>> 24;
            solid &= a >= 128;
            r += (p & 255) * a;
            g += (p >> 8 & 255) * a;
            b += (p >> 16 & 255) * a;
            n += a;
            if (a > 0) drawn++;
            most = Math.max(most, a);
        }
        double k = n == 0 ? 0 : 1 / (n * 255);
        mean[0] = (float) Math.clamp(r * k, 0.02, 1);
        mean[1] = (float) Math.clamp(g * k, 0.02, 1);
        mean[2] = (float) Math.clamp(b * k, 0.02, 1);
        mean[3] = drawn == 0 ? 1 : (float) (n / drawn / 255);
        mean[4] = most == 0 ? 1 : most / 255f;
        return solid;
    }

    // ------------------------------------------------------------------ 引く

    /** アトラスの uv（0〜1）にある絵の番号（無ければ -1）。 */
    int find(float u, float v) {
        int x = (int) (u * width) / cell, y = (int) (v * height) / cell;
        return x < 0 || y < 0 || x >= across || y * across + x >= cells.length ? -1 : cells[y * across + x] - 1;
    }

    /** 並べた最も細かい段の画素の色（{@code 0xRRGGBB}。描かれていなければ -1）。動く絵は {@link #page} に無いので、平均の色。 */
    int texel(int x, int y) {
        int p = page[y * pageWidth + x];
        if (p >>> 24 > 25) return p & 0xFFFFFF;
        int i = find((x + 0.5f) * (1 << finest) / width, (y + 0.5f) * (1 << finest) / height);
        return i >= 0 && sprites[i].animated >= 0 ? Srgb.rgb(sprites[i].r, sprites[i].g, sprites[i].b) : -1;
    }

    /** 動かない絵の uv を、段 {@code level} の 1 枚の中の位置へ直す。 */
    float pageU(float u, int level) {
        int k = Math.max(level, finest) - finest;
        return (originX(width >> finest, k) + u * width / (1 << k + finest)) / pageWidth;
    }

    float pageV(float v, int level) {
        int k = Math.max(level, finest) - finest;
        return (originY(height >> finest, k) + v * height / (1 << k + finest)) / pageHeight;
    }
}
