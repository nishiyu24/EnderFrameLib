package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.HostStageTimes;
import com.nishiyu.enderframelib.client.InGameProfiler;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionExtensions;
import com.nishiyu.enderframelib.client.gui.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.renderer.WebBlockRenderer;
import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.host.View;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 遊びの中身（{@link Play}）を、外の世界の手前に置いた窓に映す画面。外の世界の写しと、中の世界の 2 つの使い方がある。EnderFrameLib のクライアントの側（画面・頁・計測）に
 * 触るのは、この型だけ（モニターの頁 {@link Loose} も、ここに置く）。
 */
final class McWorldScreen extends AbstractEnderScreen implements Playing {
    private static final String SESSION = "mcworld_";
    private static int opened;

    private final Play play;

    McWorldScreen(boolean inner) {
        super(Component.literal("Minecraft in Minecraft"), SESSION + opened++, 0, 0);
        play = new Play(new Sheet() {
            @Nullable @Override public View view() { return session() == null ? null : session().view(); }

            @Override public int width() { return minecraft.getWindow().getWidth(); }

            @Override public int height() { return minecraft.getWindow().getHeight(); }

            @Override public void execute(Runnable task) { if (session() != null) session().post(task); }
        }, new Play.Cursor() {
            @Override public Spot at() { return new Spot(minecraft.mouseHandler.xpos() * window().getWidth() / window().getScreenWidth(), minecraft.mouseHandler.ypos() * window().getHeight() / window().getScreenHeight()); }

            @Override public void to(Spot at) { GLFW.glfwSetCursorPos(window().getWindow(), at.x() * window().getScreenWidth() / window().getWidth(), at.y() * window().getScreenHeight() / window().getHeight()); }
        }, inner ? pick -> InnerClient.enter(null, pick) : null, null);
        setHtmlResource(McWorld.PAGE);
    }

    private Window window() { return minecraft.getWindow(); }

    @Nullable
    private SessionContext session() { return ClientWebManager.getSession(getWebSessionId()); }

    @Override
    public void render(GuiGraphics g, int x, int y, float partialTick) {
        play.frame();
        super.render(g, x, y, partialTick);
    }

    @Override
    public void tick() {
        super.tick();
        if (!play.tick()) onClose();
    }

    // ------------------------------------------------------------------ キーとマウス

