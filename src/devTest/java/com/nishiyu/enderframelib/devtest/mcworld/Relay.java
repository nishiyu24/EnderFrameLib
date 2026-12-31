package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * Minecraft が GL へ直接描く物（雨と雪・ワールドの境界・水の中や炎の画面の効果）の頂点の受け口。描く処理を呼ぶ間だけ {@code Tesselator} と入れ替え、頂点は
 * {@link Catcher} へ渡す。GL へ出る分は、面積の無い四角形 1 つにする。
 */
final class Relay extends Tesselator {
    private static Relay only;

    private final ByteBufferBuilder scrap = new ByteBufferBuilder(256);
    private Function<Paint.Reading, VertexConsumer> to;

    private Relay() { super(16); }

    /** {@code draw} が GL へ直接描く頂点を、その時の状態を読んだ見せ方の受け口 {@code to} へ流す。 */
    static void run(Function<Paint.Reading, VertexConsumer> to, Runnable draw) {
        if (only == null) only = new Relay();
        Tesselator held = Tesselator.getInstance();
        only.to = to;
        ClientParts.set(ClientParts.TESSELATOR, null, only);
        try {
            Paint.keeping(draw);
        } finally {
            ClientParts.set(ClientParts.TESSELATOR, null, held);
            only.to = null;
        }
    }

    @Override public BufferBuilder begin(VertexFormat.Mode mode, VertexFormat format) { return new Pen(to.apply(Paint.now(format, mode)), mode, format); }

    private final class Pen extends BufferBuilder {
        private final VertexConsumer pen;
        /** 頂点の色に掛かる、全体の色。 */
        private final float[] tint = RenderSystem.getShaderColor().clone();

        Pen(VertexConsumer pen, VertexFormat.Mode mode, VertexFormat format) {
            super(scrap, mode, format);
            this.pen = pen;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            pen.addVertex(x, y, z);
            return setColor(255, 255, 255, 255);
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light, float nx, float ny, float nz) {
            addVertex(x, y, z).setColor(color).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(nx, ny, nz);
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            pen.setColor(Math.round(r * tint[0]), Math.round(g * tint[1]), Math.round(b * tint[2]), Math.round(a * tint[3]));
            return this;
        }

        @Override public VertexConsumer setColor(int argb) { return setColor(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24); }

        @Override
        public VertexConsumer setUv(float u, float v) {
            pen.setUv(u, v);
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            pen.setUv1(u, v);
            return this;
        }

        @Override public VertexConsumer setOverlay(int packed) { return setUv1(packed & 0xFFFF, packed >> 16 & 0xFFFF); }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            pen.setUv2(u, v);
            return this;
        }

        @Override public VertexConsumer setLight(int packed) { return setUv2(packed & 0xFFFF, packed >> 16 & 0xFFFF); }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            pen.setNormal(x, y, z);
            return this;
        }

        /** 描く物が無い。 */
        @Nullable
        @Override public MeshData build() { return null; }

        @Override
        public MeshData buildOrThrow() {
            BufferBuilder none = new BufferBuilder(scrap, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            for (int i = 0; i < 4; i++) none.addVertex(0, 0, 0);
            return none.buildOrThrow();
        }
    }
}
