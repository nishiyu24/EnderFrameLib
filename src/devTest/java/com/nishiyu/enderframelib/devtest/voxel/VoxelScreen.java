package com.nishiyu.enderframelib.devtest.voxel;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import io.github.bulixengine.extension.scene3d.Scene3D;
import io.github.bulixengine.host.HostInput;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * ブロックのゲームのサンプル（3D のワールド・HUD・持ち物・メニュー・看板のフォーム）を Minecraft の画面いっぱいに動かす画面（P6e。開発の起動だけ）。
 * 場面はエンジンのサンプル {@code demo.voxel} と同じもので、論理の側はセッションの列、塊の形は渡された実行器で組む。
 */
public final class VoxelScreen extends AbstractEnderScreen {
    static final ResourceLocation PAGE = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest/voxel.html");
    private static int opened;

    /** 手で遊ぶとき（{@code /efdevc voxel}）に塊の形を組むスレッド。 */
    private static final class Pool {
        static final Executor BUILDERS = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "voxel-chunks");
            t.setDaemon(true);
            return t;
        });
    }

    private final Executor builders;
    private final int radius;
    private boolean asked;
    private volatile VoxelGame game;
    /** ページがポインターを捕捉している（カーソルを隠して窓に閉じ込めている。Minecraft のスレッド）。 */
    private boolean captured;

    /** 手で遊ぶ画面。 */
    public VoxelScreen() {
        this(Pool.BUILDERS, 8);
    }

    /** @param radius ワールドの半径（塊）。負なら同じページを 3D なしで動かす（費用を比べる相手） */
    public VoxelScreen(Executor builders, int radius) {
        super(Component.literal("Voxel"), "devtest_voxel_" + opened++, 0, 0);
        this.builders = builders;
        this.radius = radius;
        setHtmlResource(PAGE);
    }

    /** 場面が動いているか（ページを読み終えてから作る。Minecraft のスレッド）。 */
    boolean ready() {
        SessionContext session = ClientWebManager.getSession(getWebSessionId());
        if (game != null || session == null) return game != null;
        if (!asked) {
            asked = true;
            session.post(() -> {
                var view = session.view();
                if (view.window().getDocument().getElementById("world") != null) {
                    game = new VoxelGame(view.window().getDocument(), view.extensions().require(Scene3D.class), builders, session::post, 4, radius);
                } else {
                    asked = false;
                }
            });
        }
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        ready();
        SessionContext session = ClientWebManager.getSession(getWebSessionId());
        capture(session != null && session.view().input().pointerLock().isPresent());
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void capture(boolean on) {
        if (captured == on) return;
        captured = on;
        GLFW.glfwSetInputMode(Minecraft.getInstance().getWindow().getWindow(), GLFW.GLFW_CURSOR, on ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL);
    }

    /** 捕捉の間は、GUI のマスに丸める前のマウスの位置を使う（視点の回転が段にならない）。 */
    @Override
    protected double toWebX(double mouseX) { return captured ? support().mouse()[0] : super.toWebX(mouseX); }

    @Override
    protected double toWebY(double mouseY) { return captured ? support().mouse()[1] : super.toWebY(mouseY); }

    /** 捕捉の間の Esc は捕捉を解く（ページがメニューを開く）。捕捉していなければ画面を閉じる。 */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (captured && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            input(HostInput.keyDown("Escape", "Escape", 0));
            input(HostInput.keyUp("Escape", "Escape", 0));
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void removed() {
        capture(false);
        super.removed();
    }

    /** ページの大きさ（CSS px）。 */
    int pageWidth() { return getVirtualWidth(); }

    int pageHeight() { return getVirtualHeight(); }

    /** スクリプトの入力を渡す（Minecraft のスレッド）。 */
    void input(HostInput e) {
        ClientWebManager.getSession(getWebSessionId()).send(e);
    }

    /** 場面（論理の側だけが触る）。 */
    VoxelGame game() { return game; }
}
