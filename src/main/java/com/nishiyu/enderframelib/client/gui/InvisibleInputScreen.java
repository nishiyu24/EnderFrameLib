package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.api.client.Hologram;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SurfaceHit;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceHitResolver;
import io.github.bulixengine.host.FocusInfo;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTextAreaElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 世界の中の面の文字の欄を編集する間だけ開く、見えない画面（カーソルを自由にしてキーと文字を受ける）。編集はエンジンが行い（ビューの
 * フォーカス・キャレット・選択・IME。エンジンの計画書 §2.5 の M6f-7C）、ここはキー・文字・ポインターをビューの入力の口へ渡すだけ。Esc か、
 * 1 行の欄の Enter で編集を抜けて閉じる。欄の外を押して離したとき、フォーカスが文字の欄でなくなっていれば閉じる。
 */
public class InvisibleInputScreen extends Screen {
    private static final double MAX_INTERACTION_DISTANCE_BLOCKS = 8.0;
    private static final double MAX_INTERACTION_DIST_SQR = MAX_INTERACTION_DISTANCE_BLOCKS * MAX_INTERACTION_DISTANCE_BLOCKS;

    private final String sessionId;
    /** 入力欄のある面のブロック（master）。ブロックの無いホログラムでは {@code null}。 */
    private final BlockPos blockPos;

    private final PageNarration narration = new PageNarration();

    /** この画面で押したボタン（押していなければ −1。開く前から押していたボタンの解放は、頁へ渡さない）。 */
    private int pressed = -1;

    public InvisibleInputScreen(String sessionId, BlockPos blockPos) {
        super(Component.empty());
        this.sessionId = sessionId;
        this.blockPos = blockPos;
        narration.used();
    }

    public String sessionId() { return sessionId; }

    /** 編集している頁。閉じていれば null（作り直さない。EF8-1）。 */
    private @Nullable SessionContext session() {
        return ClientWebManager.getSession(sessionId);
    }

    /** ビューのフォーカスが文字の欄か。 */
    private boolean editing() {
        SessionContext s = session();
        return s != null && s.view().input().focus().map(FocusInfo::textEntry).orElse(false);
    }

    @Override
    public void render(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // 背景を暗くせず、面の上のキャレット（エンジンが描く）に任せる
        SessionContext s = session();
        if (s != null) narration.frame(this, s);
    }

    /** 編集している欄だけを読む（この画面に題は無い）。 */
    @Override
    protected void updateNarrationState(@NotNull NarrationElementOutput output) {
        narration.narrate(output);
    }

    @Override
    public void tick() {
        super.tick();
        if (session() == null) { // 編集している間に頁が閉じた
            this.onClose();
            return;
        }
        // 世界内のUIを操作している場合、プレイヤーが画面から離れすぎたら自動で閉じる
        if (this.minecraft != null && this.minecraft.player != null && this.minecraft.level != null) {
            if (distanceSqrToScreen() > MAX_INTERACTION_DIST_SQR) {
                this.onClose();
            }
        }
    }

    /** 目から画面全体（master から右へ幅、上へ高さ分のブロック）の箱までの距離の 2 乗。大きな画面でも、端の近くに立てば届く。 */
    private double distanceSqrToScreen() {
        Vec3 eye = this.minecraft.player.getEyePosition();
        if (blockPos == null) {
            Hologram hologram = HologramRenderer.find(this.minecraft.level.dimension(), sessionId);
            // ホログラムが外された／置き換えられたら、離れたのと同じに扱って閉じる
            return hologram != null ? eye.distanceToSqr(hologram.center()) : Double.MAX_VALUE;
        }
        if (!(this.minecraft.level.getBlockEntity(blockPos) instanceof WebScreenBlockEntity screen) || screen.getFacing() == null
                || screen.getFacing().getAxis().isVertical()) {
            return eye.distanceToSqr(Vec3.atCenterOf(blockPos));
        }
        Direction right = screen.getFacing().getCounterClockWise();
        BlockPos far = blockPos.relative(right, screen.getScreenWidth() - 1).above(screen.getScreenHeight() - 1);
        double dx = axisGap(eye.x, Math.min(blockPos.getX(), far.getX()), Math.max(blockPos.getX(), far.getX()) + 1);
        double dy = axisGap(eye.y, blockPos.getY(), far.getY() + 1);
        double dz = axisGap(eye.z, Math.min(blockPos.getZ(), far.getZ()), Math.max(blockPos.getZ(), far.getZ()) + 1);
        return dx * dx + dy * dy + dz * dz;
    }

