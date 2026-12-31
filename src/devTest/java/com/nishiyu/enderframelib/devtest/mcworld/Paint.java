package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.system.MemoryStack;

/**
 * 頂点の見せ方（値が同じなら同じ材質にできる）。{@code RenderType} ごとの表は持たない: 一度だけ実際に設定して、決まった状態を {@code RenderSystem} と GL から
 * 読む。他の MOD が作った {@code RenderType} も同じ道で出る。
 *
 * @param texture  GL の絵の番号（0 = 無地）
 * @param blocks   ブロックのアトラスか（{@link BlockAtlas} の 1 枚を使う）
 * @param red      絵の赤だけを濃さとして使う（{@code TrueType} の文字）
 * @param twoSided 裏からも見えるか
 * @param lit      光の表を掛けるか
 * @param shaded   面の向きの陰を掛けるか
 * @param overlay  重ねる色の表の GL の番号（使わなければ 0）
 * @param pull     目の方へ寄せる倍率（重ねた面が下の面に埋もれないように、本物も寄せる）
 * @param cutoff   これより薄い画素を描かない
 * @param onto     下の面が描かれた所だけに重ねるか（付呪の輝き。奥行きが同じ所だけを通す）
 * @param stars    エンドポータルの星の絵の番号（ほかは 0）
 */
record Paint(int texture, boolean blocks, boolean red, Blend blend, boolean twoSided, boolean lit, boolean shaded, int overlay, float pull, float cutoff, boolean onto, int stars) {
    /** ブロックの絵に重ねる色（TNT の点滅の白など。エンジンには、絵の色へ別の色を混ぜる口が無い）。 */
    static final Paint WASH = new Paint(0, false, false, Blend.MIX, false, false, false, 0, 1, 0, true, 0);

    enum Blend {
        NONE, MIX,
        /** 足し算（光る目・付呪の輝き・稲妻）。{@code squared} は、元の色をもう 1 度掛けてから足す。 */
        ADD, ADD_SQUARED,
        /** 下の色に 2 倍して掛ける（ひび割れ）。 */
        MULTIPLY
    }

    /** 混ぜない描き方にした物。 */
    Paint firm() { return new Paint(texture, blocks, red, Blend.NONE, twoSided, lit, shaded, overlay, pull, cutoff, onto, stars); }

    /**
     * 1 つの {@code RenderType} の読み取り結果。
     *
     * @param paint  何も描かないもの（奥行きだけを書くなど）は null
     * @param moving 絵の位置が毎フレーム動く（{@link #matrix} を読み直す）
     */
    record Reading(@Nullable Paint paint, VertexFormat.Mode mode, boolean moving) { }

    /** 奥行きを比べない描き方（壁の向こうの名札）を、手前に出す倍率。 */
    private static final float THROUGH = 0.04f;
    /** ポリゴンの奥行きをずらす描き方（ひび・ワールドの境界）を、手前に出す倍率。 */
    private static final float LIFT = 0.9995f;
    private static final Matrix4f STILL = new Matrix4f();
    private static Tesselator scrap;

    static Reading of(RenderType type) { return read(type::setupRenderState, type::clearRenderState, type.format(), type.mode(), false); }

    static Reading of(ParticleRenderType type) {
        return read(() -> {
            RenderSystem.setShader(GameRenderer::getParticleShader);
            RenderSystem.enableDepthTest();
            if (scrap == null) scrap = new Tesselator(1536);
            type.begin(scrap, Minecraft.getInstance().getTextureManager());
        }, () -> { }, DefaultVertexFormat.PARTICLE, VertexFormat.Mode.QUADS, true);
    }

    /** 今の絵の位置のずれ（{@link Reading#moving} のとき）。 */
    static Matrix4f matrix(RenderType type) {
        Kept kept = Kept.now();
        type.setupRenderState();
        try {
            return new Matrix4f(RenderSystem.getTextureMatrix());
        } finally {
            type.clearRenderState();
            kept.back();
        }
    }

    /** 状態を変える処理 {@code task} を走らせ、元の状態へ戻す。 */
    static void keeping(Runnable task) {
        Kept kept = Kept.now();
        try {
            task.run();
        } finally {
            kept.back();
        }
    }

