package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.Arrays;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.jetbrains.annotations.Nullable;

/** Minecraft の組み立てが出す頂点を、描き方の組ごとの四角形に集める（1 つの組み立てが 1 つのスレッドで使う）。 */
final class QuadSink {
    /** 1 つの組の、伸びる置き場。 */
    private static final class Grown {
        float[] position = new float[12 * 64], uv = new float[8 * 64], density = new float[64], normal = new float[3 * 64];
        int[] color = new int[4 * 64], light = new int[4 * 64];
        short[] sprite = new short[64];
        int[] behind = new int[4 * 64], behindLight = new int[4 * 64];
        int n;

        void room() {
            if (n < sprite.length) return;
            int to = n * 2;
            position = Arrays.copyOf(position, to * 12);
            uv = Arrays.copyOf(uv, to * 8);
            density = Arrays.copyOf(density, to);
            normal = Arrays.copyOf(normal, to * 3);
            color = Arrays.copyOf(color, to * 4);
            light = Arrays.copyOf(light, to * 4);
            sprite = Arrays.copyOf(sprite, to);
            behind = Arrays.copyOf(behind, to * 4);
            behindLight = Arrays.copyOf(behindLight, to * 4);
        }

        /**
         * 詰めた写し。{@code backward} なら後ろから順に置く: エンジンの深さの比べ方は「より手前」だけを通すので、同じ所に重なる面は先に描いた方が残る。
         * Minecraft は「同じか手前」を通して後に描いた方が残る（草ブロックの側面の、色の付いた上の面）ので、順を逆にして同じ絵にする。
         */
        SectionMesh.Quads trimmed(boolean backward) {
            if (!backward) {
                return new SectionMesh.Quads(Arrays.copyOf(position, n * 12), Arrays.copyOf(uv, n * 8), Arrays.copyOf(color, n * 4), Arrays.copyOf(light, n * 4),
                        Arrays.copyOf(sprite, n), Arrays.copyOf(density, n), Arrays.copyOf(normal, n * 3), Arrays.copyOf(behind, n * 4), Arrays.copyOf(behindLight, n * 4));
            }
            SectionMesh.Quads q = new SectionMesh.Quads(new float[n * 12], new float[n * 8], new int[n * 4], new int[n * 4], new short[n], new float[n], new float[n * 3], null, null);
            for (int i = 0, o = n - 1; i < n; i++, o--) {
                System.arraycopy(position, i * 12, q.position, o * 12, 12);
                System.arraycopy(uv, i * 8, q.uv, o * 8, 8);
                System.arraycopy(color, i * 4, q.color, o * 4, 4);
                System.arraycopy(light, i * 4, q.light, o * 4, 4);
                System.arraycopy(normal, i * 3, q.normal, o * 3, 3);
                q.sprite[o] = sprite[i];
                q.density[o] = density[i];
            }
            return q;
        }
    }

    /** 1 つの {@code RenderType} の頂点の受け口。四角形の途中の頂点を自分で持つので、いくつもの受け口へ交互に書いてもよい。 */
    private final class Consumer implements VertexConsumer {
        private final RenderType type;
        private final float[] p = new float[12], t = new float[8];
        private final int[] c = new int[4], l = new int[4];
        /** 書いている頂点（まだ無ければ -1）。 */
        private int at = -1;

        Consumer(RenderType type) { this.type = type; }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (at == 3) finish();
            at++;
            p[at * 3] = x;
            p[at * 3 + 1] = y;
            p[at * 3 + 2] = z;
            c[at] = -1;
            l[at] = 0;
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            addVertex(x, y, z);
            c[at] = color;
            t[at * 2] = u;
            t[at * 2 + 1] = v;
            l[at] = light;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            c[at] = (a & 255) << 24 | (r & 255) << 16 | (g & 255) << 8 | b & 255;
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            t[at * 2] = u;
            t[at * 2 + 1] = v;
            return this;
        }

        @Override public VertexConsumer setUv1(int u, int v) { return this; }