    private static double axisGap(double v, double min, double max) {
        return Math.max(Math.max(min - v, v - max), 0.0);
    }

    // ------------------------------------------------------------------
    // マウス。カーソルが自由になっているので、カーソル位置から画面上の点を求めてセッションへ転送する
    // ------------------------------------------------------------------

    private SurfaceHit cursorHit(double mouseX, double mouseY) {
        if (this.minecraft == null) return null;
        return blockPos != null ? SurfaceHitResolver.fromCursor(this.minecraft, blockPos, mouseX, mouseY)
                : HologramRenderer.pickAtCursor(this.minecraft, sessionId, mouseX, mouseY);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        SurfaceHit hit = cursorHit(mouseX, mouseY);
        if (hit != null) ClientScreenInteractionManager.handleHover(sessionId, hit.pixelX(), hit.pixelY());
        else ClientScreenInteractionManager.handleLeave(sessionId);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT && button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return false;
        SurfaceHit hit = cursorHit(mouseX, mouseY);
        if (hit != null && pressed < 0) {
            ClientScreenInteractionManager.handleClick(sessionId, hit.pixelX(), hit.pixelY(), button);
            pressed = button;
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        SurfaceHit hit = cursorHit(mouseX, mouseY);
        if (hit != null) ClientScreenInteractionManager.handleDrag(sessionId, hit.pixelX(), hit.pixelY());
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button != pressed || pressed < 0) return false;
        release(cursorHit(mouseX, mouseY));
        if (!editing()) this.onClose(); // 欄の外を押した（ボタンのクリックは届いた）: 閉じる
        return true;
    }

    /** 押しているボタンを {@code at} で離す。null なら頁の外で離す（何も押したことにしない）。 */
    private void release(@Nullable SurfaceHit at) {
        ClientScreenInteractionManager.handleRelease(sessionId, at != null ? at.pixelX() : -1, at != null ? at.pixelY() : -1, pressed);
        pressed = -1;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        SurfaceHit hit = cursorHit(mouseX, mouseY);
        return hit != null && ClientScreenInteractionManager.handleScroll(sessionId, hit.pixelX(), hit.pixelY(), scrollX, scrollY);
    }

    // ------------------------------------------------------------------
    // キーと文字（ビューへ渡す。エンジンが編集する）
    // ------------------------------------------------------------------

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            this.onClose();
            return true;
        }
        SessionContext s = session();
        if (s != null) s.input().key(keyCode, scanCode, ScreenKeyboard.hostModifiers(modifiers), true, false);
        if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && !multiline()) this.onClose();
        return true; // 文字の入力の画面なので画面のショートカットへ流さない
    }

    /** 編集中の欄が textarea か（Enter で閉じない）。すぐ答えられなければ閉じない側。 */
    private boolean multiline() {
        SessionContext s = session();
        return s != null && s.answer(() -> s.dom().getActiveElement() instanceof HTMLTextAreaElement, () -> true);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        SessionContext s = session();
        if (s != null) s.input().key(keyCode, scanCode, ScreenKeyboard.hostModifiers(modifiers), false, false);
        return true;
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        if (codePoint < 0x20 || codePoint == 0x7F) return super.charTyped(codePoint, modifiers);
        SessionContext s = session();
        if (s != null) s.input().text(String.valueOf(codePoint));
        return true;
    }

    /** 編集を抜けて閉じる（フォーカスを外すと値の {@code change} はエンジンが送る）。 */
    @Override
    public void onClose() {
        if (pressed >= 0) release(null);
        SessionContext s = session();
        if (s != null) s.onLogic(() -> {
            Element active = s.dom().getActiveElement();
            if (active != null) active.blur();
        });
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