    /** 直接描く処理が、今の状態で描く物の見せ方。 */
    static Reading now(VertexFormat format, VertexFormat.Mode mode) { return new Reading(current(format, GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL) ? LIFT : 1, false), mode, false); }

    private static Reading read(Runnable setup, Runnable clear, VertexFormat format, VertexFormat.Mode mode, boolean lit) {
        Kept kept = Kept.now();
        float before = RenderSystem.getModelViewMatrix().getScale(new Vector3f()).z;
        for (int i = 0; i < 3; i++) RenderSystem.setShaderTexture(i, 0);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        setup.run();
        try {
            float pull = RenderSystem.getModelViewMatrix().getScale(new Vector3f()).z / before;
            if (GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL)) pull *= LIFT;
            if (!GL11.glIsEnabled(GL11.GL_DEPTH_TEST)) pull *= THROUGH;
            boolean moving = !RenderSystem.getTextureMatrix().equals(STILL, 1e-7f);
            return new Reading(current(format, pull, lit), mode, moving);
        } finally {
            clear.run();
            kept.back();
        }
    }

    @Nullable
    private static Paint current(VertexFormat format, float pull, boolean lit) {
        if (!colored()) return null;
        ShaderInstance shader = RenderSystem.getShader();
        String name = shader == null ? "" : shader.getName();
        boolean portal = name.contains("end_portal") || name.contains("end_gateway");
        int texture = portal || format.contains(VertexFormatElement.UV0) ? RenderSystem.getShaderTexture(0) : 0;
        return new Paint(texture, texture != 0 && texture == Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS).getId(),
                name.contains("text_intensity"), mixing(), !GL11.glIsEnabled(GL11.GL_CULL_FACE), format.contains(VertexFormatElement.UV2) && (lit || RenderSystem.getShaderTexture(2) != 0),
                shader != null && shader.LIGHT0_DIRECTION != null, format.contains(VertexFormatElement.UV1) ? RenderSystem.getShaderTexture(1) : 0, pull, name.contains("solid") ? 0 : 0.1f,
                GL11.glIsEnabled(GL11.GL_DEPTH_TEST) && GL11.glGetInteger(GL11.GL_DEPTH_FUNC) == GL11.GL_EQUAL, portal ? RenderSystem.getShaderTexture(1) : 0);
    }

    private static boolean colored() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var mask = stack.malloc(4);
            GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, mask);
            return mask.get(0) != 0 || mask.get(1) != 0 || mask.get(2) != 0;
        }
    }

    private static Blend mixing() {
        if (!GL11.glIsEnabled(GL11.GL_BLEND)) return Blend.NONE;
        int from = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), to = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        if (to == GL11.GL_ONE) return from == GL11.GL_SRC_COLOR ? Blend.ADD_SQUARED : Blend.ADD;
        return from == GL11.GL_DST_COLOR && to == GL11.GL_SRC_COLOR ? Blend.MULTIPLY : Blend.MIX;
    }

    /** 設定を試す前の状態（{@code clearRenderState} は決まった値へ戻すだけなので、呼んだ所の状態は自分で戻す）。 */
    private record Kept(@Nullable ShaderInstance shader, int[] textures, boolean blend, boolean depth, boolean cull, boolean write, int from, int to, int fromAlpha, int toAlpha) {
        static Kept now() {
            int[] t = new int[3];
            for (int i = 0; i < 3; i++) t[i] = RenderSystem.getShaderTexture(i);
            return new Kept(RenderSystem.getShader(), t, GL11.glIsEnabled(GL11.GL_BLEND), GL11.glIsEnabled(GL11.GL_DEPTH_TEST), GL11.glIsEnabled(GL11.GL_CULL_FACE),
                    GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK), GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
                    GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA));
        }

        void back() {
            RenderSystem.setShader(() -> shader);
            for (int i = 0; i < 3; i++) RenderSystem.setShaderTexture(i, textures[i]);
            GlStateManager._blendFuncSeparate(from, to, fromAlpha, toAlpha);
            if (blend) RenderSystem.enableBlend();
            else RenderSystem.disableBlend();
            if (depth) RenderSystem.enableDepthTest();
            else RenderSystem.disableDepthTest();
            if (cull) RenderSystem.enableCull();
            else RenderSystem.disableCull();
            RenderSystem.depthMask(write);
        }
    }
}
