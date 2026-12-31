package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.UUID;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForgeMod;

/**
 * 画面の中を歩くエンティティ。ワールドに登録しないので、本物のプレイヤー・サーバー・他のエンティティからは見えない。歩く・跳ぶ・泳ぐ・登る・しゃがむ・当たりは、全て
 * Minecraft 自身のエンティティの処理（{@code LivingEntity#aiStep} → {@code travel} → {@code move}）が決める。ここが持つのは、入力をその引数にする所
 * （本物では通信と一体の {@code LocalPlayer} にあり、呼べない）だけ。
 */
final class Walker extends AbstractClientPlayer implements Body {
    /** {@code LightTexture} が登録した、外のワールドの光の表。 */
    private static final ResourceLocation LIGHT = ResourceLocation.withDefaultNamespace("dynamic/light_map_1");
    /** 2 度押しと数える間隔（刻み。{@code LocalPlayer} と同じ）。 */
    private static final int DOUBLE_TAP = 7;

    private final Minecraft mc = Minecraft.getInstance();
    private final Camera camera = new Camera();
    private float side, ahead;
    private boolean wantsJump;
    private Keys before = Keys.NONE;
    private int jumpTap, runTap;
    /** 水の中で目が慣れた長さ（刻み。0〜600）。 */
    private int adapted;

    Walker(ClientLevel level, Entity from) {
        super(level, new GameProfile(UUID.randomUUID(), "mcworld"));
        place(from.getX(), from.getY(), from.getZ(), from.getYRot(), from.getXRot());
        if (from instanceof Player p) getAbilities().flying = p.getAbilities().flying;
        if (from instanceof LocalPlayer p) adapted = Math.round(p.getWaterVision() <= 0.6f ? p.getWaterVision() / 0.6f * 100 : 100 + (p.getWaterVision() - 0.6f) / 0.4f * 500);
    }

    void place(double x, double y, double z, float yaw, float pitch) {
        moveTo(x, y, z, yaw, pitch);
        setOldPosAndRot();
        setDeltaMovement(0, 0, 0);
    }

    @Override
    public void step(Keys k) {
        setOldPosAndRot();
        oBob = bob;
        if (!level().hasChunkAt(blockPosition())) return; // 読み込まれたワールドの外へは出ない
        tickCount++;
        baseTick();
        updateIsUnderwater();
        adapted = Math.clamp(adapted + (isEyeInFluid(FluidTags.WATER) ? 1 : -10), 0, 600);
        setShiftKeyDown(k.sneak());
        double slow = isCrouching() || isVisuallyCrawling() ? getAttributeValue(Attributes.SNEAKING_SPEED) : 1;
        ahead = (float) (((k.up() ? 1 : 0) - (k.down() ? 1 : 0)) * slow);
        side = (float) (((k.left() ? 1 : 0) - (k.right() ? 1 : 0)) * slow);
        wantsJump = k.jump();
        run(k);
        fly(k);
        before = k;
        aiStep();
        if (onGround() && getAbilities().flying) getAbilities().flying = false;
        updatePlayerPose();
    }

    /** {@code LocalPlayer#getWaterVision} と同じ。 */
    @Override
    public float waterVision() {
        if (!isEyeInFluid(FluidTags.WATER)) return 0;
        return Math.min(adapted / 100f, 1) * 0.6f + Math.max(0, (adapted - 100) / 500f) * 0.4f;
    }

    private void run(Keys k) {
        boolean enough = isUnderWater() ? ahead > 0 : ahead >= 0.8f;
        if (runTap > 0) runTap--;
        if (k.sneak()) runTap = 0;
        if (!isSprinting() && enough && (!isInWater() || isUnderWater())) {
            if (k.sprint() || !before.up() && runTap > 0) setSprinting(true);
            else if (!before.up()) runTap = DOUBLE_TAP;
        }
        if (isSprinting() && (ahead <= 0 || !isSwimming() && (horizontalCollision && !minorHorizontalCollision || isInWater() && !isUnderWater()))) setSprinting(false);
    }

    private void fly(Keys k) {
        if (jumpTap > 0) jumpTap--;
        if (k.jump() && !before.jump()) {
            if (jumpTap == 0) {
                jumpTap = DOUBLE_TAP;
            } else if (!isSwimming()) {
                getAbilities().flying = !getAbilities().flying;
                jumpTap = 0;
            }
        }
        if (getAbilities().flying) {
            int up = (k.jump() ? 1 : 0) - (k.sneak() ? 1 : 0);
            if (up != 0) setDeltaMovement(getDeltaMovement().add(0, up * getAbilities().getFlyingSpeed() * 3, 0));
        } else if (k.sneak() && isInWater() && isEyeInFluid(FluidTags.WATER)) {
            sinkInFluid(NeoForgeMod.WATER_TYPE.value());
        }
    }

    // ------------------------------------------------------------------ 見る側へ

    @Override public ClientLevel world() { return clientLevel; }

    @Override public AbstractClientPlayer self() { return this; }

    @Override public Camera camera() { return camera; }

    @Override
    public NativeImage light() { return mc.getTextureManager().getTexture(LIGHT, null) instanceof DynamicTexture t ? t.getPixels() : null; }

    @Override public boolean gone() { return mc.level != clientLevel; }

    // ------------------------------------------------------------------ 自分で動くエンティティとして振る舞う

    @Override public boolean isEffectiveAi() { return true; }

    @Override
    protected void serverAiStep() {
        super.serverAiStep();
        xxa = side;
        zza = ahead;
        jumping = wantsJump;
    }

    @Override public boolean isSpectator() { return false; }

    @Override public boolean isCreative() { return false; }

    // ------------------------------------------------------------------ 本物のワールドへ跡を残さない

    @Override protected void pushEntities() { }

    @Override public boolean isPushable() { return false; }

    @Override public boolean hurt(DamageSource source, float amount) { return false; }

    @Override public boolean canSpawnSprintParticle() { return false; }

    @Override protected void doWaterSplashEffect() { }

    /** 乗ると変わるブロック（レッドストーン鉱石の点灯など）を、クライアントのワールドだけで変えない。 */
    @Override public boolean isSteppingCarefully() { return true; }
}