    /** 画面の GUI の座標の、頁の中の場所。 */
    private Spot spot(double x, double y) { return new Spot(x / width * window().getWidth(), y / height * window().getHeight()); }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        play.clicked(spot(x, y), button);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        play.released(spot(x, y), button);
        return true;
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        play.dragged(spot(x, y), button, dx * window().getGuiScale(), dy * window().getGuiScale());
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double sx, double sy) {
        play.scrolled(spot(x, y), sx, sy);
        return true;
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        play.typed(c, modifiers);
        return true;
    }

    @Override
    public boolean keyReleased(int key, int scan, int modifiers) {
        play.keyUp(key, scan, modifiers);
        return true;
    }

    /** Esc は、捕捉の間は捕捉を解き、解けていれば画面を閉じる。 */
    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == GLFW.GLFW_KEY_F12) return super.keyPressed(key, scan, modifiers);
        if (play.keyDown(key, scan, modifiers)) return true;
        if (play.captured()) play.capture(false);
        else onClose();
        return true;
    }

    // ------------------------------------------------------------------ 終わり

    @Override
    public void onClose() {
        play.close();
        super.onClose();
    }

    @Override
    public void removed() {
        play.close();
        super.removed();
        ClientWebManager.clearSession(sessionId); // 別の画面に替わったときも、頁を残さない（開くたびに新しい頁を作る）
    }

    // ------------------------------------------------------------------ モニターに映す頁

    /** 画面を開かずに持つ頁。{@link Monitor#page} に名前を渡すと、ブロックの面に貼られる。 */
    static final class Loose implements Sheet, AutoCloseable {
        final String session = SESSION + opened++;
        private final int width, height;

        /**
         * @param width   頁の大きさ（CSS px）
         * @param density 1 CSS px の画素
         */
        Loose(int width, int height, int density) {
            this.width = width * density;
            this.height = height * density;
            ClientWebManager.initOrBindSession(session, null, McWorld.PAGE, width, height, false);
            ClientWebManager.getSession(session).requestResize(width, height, density);
        }

        @Nullable
        @Override
        public View view() {
            SessionContext s = ClientWebManager.getSession(session);
            return s == null ? null : s.view();
        }

        @Override public int width() { return width; }

        @Override public int height() { return height; }

        @Override
        public void execute(Runnable task) {
            SessionContext s = ClientWebManager.getSession(session);
            if (s != null) s.post(task);
        }

        @Override public void close() { ClientWebManager.clearSession(session); }
    }

    /** 頁 {@code session} の最初の絵ができているか。 */
    private static boolean painted(String session) {
        SessionContext s = ClientWebManager.getSession(session);
        return s != null && s.frame() != null && s.frame().hasScene();
    }

    /** モニターの面を描く。 */
    @EventBusSubscriber(modid = McWorld.OWNER, value = Dist.CLIENT)
    static final class Renderers {
        private Renderers() {}

        @SubscribeEvent static void onRegister(EntityRenderersEvent.RegisterRenderers e) { e.registerBlockEntityRenderer(Monitor.type, Surface::new); }
    }

    /** モニターの面: 頁があればそれを貼る。頁が無い間と、頁の最初の絵ができるまでは {@link Idle}。 */
    private static final class Surface extends WebBlockRenderer<Monitor> {
        Surface(BlockEntityRendererProvider.Context context) { super(context); }

        @Override
        public void render(Monitor m, float partial, @NotNull PoseStack pose, @NotNull MultiBufferSource buffer, int light, int overlay) {
            if (!m.isMaster()) return;
            if (m.page != null) {
                super.render(m, partial, pose, buffer, light, overlay);
                if (painted(m.page)) return;
            }
            Idle.draw(m, pose, buffer);
        }
    }

    /** セッションの頁に、中の世界の絵の置き場を足す（{@code META-INF/services} から引かれる）。 */
    public static final class Pictures implements SessionExtensions {
        @Override public Extension extension(String sessionId) { return sessionId.startsWith(SESSION) ? Album.extension() : ctx -> { }; }
    }

    // ------------------------------------------------------------------ 計測

    @Override public void script(Body.Keys keys) { play.script(keys); }

    @Nullable @Override public WorldView view() { return play.view(); }

    @Nullable @Override public InnerClient client() { return play.client(); }

    @Nullable GuiView gui() { return play.gui(); }

    @Nullable Chooser chooser() { return play.chooser(); }

    boolean captured() { return play.captured(); }

    /** 外の世界の写しを歩く体。 */
    Walker walker() { return (Walker) play.view().body; }

    long hostNanos() { return play.hostNanos(); }

    /** 中の窓の GUI の座標を、この画面の座標へ（台本がマウスを動かすとき）。 */
    double[] at(double x, double y) {
        Spot s = play.spot(x, y);
        return new double[] {s.x() / window().getWidth() * width, s.y() / window().getHeight() * height};
    }

    /** 台本のマウスを、中の窓の GUI の座標へ動かす。 */
    void aim(double x, double y) { play.point(play.spot(x, y)); }

    /** 描画のスレッドで UI（3D を含む）が使った時間の合計（ns）。 */
    static long uiNanos() { return InGameProfiler.PROFILER.totalNanos(HostStageTimes.Stage.HOST_UI_FRAME); }

    /** 描画のスレッドで頁を描き直した時間の合計（ns）。フレームの間に増えていれば、そのフレームに描き直している。 */
    static long paintNanos() { return InGameProfiler.PROFILER.totalNanos(HostStageTimes.Stage.CORE_RENDER); }

    /** 今持っている頁の数（画面とモニターの物）。 */
    static long pages() { return ClientWebManager.sessions().stream().filter(s -> s.sessionId().startsWith(SESSION)).count(); }

    static void measure() { InGameProfiler.PROFILER.enable(true); }

    /** 世界を作らずに頁だけを動かす（3D の費用を比べる相手）。 */
    void empty() { play.empty(); }

    /** 窓を画面いっぱいに広げ、枠を消す（本物の画面と比べるとき。画面を開く前に呼ぶ）。 */
    void full() { play.full(); }

    /** 本物の画面と並べるときに、照準と HUD を消す。 */
    void bare() { hud(false); }

    void hud(boolean on) { play.hud(on); }
}
