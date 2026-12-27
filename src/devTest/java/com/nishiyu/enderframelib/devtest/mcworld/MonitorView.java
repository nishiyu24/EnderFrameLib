package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * モニターに映している遊び（クライアントで 1 つだけ。Minecraft のスレッドだけ）。頁はブロックの面に EnderFrameLib が貼るので、ここは中身（{@link Play}）を進め、
 * 続けられなくなったら片付ける。中の世界の欄の入れ替えは、外の世界を描き始める前（フレームの初め）と、刻みの終わりにだけ起きる。
 *
 * <p>遊ぶのをやめると（{@link #rest}）、中の世界から出て、最後にいた所の景色だけが、見る位置で奥が変わる窓として残る（{@link Pane}）。もう動かない。</p>
 */
@EventBusSubscriber(modid = McWorld.OWNER, value = Dist.CLIENT)
final class MonitorView implements Playing, AutoCloseable {
    /** 遊んでいる間も出す、外の HUD の層。ほかは、中の HUD と重なるので隠す。 */
    private static final Set<ResourceLocation> SHOWN = Set.of(VanillaGuiLayers.CHAT, VanillaGuiLayers.TITLE, VanillaGuiLayers.DEBUG_OVERLAY);
    @Nullable
    private static MonitorView now;
    /** やめてから、目が窓の見え方へ移り終えるまでと、景色が揃うのを待つ長さ（ns）。 */
    private static final long EASE = 300_000_000, PATIENCE = 10_000_000_000L;
    /** 景色が揃ったとみなす、続けて揃っていたフレームの数。 */
    private static final int CALM = 10;

    private final Minecraft mc = Minecraft.getInstance();
    private final ClientLevel level = mc.level;
    private final Monitor monitor;
    final Face face;
    private final McWorldScreen.Loose sheet;
    final Play play;
    private final CameraType before = mc.options.getCameraType();
    /** 外の世界を最後に描いたときの画角。 */
    private double fov = mc.options.fov().get();
    private boolean closed;
    /** 続けられなくなった理由（自分でやめたときは null）。 */
    @Nullable
    private String ended;
    /** やめた後の、窓の場所（遊んでいる間は null）・やめた時刻・景色が揃ってからのフレームの数。 */
    @Nullable
    private Pane.Window pane;
    private long left;
    private int calm;

    private MonitorView(Monitor monitor, Tunnel.@Nullable Pick pick) {
        this.monitor = monitor;
        face = monitor.face();
        sheet = new McWorldScreen.Loose(face.width() * face.pageUnits(), face.height() * face.pageUnits(), Face.DENSITY);
        play = new Play(sheet, new Play.Cursor() {
            @Nullable @Override public Spot at() { return resting() ? null : under(mc.mouseHandler.xpos() / window().getScreenWidth(), mc.mouseHandler.ypos() / window().getScreenHeight()); }

            @Override
            public void to(Spot at) {
                double[] p = resting() ? null : over(at);
                if (p != null) GLFW.glfwSetCursorPos(window().getWindow(), p[0] * window().getScreenWidth(), p[1] * window().getScreenHeight());
            }
        }, to -> InnerClient.enter(face.master(), to), pick);
        play.full();
        monitor.page = sheet.session;
        monitor.interval = Monitor.LIVELY;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    /** {@code monitor} に映し始める（前に映していた物は閉じる）。景色を残してあるモニターなら、選ばせずに、そのワールドの続きを開く。 */
    static MonitorView start(Monitor monitor) {
        var pick = now != null && now.monitor == monitor && now.resting() ? now.play.picked() : null;
        if (now != null) now.close();
        return now = new MonitorView(monitor, pick);
    }

    /** 今映している物（無ければ null）。 */
    @Nullable static MonitorView now() { return now; }

    private Window window() { return mc.getWindow(); }

    // ------------------------------------------------------------------ 目とカーソル

    private Face.Lens lens() {
        Camera c = mc.gameRenderer.getMainCamera();
        return new Face.Lens(c.getPosition(), c.getLookVector(), c.getUpVector(), c.getLeftVector(), fov, (double) window().getWidth() / window().getHeight());
    }

    /** 画面のうちの割合の場所（左上が 0）が指す、頁の中の場所。 */
    @Nullable
    Spot under(double x, double y) { return face.under(lens(), x * 2 - 1, 1 - y * 2); }

    /** {@link #under} の逆。目の後ろなら null。 */
    double @Nullable [] over(Spot at) {
        double[] p = face.over(lens(), at);
        return p == null ? null : new double[] {(p[0] + 1) / 2, (1 - p[1]) / 2};
    }

    /** 見えない画面が開いている（見るだけのときは、外の人のまま）。 */
    private boolean held() { return mc.screen instanceof MonitorScreen s && s.view == this; }

    /** 面が外の世界の視界に入っているか（前のフレームの視界で見る）。 */
    boolean seen() {
        var frustum = mc.levelRenderer.getFrustum();
        return face.before(mc.gameRenderer.getMainCamera().getPosition()) && (frustum == null || frustum.isVisible(face.box()));
    }

    // ------------------------------------------------------------------ 1 フレームと 1 刻み

    /** 続けられない理由（続けられれば null。黙って終わるなら空）。サーバーも同じことを自分で確かめる。 */
    @Nullable
    private String over() {
        if (mc.level != level || mc.player == null) return "";
        if (monitor.isRemoved() || Monitor.at(level, face.master()) != monitor || !monitor.face().equals(face)) return InnerWorld.BROKEN;
        if (resting()) return null; // 景色だけなので、どこからでも見られる
        if (!face.reaches(mc.player.getEyePosition(), mc.player.blockInteractionRange() + InnerWorld.STAY)) return InnerWorld.FAR;
        return play.client() == null ? null : play.client().why();
    }

    private boolean ended() {
        String why = over();
        if (why == null) return false;
        ended = why;
        close();
        if (!why.isEmpty() && mc.player != null) mc.player.displayClientMessage(Component.literal(why), true);
        return true;
    }

    /** 見えていないときは、頁も 3D も進めない（中の世界へ入るところまでと、中の世界の刻みは進む）。 */
    private void frame() {
        if (ended()) return;
        if (resting()) {
            if (!still()) settle();
            else if (seen()) play.view().frame(0);
            return;
        }
        play.view();
        if (!seen()) return;
        RenderSystem.enableDepthTest();
        play.frame();
    }

    private void tick() {
        if (ended() || still()) return;
        if (!play.tick() && !resting()) close();
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (now == this) now = null;
        play.close();
        monitor.page = null;
        sheet.close();
        mc.options.setCameraType(before);
        if (held() && !((MonitorScreen) mc.screen).gone) mc.setScreen(null);
    }

    // ------------------------------------------------------------------ やめた後の景色

    /** 遊ぶのをやめ、最後にいた所を窓として残す（まだ何も映っていなければ、消す）。 */
    void rest() {
        if (closed || resting()) return;
        if (play.view() == null || play.client() == null || play.client().player() == null) {
            close();
            return;
        }
        play.rest();
        mc.options.setCameraType(before);
        monitor.interval = Monitor.EVERY;
        pose(play.view());
    }

    boolean resting() { return pane != null; }

    /** 景色が揃って、止まっているか。 */
    boolean still() { return resting() && play.view() != null && play.view().frozen(); }

    /** 今いる所を窓にする（資源の読み直しで {@code v} が作り直されたときも）。 */
    private void pose(WorldView v) {
        Pane.Window w = pane = Pane.Window.of(face, play.client().player());
        Eye from = v.eye();
        left = System.nanoTime();
        calm = 0;
        v.window(w, () -> {
            double t = Math.min(1, (System.nanoTime() - left) / (double) EASE);
            return Pane.of(face, w, mc.player.getEyePosition(mc.getTimer().getGameTimeDeltaPartialTick(true)), from, t * t * (3 - 2 * t));
        });
    }

    /**
     * 窓の景色が揃うまで進めて、止める。中の人の視界の外だった物が揃うまでは、見ていなくても進める。その間に中の世界から出されても
     * （離れた・裏へ回った・傷ついた）、景色は消さず、届いていた分で仕上げる。
     */
    private void settle() {
        WorldView v = play.view();
        boolean alone = v.body.gone();
        if (mc.player.isDeadOrDying() || alone && !v.posed()) { // 外の体が死んだ（傷ついて出されるのと同じ）か、窓の姿を 1 度も集めていない（手が写ったまま）
            close();
            return;
        }
        boolean late = alone && v.stale(); // 資源も替わったので、もう組み立てられない
        if (!late) {
            play.frame();
            if (play.view() == null) {
                close();
                return;
            }
            if (play.view() != v) pose(v = play.view());
        }
        long passed = System.nanoTime() - left;
        calm = v.settled() ? calm + 1 : 0;
        if (!late && passed <= PATIENCE && (passed <= EASE || calm <= CALM)) return;
        play.freeze();
    }

    // ------------------------------------------------------------------ 試し

    @Nullable @Override public WorldView view() { return play.view(); }

    @Nullable @Override public InnerClient client() { return play.client(); }

    @Override public void script(Body.Keys keys) { play.script(keys); }

    @Nullable String why() { return ended; }

    // ------------------------------------------------------------------ 催し

    /** 頁の論理の側に今のフレームを頼む前に済ませる（今の目の位置が、このフレームに間に合う）。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onFrame(RenderFrameEvent.Pre e) { if (now != null) now.frame(); }

    @SubscribeEvent static void onTick(ClientTickEvent.Post e) { if (now != null) now.tick(); }

    @SubscribeEvent static void onLeave(ClientPlayerNetworkEvent.LoggingOut e) { if (now != null) now.close(); }

    /** 受け取った「押した」のマウスのボタン。その「放した」だけを受け取る（外へ渡した「押した」の「放した」を取ると、外の人が押し続けたままになる）。 */
    private static int taken;

    @SubscribeEvent
    static void onButton(InputEvent.MouseButton.Pre e) {
        int bit = 1 << e.getButton();
        boolean down = e.getAction() == GLFW.GLFW_PRESS, mine = down ? press(InputConstants.Type.MOUSE.getOrCreate(e.getButton())) : (taken & bit) != 0;
        taken = down && mine ? taken | bit : taken & ~bit;
        if (mine) e.setCanceled(true);
    }

    /** 「使う」や「掘る」をキーに割り当てている人。催しは、外の操作の印が付いた後に来るので、印を消す（消さないと、モニターを壊してしまう）。 */
    @SubscribeEvent
    static void onKey(InputEvent.Key e) {
        InputConstants.Key key = InputConstants.getKey(e.getKey(), e.getScanCode());
        if (e.getAction() != GLFW.GLFW_PRESS || !press(key)) return;
        for (KeyMapping k : new KeyMapping[] {Minecraft.getInstance().options.keyUse, Minecraft.getInstance().options.keyAttack}) {
            if (!k.isActiveAndMatches(key)) continue;
            k.setDown(false);
            while (k.consumeClick()) { }
        }
    }

    /**
     * 照準でモニターの表を押した（押した瞬間にだけ来る。押し続けて置いても、置いたばかりのモニターでは始まらない）。受け取れば true。「使う」なら、表のどこでも
     * 遊び始める。残した景色の「画面を消す」は、「掘る」でも押せる。ほかの「掘る」と、しゃがんでの「使う」は、外の操作のまま（壊す・表に向けて置く）。
     */
    private static boolean press(InputConstants.Key key) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) return false;
        boolean use = mc.options.keyUse.isActiveAndMatches(key) && !mc.player.isSecondaryUseActive();
        Idle.Aim a = use || mc.options.keyAttack.isActiveAndMatches(key) ? Idle.aim() : null;
        if (a == null) return false;
        boolean mine = now != null && now.monitor == a.monitor();
        if (mine && now.resting() && a.off()) now.close();
        else if (!use) return false;
        else if (mine || Idle.why(a.monitor()).isEmpty()) MonitorScreen.open(a.monitor().getBlockPos());
        return true;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onFov(ViewportEvent.ComputeFov e) { if (now != null && e.usedConfiguredFov() && !InnerClient.busy()) now.fov = e.getFOV(); }

    /** 遊んでいる間は、外の人の照準・手・枠線・HUD を出さない（中の物は、催しを通らないか、中の処理の間に描かれる）。 */
    private static void hide(ICancellableEvent e) { if (now != null && now.held() && !InnerClient.busy()) e.setCanceled(true); }

    @SubscribeEvent static void onHand(RenderHandEvent e) { hide(e); }

    @SubscribeEvent
    static void onOutline(RenderHighlightEvent.Block e) {
        hide(e);
        if (now != null && now.resting() && !InnerClient.busy() && now.face.box().contains(e.getTarget().getBlockPos().getCenter())) e.setCanceled(true);
    }

    @SubscribeEvent static void onLayer(RenderGuiLayerEvent.Pre e) { if (!SHOWN.contains(e.getName())) hide(e); }
}
