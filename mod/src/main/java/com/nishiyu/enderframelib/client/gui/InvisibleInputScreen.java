package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.Hologram;
import com.nishiyu.enderframelib.client.SurfaceHit;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;

import com.nishiyu.enderframelib.api.event.UIEvents;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceHitResolver;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionInput;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import net.minecraft.client.gui.GuiGraphics;
import com.nishiyu.enderframelib.common.TextEditController;
import net.minecraft.client.gui.screens.Screen;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;

public class InvisibleInputScreen extends Screen {
    private static final double MAX_INTERACTION_DISTANCE_BLOCKS = 8.0;
    private static final double MAX_INTERACTION_DIST_SQR = MAX_INTERACTION_DISTANCE_BLOCKS * MAX_INTERACTION_DISTANCE_BLOCKS;

    private final String sessionId;
    private final SceneHit targetHit;
    private final String baseId;
    private final boolean multiline;
    /** 入力欄のある面のブロック（master）。ブロックの無いホログラムでは {@code null}。 */
    private final BlockPos blockPos;
    /** 値を確定したか（論理のスレッドが読み書きする）。 */
    private volatile boolean submitted = false;
    /** 入力欄の外を押した。ボタンのクリックなどが解放まで届くよう、閉じるのは離したとき。 */
    private boolean closeOnRelease = false;

    public InvisibleInputScreen(String sessionId, SceneHit targetHit, BlockPos blockPos) {
        super(Component.empty());
        this.sessionId = sessionId;
        this.targetHit = targetHit;
        this.baseId = targetHit != null ? targetHit.baseId() : "";
        this.multiline = targetHit != null && targetHit.node() != null && targetHit.node().is(com.nishiyu.enderframelib.core.dom.element.ElementRole.TEXTAREA);
        this.blockPos = blockPos;
    }

    @Override
    protected void init() {
        super.init();
        String hitValue = targetHit != null ? targetHit.layer().values().attr("value", "") : "";
        session().onLogic(() -> { // 欄の値とキャレットは論理のスレッドで（M3f-9b）
            String initialVal = hitValue;
            HtmlNode vNode = session().view().findNode(baseId);
            if (vNode != null && vNode.hasAttribute("value")) initialVal = vNode.getAttribute("value");
            // 編集はスタンドアロンのビューと同じ部品（M4-3a。以前は Minecraft の隠した入力欄）。値は打つたびに DOM へ入る
            HtmlNode field = field();
            if (field != null) {
                if (!initialVal.equals(TextEditController.valueOf(field))) input().updateInputLocally(baseId, initialVal);
                input().textEdit().placeCaret(field, initialVal.length(), false);
            }
        });
    }

    private SessionContext session() {
        return ClientWebManager.getOrCreateSession(sessionId);
    }

    /** まだなら今の値を確定する（論理のスレッド）。 */
    private void commit() {
        if (submitted) return;
        submitted = true;
        input().submitInput(baseId, value());
    }

    /** 編集している欄（文書から消えていれば null）。 */
    private HtmlNode field() {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode node = session != null ? session.view().findNode(baseId) : null;
        return TextEditController.isTextField(node) ? node : null;
    }

    /** 欄のいまの値。 */
    private String value() {
        HtmlNode field = field();
        return field != null ? TextEditController.valueOf(field) : "";
    }

    @Override
    public void render(@NotNull GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // 背景を暗くせず、3D スクリーン上のキャレット（面の描画が重ねる）に任せる
    }

    @Override
    public void tick() {
        super.tick();
        // 世界内のUIを操作している場合、プレイヤーが画面から離れすぎたら自動で閉じる
        if (this.minecraft != null && this.minecraft.player != null && this.minecraft.level != null) {
            if (distanceSqrToScreen() > MAX_INTERACTION_DIST_SQR) {
                commitAndClose();
            }
        }
    }

