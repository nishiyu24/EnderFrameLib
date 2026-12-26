package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.Arrays;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import org.jetbrains.annotations.Nullable;

/** 1 つの区画の形（不変）。Minecraft の組み立てが出した頂点のまま持ち、光・縮小の段・並び順は {@link MeshFiller} が後から当てる。 */
final class SectionMesh {
    /** 1 つの描き方の組の四角形の列。頂点は四角形ごとに 4 つ。 */
    static final class Quads {
        /** 区画の角からの位置（xyz）。 */
        final float[] position;
        /** アトラスの uv（0〜1）。 */
        final float[] uv;
        /** Minecraft が決めた色（バイオームの色 × 面の明るさ × 角の陰。{@code 0xAARRGGBB}）。 */
        final int[] color;
        /** 光（下位 16 ビット = ブロック、上位 = 空。0〜240）。 */
        final int[] light;
        /** 四角形ごとの絵の番号。 */
        final short[] sprite;
        /** 四角形ごとの、1 ブロックあたりの絵の画素の数と、面の向き（xyz）。 */
        final float[] density, normal;
        /** 透ける組だけ: 頂点ごとの、向こうに見える物の色（{@code 0xRRGGBB}。分からなければ -1）と、そこの光。 */
        final int @Nullable [] behind, behindLight;

        Quads(float[] position, float[] uv, int[] color, int[] light, short[] sprite, float[] density, float[] normal, int @Nullable [] behind, int @Nullable [] behindLight) {
            this.position = position;
            this.uv = uv;
            this.color = color;
            this.light = light;
            this.sprite = sprite;
            this.density = density;
            this.normal = normal;
            this.behind = behind;
            this.behindLight = behindLight;
        }

        int count() { return sprite.length; }
    }

    static final SectionMesh EMPTY = new SectionMesh(new Quads[Layer.GROUPS], null, new int[0]);

    /** 組ごと（無ければ null）。 */
    final Quads[] groups;
    /** 面から面へ見通せるか（null = 遮る物が無い）。 */
    @Nullable
    final VisibilitySet sight;
    /** 使っている動く絵の番号（重なりなし）。 */
    final int[] animated;
    final int quads;

    SectionMesh(Quads[] groups, @Nullable VisibilitySet sight, int[] animated) {
        this.groups = groups;
        this.sight = sight;
        this.animated = animated;
        this.quads = Arrays.stream(groups).mapToInt(q -> q == null ? 0 : q.count()).sum();
    }
}
