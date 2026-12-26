package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SurfaceHit;
import com.nishiyu.enderframelib.client.renderer.HologramRenderer;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceHitResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleClick;
import static com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleDrag;
import static com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleHover;
import static com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleRelease;

/**
 * 世界に貼った面（ブロック・アイテム・ホログラム）へのマウスの入力（M4-6a で {@code ClientScreenInteractionManager} から出した）: 照準の先の面と
 * ホログラムを当て、押下・解放・ドラッグ・ホバーをセッションへ渡し、テキスト欄を押したら隠した入力画面を開く。画面とホログラムの描画を
 * 使うので画面のパッケージに置く（セッションの操作 {@code ClientScreenInteractionManager} は描画も画面も知らない）。
 *
 * <p>状態（クライアントのマウスは 1 つ）は {@link #register} が作る 1 つの実体が持ち、イベントの受け手に結ぶ（static の欄に置かない。M6f-7C）。</p>
 */
public final class WorldSurfaceInput {
    private static final int NO_PENDING_PRESS = -1;
    /** 押下の後、文字の欄にフォーカスが移ったかを見る tick の数。 */
    private static final int EDIT_CHECK_TICKS = 5;

    private String lastHoveredSession = "";
    /** 最後に当てた点（離したときに使う。ビューの CSS px）。 */
    private double lastX = -1, lastY = -1;
    /** 押下の後、文字の欄にフォーカスが移ったかを見るセッションと面・残りの tick。 */
    private String editCheckSession = "";
    private BlockPos editCheckPos;
    private int editCheckTicks;

    // マウスのイベント（入力のスレッド）と tick（Minecraft のスレッド）の間で渡す印
    private final AtomicInteger pendingPressButton = new AtomicInteger(NO_PENDING_PRESS);
    private final AtomicBoolean pendingRelease = new AtomicBoolean();
    private final AtomicBoolean leftHeld = new AtomicBoolean();
    private final AtomicBoolean rightHeld = new AtomicBoolean();
    /** 直前のマウス操作で GUI を閉じたとき、同じ操作がワールド側の入力として二重に数えられないようにする。 */
    private final AtomicBoolean swallowNextMouseEvent = new AtomicBoolean();

    WorldSurfaceInput() {
    }

    /** ティックとマウスのイベントを受け始める（クライアントの初期化が 1 回呼ぶ）。 */
    public static void register() {
        try {
            WorldSurfaceInput input = new WorldSurfaceInput();
            NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> input.onClientTick());
            NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Post e) -> input.onMouseButton(e.getButton(), e.getAction()));
        } catch (Throwable t) {
            EnderFrameLib.LOGGER.error("Failed to register WorldSurfaceInput listeners; in-world screen interaction will not work", t);
        }
    }

    void swallowNextMouseEvent() {
        swallowNextMouseEvent.set(true);
    }

    void onMouseButton(int button, int action) {
        if (swallowNextMouseEvent.getAndSet(false)) {
            resetMouseLatches();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        boolean isLeft = button == GLFW.GLFW_MOUSE_BUTTON_LEFT;
        boolean isRight = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        if (!isLeft && !isRight) return;
        if (action == GLFW.GLFW_PRESS) {
            (isLeft ? leftHeld : rightHeld).set(true);
            // ワールド内の面では「使う操作（右クリック）」もクリック（DOM のボタン 0）として扱う。
            // 画面内では SessionInput が DOM に忠実なまま（右 = contextmenu）。
            pendingPressButton.compareAndSet(NO_PENDING_PRESS, 0);
        } else if (action == GLFW.GLFW_RELEASE) {
            (isLeft ? leftHeld : rightHeld).set(false);
            pendingRelease.set(true);
        }
    }

    private void resetMouseLatches() {
        pendingPressButton.set(NO_PENDING_PRESS);
        pendingRelease.set(false);
        leftHeld.set(false);
        rightHeld.set(false);
    }

    void onClientTick() {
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
        boolean isMouseJustReleased = pendingRelease.getAndSet(false);
        boolean isMouseDown = leftHeld.get() || rightHeld.get() || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();

        if (isMouseJustReleased && !lastHoveredSession.isEmpty()) {
            handleRelease(lastHoveredSession, lastX, lastY, 0);
        }
        // 押下で文字の欄にフォーカスが移ったら、編集の画面を開く（押下は論理の側で処理されるので、数 tick のうちに確定したフレームで見る）
        if (!editCheckSession.isEmpty() && editCheckTicks-- > 0) {
            SessionContext editing = ClientWebManager.getSession(editCheckSession);
            if (editing != null && editing.frame().editing()) {
                mc.setScreen(new InvisibleInputScreen(editCheckSession, editCheckPos, this::swallowNextMouseEvent));
                editCheckSession = "";
                return;
            }
        } else {
            editCheckSession = "";
        }

        SurfaceHit hit = SurfaceHitResolver.fromCrosshair(mc);
        // 空中のホログラムは、照準の先のブロックより手前にあるときだけ当たる
        SurfaceHit holoHit = HologramRenderer.pick(mc);
        if (holoHit != null) {
            double blockDistance = mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK
                    ? mc.player.getEyePosition().distanceTo(mc.hitResult.getLocation()) : Double.MAX_VALUE;
            if (holoHit.distance() < blockDistance) hit = holoHit;
        }
        // 頁の無い面は、何も指していないのと同じ（EF3-13）。覚えると、次の tick に「閉じたセッション」として、隣の面への押下まで捨てる
        if (hit != null && ClientWebManager.getSession(hit.sessionId()) != null) {
            String sessionId = hit.sessionId();
            lastHoveredSession = sessionId;

            lastX = hit.pixelX();
            lastY = hit.pixelY();
            handleHover(sessionId, hit.pixelX(), hit.pixelY());
            if (isMouseJustPressed) {
                handleClick(sessionId, hit.pixelX(), hit.pixelY(), pressedButton);
                editCheckSession = sessionId; // 文字の欄を押したかはフォーカスで分かる（上で見る）
                editCheckPos = hit.masterPos();
                editCheckTicks = EDIT_CHECK_TICKS;
            } else if (isMouseDown) {
                handleDrag(sessionId, hit.pixelX(), hit.pixelY());
            }
            return;
        }

        if (!lastHoveredSession.isEmpty()) {
            com.nishiyu.enderframelib.client.ClientScreenInteractionManager.handleLeave(lastHoveredSession);
            lastHoveredSession = "";
        }
    }
}