        @Override
        public VertexConsumer setUv2(int block, int sky) {
            l[at] = block & 0xFFFF | sky << 16;
            return this;
        }

        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }

        /** 4 つそろった四角形を組へ移す。 */
        void finish() {
            if (at != 3) {
                at = -1;
                return;
            }
            at = -1;
            put(type, p, t, c, l);
        }
    }

    private final BlockAtlas atlas;
    private final Grown[] groups = new Grown[Layer.GROUPS];
    private final Consumer[] consumers;
    private final IntOpenHashSet animated = new IntOpenHashSet();
    /** 同じブロックの 2 つ目からの描き方の面を、外へずらす長さ（0 ならずらさない）。 */
    private float lift;
    /** これから書く透ける面の、4 つの角で向こうに見える物（無ければ null）と、そのブロックの位置。 */
    private int @Nullable [] behind, behindLight;
    private int blockX, blockZ;

    QuadSink(BlockAtlas atlas) {
        this.atlas = atlas;
        var types = RenderType.chunkBufferLayers();
        consumers = new Consumer[types.size()];
        for (int i = 0; i < consumers.length; i++) consumers[i] = new Consumer(types.get(i));
    }

    VertexConsumer consumer(RenderType type) {
        for (Consumer c : consumers) if (c.type == type) return c;
        throw new IllegalArgumentException("not a chunk layer: " + type);
    }

    /**
     * これから書く面を、面の向きへ {@code lift} ブロックだけずらす。1 つの模型が描き方を 2 つ以上使って同じ所に重ねる（他の MOD の光る鉱石など）と、
     * 組をまたぐ順は選べないので、後の描き方を手前に出して残す。
     */
    void lift(float lift) {
        for (Consumer c : consumers) c.finish();
        this.lift = lift;
    }

    /** 絵の平均の色（{@code 0xRRGGBB}）。 */
    int mean(TextureAtlasSprite sprite) {
        int i = atlas.find((sprite.getU0() + sprite.getU1()) / 2, (sprite.getV0() + sprite.getV1()) / 2);
        return i < 0 ? -1 : Srgb.rgb(atlas.sprites[i].r, atlas.sprites[i].g, atlas.sprites[i].b);
    }

    /** これから書く透ける面の、向こうに見える物の色（分からなければ -1）と光。角の順は {@code x + 2z}。null なら全て分からない。 */
    void behind(int @Nullable [] rgb, int @Nullable [] light, int x, int z) {
        for (Consumer c : consumers) c.finish();
        behind = rgb;
        behindLight = light;
        blockX = x;
        blockZ = z;
    }

    private void put(RenderType type, float[] p, float[] t, int[] c, int[] l) {
        int number = atlas.find((t[0] + t[2] + t[4] + t[6]) / 4, (t[1] + t[3] + t[5] + t[7]) / 4);
        BlockAtlas.Sprite s = number < 0 ? null : atlas.sprites[number];
        boolean moves = s != null && s.animated >= 0;
        if (moves) animated.add(s.animated);
        int group = Layer.of(type, s).group(moves);
        Grown g = groups[group];
        if (g == null) g = groups[group] = new Grown();
        g.room();
        // 対角線の外積: 向きと、面積の 2 倍
        float ax = p[6] - p[0], ay = p[7] - p[1], az = p[8] - p[2], bx = p[9] - p[3], by = p[10] - p[4], bz = p[11] - p[5];
        float nx = ay * bz - az * by, ny = az * bx - ax * bz, nz = ax * by - ay * bx, area = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        float inv = area > 1e-9f ? 1 / area : 0;
        nx *= inv;
        ny *= inv;
        nz *= inv;
        float texels = Math.abs((t[4] - t[0]) * (t[7] - t[3]) - (t[5] - t[1]) * (t[6] - t[2])) * atlas.width * atlas.height;
        int n = g.n++;
        System.arraycopy(p, 0, g.position, n * 12, 12);
        if (lift != 0) for (int i = 0; i < 4; i++) {
            g.position[n * 12 + i * 3] += nx * lift;
            g.position[n * 12 + i * 3 + 1] += ny * lift;
            g.position[n * 12 + i * 3 + 2] += nz * lift;
        }
        System.arraycopy(t, 0, g.uv, n * 8, 8);
        System.arraycopy(c, 0, g.color, n * 4, 4);
        System.arraycopy(l, 0, g.light, n * 4, 4);
        g.sprite[n] = (short) number;
        for (int k = 0; k < 4; k++) {
            int corner = (p[k * 3] - blockX > 0.5f ? 1 : 0) + (p[k * 3 + 2] - blockZ > 0.5f ? 2 : 0);
            boolean unknown = behind == null || ny < 0; // 下から見る面の向こうは、底ではない
            g.behind[n * 4 + k] = unknown ? -1 : behind[corner];
            g.behindLight[n * 4 + k] = unknown ? 0 : behindLight[corner];
        }
        g.density[n] = type == RenderType.cutout() ? 0 : (float) Math.sqrt(texels * inv); // 0 なら、いつも元の大きさの絵
        g.normal[n * 3] = nx;
        g.normal[n * 3 + 1] = ny;
        g.normal[n * 3 + 2] = nz;
    }

    /** 集めた形（これで終わり）。 */
    SectionMesh mesh(@Nullable VisibilitySet sight) {
        for (Consumer c : consumers) c.finish();
        SectionMesh.Quads[] out = new SectionMesh.Quads[groups.length];
        for (int i = 0; i < out.length; i++) if (groups[i] != null) out[i] = groups[i].trimmed(Layer.ofGroup(i) != Layer.TRANSLUCENT);
        return new SectionMesh(out, sight, animated.toIntArray());
    }
}
