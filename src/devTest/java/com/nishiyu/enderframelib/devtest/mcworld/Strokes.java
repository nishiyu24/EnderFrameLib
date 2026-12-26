package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * {@link Brush} が名指しで受けない描き方（持ち物の自分の姿・エンチャント台の本・旗・地図・別の書体の文字）の、頂点の受け口。GL へは出さず、
 * まとめて描く合図（{@link #take}）ごとに 1 つの姿 {@link Figure} にする。
 */
final class Strokes extends MultiBufferSource.BufferSource {
    /** 重ねる輝き。下の形と同じ奥行きの所だけに出るので、必ず後で描く。 */
    private static final Set<RenderType> LAST = Set.of(RenderType.armorEntityGlint(), RenderType.glint(), RenderType.glintTranslucent(), RenderType.entityGlint(), RenderType.entityGlintDirect());

    /** 1 つの姿。使い終えたら {@link #close}（{@link #draw} も閉じる）。 */
    static final class Figure implements AutoCloseable {
        private final List<RenderType> types;
        private final List<MeshData> meshes;
        private final Vector3f[] lights = {new Vector3f(ClientParts.lights()[0]), new Vector3f(ClientParts.lights()[1])};
        /** 頂点の中身の印。同じなら同じ絵になる。 */
        final long mark;
        /** 占める所（GUI の座標）と、奥行きの真ん中。 */
        final Mark.Box box;
        final float z;

        private Figure(List<RenderType> types, List<MeshData> meshes) {
            this.types = types;
            this.meshes = meshes;
            float l = Float.MAX_VALUE, t = l, near = l, r = -l, b = -l, far = -l;
            long h = 1;
            for (int i = 0; i < meshes.size(); i++) {
                MeshData mesh = meshes.get(i);
                ByteBuffer bytes = mesh.vertexBuffer();
                int from = bytes.position(), size = mesh.drawState().format().getVertexSize();
                for (int v = 0; v < mesh.drawState().vertexCount(); v++) {
                    float x = bytes.getFloat(from + v * size), y = bytes.getFloat(from + v * size + 4), z = bytes.getFloat(from + v * size + 8);
                    l = Math.min(l, x);
                    r = Math.max(r, x);
                    t = Math.min(t, y);
                    b = Math.max(b, y);
                    near = Math.min(near, z);
                    far = Math.max(far, z);
                }
                h = h * 31 + types.get(i).hashCode();
                for (int at = from; at + 8 <= bytes.limit(); at += 8) h = (h ^ bytes.getLong(at)) * 0x100000001B3L;
            }
            mark = h;
            box = new Mark.Box(l, t, r - l, b - t);
            z = (near + far) / 2;
        }

        /** 今の描画先へ、GUI の座標のまま描く。 */
        void draw() {
            RenderSystem.setShaderLights(lights[0], lights[1]);
            for (int i = 0; i < meshes.size(); i++) types.get(i).draw(meshes.get(i));
            meshes.clear();
        }

        @Override
        public void close() {
            meshes.forEach(MeshData::close);
            meshes.clear();
        }
    }

    private final Map<RenderType, ByteBufferBuilder> bytes = new HashMap<>();
    private final Map<RenderType, BufferBuilder> open = new LinkedHashMap<>();
    /** 今描いている相手（文字を {@link Pen} が渡す）。 */
    @Nullable
    Brush to;

    Strokes() { super(new ByteBufferBuilder(16), new LinkedHashMap<>()); }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        return open.computeIfAbsent(type, t -> new BufferBuilder(bytes.computeIfAbsent(t, k -> new ByteBufferBuilder(Math.min(k.bufferSize(), 1 << 16))), t.mode(), t.format()));
    }

    /** ここまでに受けた物（無ければ null）。 */
    @Nullable
    Figure take() {
        if (open.isEmpty()) return null;
        List<RenderType> types = new ArrayList<>();
        List<MeshData> meshes = new ArrayList<>();
        for (int late = 0; late < 2; late++) {
            for (var e : open.entrySet()) {
                if (LAST.contains(e.getKey()) != (late == 1)) continue;
                MeshData mesh = e.getValue().build();
                if (mesh == null) continue;
                if (e.getKey().sortOnUpload()) mesh.sortQuads(bytes.get(e.getKey()), VertexSorting.ORTHOGRAPHIC_Z);
                types.add(e.getKey());
                meshes.add(mesh);
            }
        }
        open.clear();
        return meshes.isEmpty() ? null : new Figure(types, meshes);
    }

    /** 描く合図は {@link Brush#flush} だけで受ける。 */
    @Override public void endBatch() { }

    @Override public void endBatch(RenderType type) { }

    @Override public void endLastBatch() { }
}
