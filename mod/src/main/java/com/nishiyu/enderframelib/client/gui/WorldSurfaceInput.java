package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.ClientScheduler;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SurfaceHit;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceHitResolver;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.paint.scene.SceneHit;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.atomic.AtomicInteger;

import static com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleClick;
import static com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleDrag;
import static com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleHover;
import static com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleRelease;

/**
 * 世界に貼った面（ブロック・アイテム・ホログラム）へのマウスの入力（M4-6a で {@code ClientScreenInteractionManager} から出した）: 照準の先の面と
 * ホログラムを当て、押下・解放・ドラッグ・ホバーをセッションへ渡し、テキスト欄を押したら隠した入力画面を開く。画面とホログラムの描画を
 * 使うので画面のパッケージに置く（セッションの操作 {@code ClientScreenInteractionManager} は描画も画面も知らない）。
 */
public final class WorldSurfaceInput {

    private WorldSurfaceInput() {
    }

    private static final int NO_PENDING_PRESS = -1;
    private static String lastHoveredSession = "";


    private static final AtomicInteger pendingPressButton = new AtomicInteger(NO_PENDING_PRESS);
    private static volatile boolean pendingRelease = false;
    private static volatile boolean leftHeld = false;
    private static volatile boolean rightHeld = false;

    /** ティックとマウスのイベントを受け始める（クライアントの初期化が 1 回呼ぶ）。 */
    public static void register() {
        try {
            NeoForge.EVENT_BUS.addListener(WorldSurfaceInput::onClientTick);
            NeoForge.EVENT_BUS.addListener(WorldSurfaceInput::onMouseButton);
        } catch (Throwable t) {
            EnderFrameLib.LOGGER.error("Failed to register WorldSurfaceInput listeners; in-world screen interaction will not work", t);
        }
    }

    /** 直前のマウス操作で GUI を閉じたとき、同じ操作がワールド側の入力として二重に数えられないようにする。 */
    private static volatile boolean swallowNextMouseEvent = false;

    public static void swallowNextMouseEvent() { swallowNextMouseEvent = true; }

    public static void onMouseButton(InputEvent.MouseButton.Post event) {
        if (swallowNextMouseEvent) {
            swallowNextMouseEvent = false;
            resetMouseLatches();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        int button = event.getButton();
        boolean isLeft = button == GLFW.GLFW_MOUSE_BUTTON_LEFT;
        boolean isRight = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        if (!isLeft && !isRight) return;
        if (event.getAction() == GLFW.GLFW_PRESS) {
            if (isLeft) leftHeld = true; else rightHeld = true;
            // ワールド内の面では「使う操作（右クリック）」もクリック（DOM のボタン 0）として扱う。
            // 画面内では SessionInput が DOM に忠実なまま（右 = contextmenu）。
            pendingPressButton.compareAndSet(NO_PENDING_PRESS, 0);
        } else if (event.getAction() == GLFW.GLFW_RELEASE) {
            if (isLeft) leftHeld = false; else rightHeld = false;
            pendingRelease = true;
        }
    }

    private static void resetMouseLatches() {
        pendingPressButton.set(NO_PENDING_PRESS);
        pendingRelease = false;
        leftHeld = false;
        rightHeld = false;
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        ClientScheduler.onClientTick();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        if (mc.screen != null) {
            resetMouseLatches();
            return;
        }

        // セッションが破棄された後に、最後にホバーしていた ID を引きずらない
        if (!lastHoveredSession.isEmpty() && ClientWebManager.getSession(lastHoveredSession) == null) {
            lastHoveredSession = "";
            resetMouseLatches();
        }

        int pressedButton = pendingPressButton.getAndSet(NO_PENDING_PRESS);
        boolean isMouseJustPressed = pressedButton != NO_PENDING_PRESS;
        boolean isMouseJustReleased = pendingRelease;
        pendingRelease = false;
        boolean isMouseDown = leftHeld || rightHeld || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();

        if (isMouseJustReleased && !lastHoveredSession.isEmpty()) {
            handleRelease(lastHoveredSession);
        }

        SurfaceHit hit = SurfaceHitResolver.fromCrosshair(mc);
        // 空中のホログラムは、照準の先のブロックより手前にあるときだけ当たる
        SurfaceHit holoHit = HologramRenderer.pick(mc);
        if (holoHit != null) {
            double blockDistance = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK
                    ? mc.player.getEyePosition().distanceTo(mc.hitResult.getLocation()) : Double.MAX_VALUE;
            if (holoHit.distance() < blockDistance) hit = holoHit;
        }
        if (hit != null) {
            String sessionId = hit.sessionId();
            lastHoveredSession = sessionId;

            if (isMouseJustPressed) {
                SceneHit clickedHit = handleClick(sessionId, hit.pixelX(), hit.pixelY(), pressedButton);
                HtmlNode clickedNode = clickedHit != null ? clickedHit.node() : null;
                if (clickedNode != null && (clickedNode != null && clickedNode.definition().textEntry())) {
                    SessionContext session = ClientWebManager.getOrCreateSession(sessionId);
                    String baseId = clickedHit.baseId();
                    String renderId = clickedNode.is(com.nishiyu.enderframelib.core.dom.element.ElementRole.TEXTAREA) ? baseId + "_textarea" : baseId + "_input";
                    session.onLogic(() -> session.input().activateInput(renderId, baseId)); // 入力の状態は論理のスレッド（M3f-9b）
                    openInputScreen(sessionId, clickedHit, hit.masterPos());
                } else {
                    SessionContext session = ClientWebManager.getSession(sessionId);
                    if (session != null) session.onLogic(() -> session.input().setActiveInputId(""));
                }
            } else if (isMouseDown) {
                handleDrag(sessionId, hit.pixelX(), hit.pixelY());
            }
            handleHover(sessionId, hit.pixelX(), hit.pixelY());
            return;
        }

        if (!lastHoveredSession.isEmpty()) {
            handleHover(lastHoveredSession, -1, -1);
            lastHoveredSession = "";
        }
    }

    public static void openInputScreen(String sessionId, SceneHit clickedHit, BlockPos pos) {
        if (clickedHit != null && clickedHit.node() != null && (clickedHit.node() != null && clickedHit.node().definition().textEntry())) {
            Minecraft.getInstance().setScreen(new InvisibleInputScreen(sessionId, clickedHit, pos));
        }
    }
}
