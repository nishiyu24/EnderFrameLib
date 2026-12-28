package com.nishiyu.enderframelib.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SurfaceHit;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceHitResolver;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/**
 * 世界に貼った面（ブロック・ホログラム）への入力の、Minecraft の側（M4-6a で {@code ClientScreenInteractionManager} から出した）: 照準の先の頁を
 * 探し、攻撃・使用のキーとホイールを、世界の代わりに頁へ渡す（何を渡すかは {@link SurfacePointer}）。画面とホログラムの描画を使うので画面の
 * パッケージに置く（セッションの操作 {@code ClientScreenInteractionManager} は描画も画面も知らない）。
 *
 * <p>頁へ渡すのは、照準が操作できる頁に当たっていて、しゃがんでいない間だけ（EF5-1）。しゃがめば普通に掘れて置ける。掘れなくする保護ではない。</p>
 *
 * <p>押下は、Minecraft が tick の中でキーの押下を使う前に、同じ所（{@link KeyMapping#consumeClick}）から取る。割り当て直したキーでも、ほかの MOD が
 * キーを押したことにしても届き、取った押下は世界に効かない。押し続けている間に Minecraft が繰り返す掘る・使うは、
 * {@code InteractionKeyMappingTriggered} で止める。</p>
 */
public final class WorldSurfaceInput {
    private final SurfacePointer pointer = new SurfacePointer(at ->
            Minecraft.getInstance().setScreen(new InvisibleInputScreen(at.sessionId(), at.masterPos())));

    private WorldSurfaceInput() {
    }

    /** ティック・キー・ホイールの知らせを受け始める（クライアントの初期化が 1 回呼ぶ）。 */
    public static void register() {
        try {
            WorldSurfaceInput input = new WorldSurfaceInput();
            NeoForge.EVENT_BUS.addListener((ClientTickEvent.Pre e) -> input.tick(Minecraft.getInstance()));
            NeoForge.EVENT_BUS.addListener(input::onInteraction);
            NeoForge.EVENT_BUS.addListener(input::onWheel);
        } catch (Throwable t) {
            EnderFrameLib.LOGGER.error("Failed to register WorldSurfaceInput listeners; in-world screen interaction will not work", t);
        }
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null) {
            pointer.interrupt();
            return;
        }
        SurfaceHit aim = usable(mc);
        SurfaceHit held = pointer.held();
        boolean pressed = pointer.tick(aim, held != null ? follow(mc, held) : null,
                key(mc.options.keyAttack, aim != null), key(mc.options.keyUse, aim != null));
        if (pressed && mc.player != null) mc.player.swing(InteractionHand.MAIN_HAND);
    }

    /** {@code key} の、前の tick からの分。{@code take} なら、押下を取って世界に効かなくする。 */
    private static SurfacePointer.Key key(KeyMapping key, boolean take) {
        int clicks = 0;
        while (take && key.consumeClick()) clicks++;
        return new SurfacePointer.Key(clicks, key.isDown(), key.getKey().getType() != InputConstants.Type.MOUSE);
    }

    /** 掘る・使うの始まりと、押し続けている間の繰り返し。 */
    private void onInteraction(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        if (!event.isAttack() && !event.isUseItem() || !pointer.holding() && usable(mc) == null) return;
        if (event.isAttack() && mc.gameMode != null) mc.gameMode.stopDestroyBlock(); // 掘っている途中で頁の上へ来た
        event.setSwingHand(false);
        event.setCanceled(true);
    }

    private void onWheel(InputEvent.MouseScrollingEvent event) {
        SurfaceHit aim = usable(Minecraft.getInstance());
        if (aim != null && SurfacePointer.wheel(aim, event.getScrollDeltaX(), event.getScrollDeltaY())) event.setCanceled(true);
    }

    /** 照準の先の、今操作できる頁の点。しゃがんでいる間は無い。 */
    private static @Nullable SurfaceHit usable(Minecraft mc) {
        return mc.player == null || mc.player.isSecondaryUseActive() ? null : aim(mc);
    }

    /** 照準の先の頁の点。空中のホログラムは、照準の先のブロックや生き物より手前にあるときだけ当たる。頁の無い面は、何も指していないのと同じ（EF3-13）。 */
    private static @Nullable SurfaceHit aim(Minecraft mc) {
        SurfaceHit hit = SurfaceHitResolver.fromCrosshair(mc);
        SurfaceHit floating = HologramRenderer.pick(mc);
        if (floating != null) {
            double target = mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.MISS
                    ? mc.player.getEyePosition().distanceTo(mc.hitResult.getLocation()) : Double.MAX_VALUE;
            if (floating.distance() < target) hit = floating;
        }
        return hit != null && ClientWebManager.getSession(hit.sessionId()) != null ? hit : null;
    }

    /** 押している頁の、今の照準の点。照準が頁を外れていれば、頁の面を広げた先の点（面を向いていなければ null）。 */
    private static @Nullable SurfaceHit follow(Minecraft mc, SurfaceHit held) {
        SurfaceHit aim = aim(mc);
        if (aim != null && aim.sessionId().equals(held.sessionId())) return aim;
        double x = mc.getWindow().getGuiScaledWidth() / 2.0, y = mc.getWindow().getGuiScaledHeight() / 2.0;
        return held.masterPos() != null ? SurfaceHitResolver.fromCursor(mc, held.masterPos(), x, y)
                : HologramRenderer.pickAtCursor(mc, held.sessionId(), x, y);
    }
}
