package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 歩く実体の目から見た、カメラ・霧・光・空の色を写す（Minecraft のスレッドだけ）。式は書かず、Minecraft のカメラ・霧・世界に聞く。
 * 聞くときに変わる描画の状態（霧の色と距離）は元へ戻す。
 */
final class EyeTracker {
    /** {@code LightTexture} が登録した光の表。 */
    private static final ResourceLocation LIGHT = ResourceLocation.withDefaultNamespace("dynamic/light_map_1");

    private final Minecraft mc = Minecraft.getInstance();
    private final ClientLevel level;
    private final Walker walker;
    private final Camera camera = new Camera();
    /** 見える遠さ（ブロック）。 */
    private final int sight;
    private float fov = 1, oldFov = 1;
    private double[] light = new double[256 * 3];

    EyeTracker(ClientLevel level, Walker walker, int radius) {
        this.level = level;
        this.walker = walker;
        this.sight = radius * 16;
        settle();
    }

    /** 目の高さと画角を、今の姿勢に落ち着かせる（置き直した後）。 */
    void settle() {
        camera.setup(level, walker, false, false, 1);
        for (int i = 0; i < 24; i++) tick();
    }

    /** 1 刻み（{@link Walker#step} の後）。 */
    void tick() {
        camera.tick();
        oldFov = fov;
        fov = Mth.clamp(fov + (walker.getFieldOfViewModifier() - fov) * 0.5f, 0.1f, 1.5f);
    }

    Eye look(float partial, long tick) {
        camera.setup(level, walker, false, false, partial);
        Vec3 at = camera.getPosition();
        FogType in = camera.getFluidInCamera();
        double angle = mc.options.fov().get() * Mth.lerp(partial, oldFov, fov);
        if (in == FogType.LAVA || in == FogType.WATER) angle *= Mth.lerp(mc.options.fovEffectScale().get(), 1.0, 0.85714287);
        Quaternionf q = new Quaternionf(camera.rotation());
        Vector3f shift = mc.options.bobView().get() ? bob(q, partial) : new Vector3f();

        float[] before = RenderSystem.getShaderFogColor().clone();
        float start = RenderSystem.getShaderFogStart(), end = RenderSystem.getShaderFogEnd();
        FogShape shape = RenderSystem.getShaderFogShape();
        FogRenderer.setupColor(camera, partial, level, sight / 16, mc.gameRenderer.getDarkenWorldAmount(partial));
        FogRenderer.levelFogColor();
        float[] c = RenderSystem.getShaderFogColor();
        boolean foggy = level.effects().isFoggyAt(Mth.floor(at.x), Mth.floor(at.y)) || mc.gui.getBossOverlay().shouldCreateWorldFog();
        FogRenderer.setupFog(camera, FogRenderer.FogMode.FOG_SKY, sight, foggy, partial);
        float[] skyFog = {RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd()};
        FogRenderer.setupFog(camera, FogRenderer.FogMode.FOG_TERRAIN, Math.max(sight, 32), foggy, partial);
        float[] fog = {c[0], c[1], c[2], RenderSystem.getShaderFogStart(), RenderSystem.getShaderFogEnd()};
        if (in == FogType.WATER) {
            water(fog);
            skyFog = new float[] {fog[3], fog[4]};
        }
        RenderSystem.setShaderFogColor(before[0], before[1], before[2], before[3]);
        RenderSystem.setShaderFogStart(start);
        RenderSystem.setShaderFogEnd(end);
        RenderSystem.setShaderFogShape(shape);

        boolean hidden = foggy || in == FogType.LAVA || in == FogType.POWDER_SNOW;
        boolean inside = level.getBlockState(camera.getBlockPosition()).isSolidRender(level, camera.getBlockPosition());
        return new Eye(at.x + shift.x, at.y + shift.y, at.z + shift.z, q, (float) angle, Math.max(1, mc.getWindow().getHeight()), tick, table(), fog,
                sky(at, partial, skyFog, hidden), inside, in == FogType.WATER);
    }

    /** 水の中の霧の、目の慣れとバイオームで変わる分（{@code FogRenderer} は {@code LocalPlayer} のときだけ掛ける）。 */
    private void water(float[] fog) {
        float vision = walker.waterVision();
        int own = level.getBiome(BlockPos.containing(camera.getPosition())).value().getWaterFogColor();
        float most = Math.max(Math.max(own >> 16 & 255, own >> 8 & 255), own & 255) / 255f, k = most + (1 - most) * vision;
        for (int c = 0; c < 3; c++) fog[c] *= k;
        fog[3] = -8;
        fog[4] = Math.min(sight, 96 * Math.max(0.25f, vision) * (level.getBiome(walker.blockPosition()).is(BiomeTags.HAS_CLOSER_WATER_FOG) ? 0.85f : 1));
    }

    /** 歩くときの揺れ（{@code GameRenderer#bobView} と同じ動き）。向き {@code q} を直し、目の位置のずれを返す。 */
    private Vector3f bob(Quaternionf q, float partial) {
        float walked = -(walker.walkDist + (walker.walkDist - walker.walkDistO) * partial) * Mth.PI, size = Mth.lerp(partial, walker.oBob, walker.bob);
        Quaternionf turn = new Quaternionf().rotateZ(Mth.sin(walked) * size * 3 * Mth.DEG_TO_RAD).rotateX(Math.abs(Mth.cos(walked - 0.2f) * size) * 5 * Mth.DEG_TO_RAD).conjugate();
        Vector3f shift = new Vector3f(-Mth.sin(walked) * size * 0.5f, Math.abs(Mth.cos(walked) * size), 0).rotate(turn).rotate(q);
        q.mul(turn);
        return shift;
    }

    /** 本物の光の表（描画のたびに Minecraft が更新する）。無ければ前のまま。 */
    private double[] table() {
        if (!(mc.getTextureManager().getTexture(LIGHT, null) instanceof DynamicTexture t)) return light;
        NativeImage p = t.getPixels();
        if (p == null) return light;
        double[] out = new double[256 * 3];
        for (int e = 0; e < 256; e++) {
            int abgr = p.getPixelRGBA(e >> 4, e & 15);
            out[e * 3] = (abgr & 255) / 255.0;
            out[e * 3 + 1] = (abgr >> 8 & 255) / 255.0;
            out[e * 3 + 2] = (abgr >> 16 & 255) / 255.0;
        }
        return light = out;
    }

    private Eye.SkyLook sky(Vec3 at, float partial, float[] fog, boolean hidden) {
        DimensionSpecialEffects effects = level.effects();
        int kind = hidden || effects.skyType() == DimensionSpecialEffects.SkyType.NONE ? 0 : effects.skyType() == DimensionSpecialEffects.SkyType.END ? 2 : 1;
        float clear = 1 - level.getRainLevel(partial);
        Vec3 cloud = level.getCloudColor(partial);
        CloudStatus clouds = mc.options.getCloudsType();
        float turn = level.getTimeOfDay(partial);
        return new Eye.SkyLook(kind, rgb(level.getSkyColor(at, partial)), fog, effects.getSunriseColor(turn, partial), turn, Mth.sin(level.getSunAngle(partial)) < 0,
                clear, level.getMoonPhase(), level.getStarBrightness(partial) * clear, clouds == CloudStatus.OFF ? Float.NaN : effects.getCloudHeight(), rgb(cloud),
                (mc.levelRenderer.getTicks() + partial) * 0.03, clouds == CloudStatus.FAST, at.y < level.getLevelData().getHorizonHeight(level));
    }

    private static float[] rgb(Vec3 v) { return new float[] {(float) v.x, (float) v.y, (float) v.z}; }
}
