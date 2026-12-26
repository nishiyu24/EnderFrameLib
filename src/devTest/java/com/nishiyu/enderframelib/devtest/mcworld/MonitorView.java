package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.Set;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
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
 */
@EventBusSubscriber(modid = McWorld.OWNER, value = Dist.CLIENT)
final class MonitorView implements Playing, AutoCloseable {
    /** 視線をモニターへ寄せ終えるまで（ns）。 */
    private static final long TURN = 250_000_000;
    /** 遊んでいる間も出す、外の HUD の層。ほかは、中の HUD と重なるので隠す。 */
    private static final Set<ResourceLocation> SHOWN = Set.of(VanillaGuiLayers.CHAT, VanillaGuiLayers.TITLE, VanillaGuiLayers.DEBUG_OVERLAY);
    /** 「別のモニターで遊んでいます」と出す、周りの塊の数。 */
    private static final int AROUND = 4;

    @Nullable
    private static MonitorView now;

    private final Minecraft mc = Minecraft.getInstance();
    private final ClientLevel level = mc.level;
    private final Monitor monitor;
    final Face face;
    private final McWorldScreen.Loose sheet;
    final Play play;
    private final CameraType before = mc.options.getCameraType();
    private final long start = System.nanoTime();
    /** 外の世界を最後に描いたときの画角。 */
    private double fov = mc.options.fov().get();
    private int ticks;
    private boolean closed;
    /** 続けられなくなった理由（自分でやめたときは null）。 */
    @Nullable
    private String ended;

    private MonitorView(Monitor monitor) {
        this.monitor = monitor;
        face = monitor.face();
        sheet = new McWorldScreen.Loose(face.width() * face.pageUnits(), face.height() * face.pageUnits(), Face.DENSITY);
        play = new Play(sheet, new Play.Cursor() {
            @Nullable @Override public Spot at() { return under(mc.mouseHandler.xpos() / window().getScreenWidth(), mc.mouseHandler.ypos() / window().getScreenHeight()); }

            @Override
            public void to(Spot at) {
                double[] p = over(at);
                if (p != null) GLFW.glfwSetCursorPos(window().getWindow(), p[0] * window().getScreenWidth(), p[1] * window().getScreenHeight());
            }
        }, () -> InnerClient.enter(face.master()));
        play.full();
        monitor.page = sheet.session;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }

    /** {@code monitor} に映し始める（前に映していた物は閉じる）。 */
    static MonitorView start(Monitor monitor) {
        if (now != null) now.close();
        return now = new MonitorView(monitor);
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
        play.view();
        if (!seen()) return;
        RenderSystem.enableDepthTest();
        play.frame();
    }

    private void tick() {
        if (ended()) return;
        if (!play.tick()) close();
        else if (ticks++ % 20 == 0) elsewhere(true);
    }

    /** ほかのモニターに「別のモニターで遊んでいます」と出す・消す（本人にだけ見える）。 */
    private void elsewhere(boolean on) {
        if (mc.level != level || mc.player == null) return;
        ChunkPos at = mc.player.chunkPosition();
        for (int x = -AROUND; x <= AROUND; x++) for (int z = -AROUND; z <= AROUND; z++) {
            LevelChunk c = level.getChunkSource().getChunkNow(at.x + x, at.z + z);
            if (c != null) for (BlockEntity b : c.getBlockEntities().values()) if (b instanceof Monitor m && m.isMaster()) McWorldScreen.mark(m.idlePage(), "elsewhere", on && m != monitor);
        }
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (now == this) now = null;
        play.close();
        monitor.page = null;
        sheet.close();
        elsewhere(false);
        mc.options.setCameraType(before);
        if (held() && !((MonitorScreen) mc.screen).gone) mc.setScreen(null);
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

    /** 遊んでいる間は、外の目をモニターの真ん中へ向ける（外の体の向きは変えない）。 */
    @SubscribeEvent
    static void onAngles(ViewportEvent.ComputeCameraAngles e) {
        if (now == null || !now.held() || InnerClient.busy() || e.getCamera() != now.mc.gameRenderer.getMainCamera()) return;
        float t = Math.min(1, (System.nanoTime() - now.start) / (float) TURN), k = t * t * (3 - 2 * t);
        float[] to = now.face.gaze(now.mc.player.getEyePosition((float) e.getPartialTick()));
        e.setYaw(Mth.rotLerp(k, e.getYaw(), to[0]));
        e.setPitch(Mth.lerp(k, e.getPitch(), to[1]));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onFov(ViewportEvent.ComputeFov e) { if (now != null && e.usedConfiguredFov() && !InnerClient.busy()) now.fov = e.getFOV(); }

    /** 遊んでいる間は、外の人の照準・手・枠線・HUD を出さない（中の物は、催しを通らないか、中の処理の間に描かれる）。 */
    private static void hide(ICancellableEvent e) { if (now != null && now.held() && !InnerClient.busy()) e.setCanceled(true); }

    @SubscribeEvent static void onHand(RenderHandEvent e) { hide(e); }

    @SubscribeEvent static void onOutline(RenderHighlightEvent.Block e) { hide(e); }

    @SubscribeEvent static void onLayer(RenderGuiLayerEvent.Pre e) { if (!SHOWN.contains(e.getName())) hide(e); }
}
