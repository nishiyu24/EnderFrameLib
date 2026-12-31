package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.FogShape;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 歩くエンティティの目から見た、カメラ・霧・光・空の色をコピーする（Minecraft のスレッドだけ）。式は書かず、Minecraft のカメラ・霧・ワールドに聞く。
 * 聞くときに変わる描画の状態（霧の色と距離）は元へ戻す。
 */
final class EyeTracker {
    private final Minecraft mc = Minecraft.getInstance();
    private final ClientLevel level;
    private final Body body;
    private final Camera camera;
    /** 見える遠さ（ブロック）。 */
    private final int sight;
    private float fov = 1, oldFov = 1;
    private double[] light = new double[256 * 3];

    EyeTracker(Body body, int radius) {
        this.level = body.world();
        this.body = body;
        this.camera = body.camera();
        this.sight = radius * 16;
        settle();
    }

    /** 目の高さと画角を、今の姿勢に落ち着かせる（置き直した後）。 */
    void settle() {
        camera.setup(level, body.self(), false, false, 1);
        for (int i = 0; i < 24; i++) tick();
    }

    /** 1 刻み（{@link Body#step} の後）。 */
    void tick() {
        camera.tick();
        oldFov = fov;
        fov = Mth.clamp(fov + (body.self().getFieldOfViewModifier() - fov) * 0.5f, 0.1f, 1.5f);
    }

    /**
     * 今の見え方。{@link Body#draw} の中で呼ぶ。
     *
     * @param part 映す窓が、ページ {@code sheet} のうちに占める割合
     */
    Eye look(float partial, long tick, Part part, Sheet sheet) {
        camera.setup(level, body.self(), false, false, partial);
        Vec3 at = camera.getPosition();
        FogType in = camera.getFluidInCamera();
        double angle = mc.options.fov().get() * Mth.lerp(partial, oldFov, fov);
        if (in == FogType.LAVA || in == FogType.WATER) angle *= Mth.lerp(mc.options.fovEffectScale().get(), 1.0, 0.85714287);
        Quaternionf q = new Quaternionf(camera.rotation());
        Vector3f shift = body.self() == mc.getCameraEntity() ? sway(q, partial) : mc.options.bobView().get() ? bob(q, partial) : new Vector3f();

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
            if (!(body.self() instanceof LocalPlayer)) water(fog);
            skyFog = new float[] {fog[3], fog[4]};
        }
        RenderSystem.setShaderFogColor(before[0], before[1], before[2], before[3]);
        RenderSystem.setShaderFogStart(start);
        RenderSystem.setShaderFogEnd(end);
        RenderSystem.setShaderFogShape(shape);

        boolean hidden = foggy || in == FogType.LAVA || in == FogType.POWDER_SNOW;
        boolean inside = level.getBlockState(camera.getBlockPosition()).isSolidRender(level, camera.getBlockPosition());
        return new Eye(at.x + shift.x, at.y + shift.y, at.z + shift.z, q, (float) angle, part.pixels(sheet.height()), part.aspect(sheet.width(), sheet.height()), tick, table(), fog,
                sky(at, partial, skyFog, hidden), inside, in == FogType.WATER);
    }

    /** 水の中の霧の、目の慣れとバイオームで変わる分（{@code FogRenderer} は {@code LocalPlayer} のときだけ掛ける）。 */
    private void water(float[] fog) {
        float vision = body.waterVision();
        int own = level.getBiome(BlockPos.containing(camera.getPosition())).value().getWaterFogColor();
        float most = Math.max(Math.max(own >> 16 & 255, own >> 8 & 255), own & 255) / 255f, k = most + (1 - most) * vision;
        for (int c = 0; c < 3; c++) fog[c] *= k;
        fog[3] = -8;
        fog[4] = Math.min(sight, 96 * Math.max(0.25f, vision) * (level.getBiome(body.self().blockPosition()).is(BiomeTags.HAS_CLOSER_WATER_FOG) ? 0.85f : 1));
    }

    /**
     * このフレームで Minecraft が外のワールドを描く、本当の目（描く直前と同じ準備を、先にする。中の処理の間には呼ばない）。体の目の場所とは違う: しゃがむときの高さは
     * なめらかに変わり、歩く揺れは絵でなく目を動かす（{@code GameRenderer#renderLevel}）。
     */
    static Vec3 outer() {
        Minecraft mc = Minecraft.getInstance();
        Entity of = mc.getCameraEntity() == null ? mc.player : mc.getCameraEntity();
        Camera camera = mc.gameRenderer.getMainCamera();
        CameraType type = mc.options.getCameraType();
        float partial = mc.level.tickRateManager().isEntityFrozen(of) ? 1 : mc.getTimer().getGameTimeDeltaPartialTick(true);
        camera.setup(mc.level, of, !type.isFirstPerson(), type.isMirrored(), partial);
        return camera.getPosition().add(new Vec3(sway(new Quaternionf(camera.rotation()), partial)));
    }

    /** 傷ついたときの傾きと、歩くときの揺れ（Minecraft 自身の処理）。向き {@code q} を直し、目の位置のずれを返す。 */
    private static Vector3f sway(Quaternionf q, float partial) {
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = new PoseStack();
        ClientParts.sway(mc.gameRenderer, pose, partial, mc.options.bobView().get());
        return shift(q, pose.last().pose());
    }

    /** Minecraft がカメラの向き {@code q} の手前に掛ける揺れ {@code pose} を、向き（{@code q} を直す）と、目の位置のずれ（返す）に分ける。 */
    static Vector3f shift(Quaternionf q, Matrix4f pose) {
        Quaternionf back = pose.getNormalizedRotation(new Quaternionf()).conjugate();
        Vector3f shift = pose.getTranslation(new Vector3f()).negate().rotate(back).rotate(q);
        q.mul(back);
        return shift;
    }

    /** 歩くときの揺れ（{@code GameRenderer#bobView} と同じ動き。Minecraft の目の持ち主ではない体の分）。向き {@code q} を直し、目の位置のずれを返す。 */
    private Vector3f bob(Quaternionf q, float partial) {
        AbstractClientPlayer p = body.self();
        float walked = -(p.walkDist + (p.walkDist - p.walkDistO) * partial) * Mth.PI, size = Mth.lerp(partial, p.oBob, p.bob);
        Quaternionf turn = new Quaternionf().rotateZ(Mth.sin(walked) * size * 3 * Mth.DEG_TO_RAD).rotateX(Math.abs(Mth.cos(walked - 0.2f) * size) * 5 * Mth.DEG_TO_RAD).conjugate();
        Vector3f shift = new Vector3f(-Mth.sin(walked) * size * 0.5f, Math.abs(Mth.cos(walked) * size), 0).rotate(turn).rotate(q);
        q.mul(turn);
        return shift;
    }

    /** 光の表（刻みごとに Minecraft の処理が更新する）。無ければ前のまま。 */
    private double[] table() {
        NativeImage p = body.light();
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