    /** 目から画面全体（master から右へ幅、上へ高さ分のブロック）の箱までの距離の 2 乗。大きな画面でも、端の近くに立てば届く。 */
    private double distanceSqrToScreen() {
        Vec3 eye = this.minecraft.player.getEyePosition();
        if (blockPos == null) {
            Hologram hologram = HologramRenderer.find(sessionId);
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
        if (hit != null) {
            ClientScreenInteractionManager.handleHover(sessionId, hit.pixelX(), hit.pixelY());
        } else {
            ClientScreenInteractionManager.handleHover(sessionId, -1, -1);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT && button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return false;
        SurfaceHit hit = cursorHit(mouseX, mouseY);
        closeOnRelease = true;
        if (hit == null) return true;

        SceneHit clicked = ClientScreenInteractionManager.handleClick(sessionId, hit.pixelX(), hit.pixelY(), button);
        if (clicked == null) return true;

        HtmlNode n = clicked.node();
        boolean isInput = n != null && (n != null && n.definition().textEntry());
        if (isInput && clicked.baseId().equals(baseId)) {
            closeOnRelease = false;
        } else if (isInput) {
            switchTo(clicked);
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
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT && button != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return false;
        SurfaceHit hit = cursorHit(mouseX, mouseY);
        if (hit != null) {
            ClientScreenInteractionManager.handleRelease(sessionId, hit.pixelX(), hit.pixelY(), button, true);
        } else {
            ClientScreenInteractionManager.handleRelease(sessionId);
        }
        if (closeOnRelease) {
            closeOnRelease = false;
            WorldSurfaceInput.swallowNextMouseEvent();
            commitAndClose();
        }
        return true;
    }

    /** 別の入力欄がクリックされたとき。いまの値を確定して、そちらの入力画面へ移る。 */
    private void switchTo(SceneHit next) {
        String nextBase = next.baseId();
        boolean nextMultiline = next.node() != null && next.node().is(com.nishiyu.enderframelib.core.dom.element.ElementRole.TEXTAREA);
        String renderId = nextMultiline ? nextBase + "_textarea" : nextBase + "_input";
        session().onLogic(() -> {
            commit();
            input().activateInput(renderId, nextBase);
        });
        WorldSurfaceInput.openInputScreen(sessionId, next, blockPos);
    }

    // キーと文字は論理のスレッドで振り分ける（M3f-9b）。答えが null なら画面の既定（super）へ渡す。すぐ答えられなければ、この画面は
    // 文字の入力の画面なので消費したと答える（閉じるキーは論理のスレッドが振り分けたあとで Minecraft のスレッドへ戻して閉じる）

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        Boolean consumed = session().answer(() -> keyOnLogic(keyCode, modifiers), () -> Boolean.TRUE);
        return consumed != null ? consumed : super.keyPressed(keyCode, scanCode, modifiers);
    }

    private Boolean keyOnLogic(int keyCode, int modifiers) {
        UIEvents.Keyboard keyDown = dispatchKeyEvent("keydown", keyCode, modifiers);
        if (keyDown != null && keyDown.isDefaultPrevented()) return true;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            commitAndCloseFromLogic();
            return true;
        }
        HtmlNode field = field();
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            // textarea の場合は Enter で画面を閉じず、改行を挿入する
            if (multiline) {
                if (field != null) input().textEdit().type(field, "\n");
            } else {
                commitAndCloseFromLogic();
            }
            return true;
        }
        if (field != null && input().textEdit().key(field, keyCode, modifiers)) return true;
        return null;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        boolean prevented = session().answer(() -> {
            UIEvents.Keyboard keyUp = dispatchKeyEvent("keyup", keyCode, modifiers);
            return keyUp != null && keyUp.isDefaultPrevented();
        }, () -> false);
        return prevented || super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        boolean printable = codePoint >= 0x20 && codePoint != 0x7F;
        Boolean consumed = session().answer(() -> {
            HtmlNode field = field();
            if (field == null || !printable) return null;
            input().textEdit().typeCodePoint(field, codePoint);
            return Boolean.TRUE; // 止められた文字も画面のショートカットへ流さない
        }, () -> printable ? Boolean.TRUE : null);
        return consumed != null ? consumed : super.charTyped(codePoint, modifiers);
    }

    private SessionInput input() {
        return ClientWebManager.getOrCreateSession(sessionId).input();
    }

    private UIEvents.Keyboard dispatchKeyEvent(String type, int keyCode, int modifiers) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        HtmlNode target = session != null ? session.view().findNode(baseId) : null;
        if (target == null && session != null) target = session.view().rootNode();
        boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
        boolean shift = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
        boolean alt = (modifiers & GLFW.GLFW_MOD_ALT) != 0;
        boolean meta = (modifiers & GLFW.GLFW_MOD_SUPER) != 0;
        return input().keyEvent(type, target, keyCode, ctrl, shift, alt, meta);
    }

    /** 値を確定して閉じる（Minecraft のスレッド。確定は {@link #onClose} が論理のスレッドへ入れる）。 */
    private void commitAndClose() {
        this.onClose();
    }

    /** 論理のスレッドから: 値を確定し、閉じるのは Minecraft のスレッドへ戻す。 */
    private void commitAndCloseFromLogic() {
        commit();
        com.nishiyu.enderframelib.client.ClientLogicThreads.toGame(this::onClose);
    }

    @Override
    public void onClose() {
        session().onLogic(() -> { // 値の確定と編集の片付けは論理のスレッド（M3f-9b）
            commit();
            input().textEdit().release();
            input().setActiveInputId("");
        });
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
