package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.scene3d.BufferAttribute;
import io.github.bulixengine.extension.scene3d.BufferGeometry;
import java.util.Arrays;

/** 空の形を組む、使い回しの置き場（論理の側だけ）。頂点は 4 つで 1 つの四角形。 */
final class Shape {
    private float[] position = new float[12 * 64], uv = new float[8 * 64], color = new float[16 * 64], normal = new float[12 * 64];
    private int[] index = new int[6 * 64];
    private int n;

    void clear() { n = 0; }

    /** 頂点を 1 つ足す（色は表示の値）。 */
    void vertex(double x, double y, double z, double u, double v, double r, double g, double b, double a) {
        if (n * 3 == position.length) {
            position = Arrays.copyOf(position, n * 6);
            uv = Arrays.copyOf(uv, n * 4);
            color = Arrays.copyOf(color, n * 8);
            normal = new float[n * 6];
            index = new int[n * 3];
        }
        position[n * 3] = (float) x;
        position[n * 3 + 1] = (float) y;
        position[n * 3 + 2] = (float) z;
        uv[n * 2] = (float) u;
        uv[n * 2 + 1] = (float) v;
        color[n * 4] = (float) Math.clamp(r, 0, 1);
        color[n * 4 + 1] = (float) Math.clamp(g, 0, 1);
        color[n * 4 + 2] = (float) Math.clamp(b, 0, 1);
        color[n * 4 + 3] = (float) Math.clamp(a, 0, 1);
        n++;
    }

    void commit(BufferGeometry to) {
        int quads = n / 4;
        for (int i = 0; i < quads; i++) MeshFiller.quad(index, i * 6, i * 4);
        for (int i = 1; i < n * 3; i += 3) normal[i] = 1;
        to.setAttribute("position", new BufferAttribute(position, 3)).setAttribute("uv", new BufferAttribute(uv, 2)).setAttribute("color", new BufferAttribute(color, 4))
                .setAttribute("normal", new BufferAttribute(normal, 3)).setIndex(index);
        to.update(quads * 4, quads * 6);
    }
}
