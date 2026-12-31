package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.InBedChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 中のワールドの HUD と画面（Minecraft のスレッドだけ）。どちらも Minecraft 自身の物を、中の窓の大きさで動かす。描く命令は {@link Brush} が受け、
 * マウスとキーは中の画面へそのまま渡す。呼ぶのは {@link InnerClient} が {@code Minecraft} のワールドとプレイヤーを入れ替えている間だけ。
 */
final class InnerGui {
    /**
     * ページに出す物。
     *
     * @param sight  後ろの 3D と混ぜる物（照準）と、それより下の物
     * @param hud    視界に重なる、残りの物
     * @param screen 開いている画面（無ければ空）
     */
    record Drawn(List<Mark> sight, List<Mark> hud, List<Mark> screen) {
        /** 3D と混ぜる物は、3D のすぐ上の（毎フレーム描き直す）紙に要る。上下の順を変えないように、それより下の物も一緒に移す。 */
        static Drawn of(List<Mark> all, List<Mark> screen) {
            int n = all.size();
            while (n > 0 && !(all.get(n - 1) instanceof Mark.Image i && i.mix() == Mark.Mix.INVERT)) n--;
            return new Drawn(List.copyOf(all.subList(0, n)), List.copyOf(all.subList(n, all.size())), screen);
        }
    }

    /** 本物の {@code GuiLayerManager} が、HUD の層の間に空ける奥行き。 */
    private static final float LAYER = net.neoforged.neoforge.client.gui.GuiLayerManager.Z_SEPARATION;

    private final Minecraft mc;
    final Gui gui;
    final Pen pen;
    final InnerMouse mouse;
    final ChatListener chat;
    private final Strokes strokes = new Strokes();
    /** 中の窓の大きさ（画素）と、GUI の 1 目盛りの画素。 */
    private int width = 854, height = 480, scale = 2;
    private boolean resized, list;
    @Nullable
    private Screen painted;
    /** 「中のワールドを出る」を押した。 */
    private boolean leaving;

    InnerGui(Minecraft mc) {
        this.mc = mc;
        gui = new Gui(mc);
        pen = new Pen(mc.font);
        mouse = new InnerMouse(mc);
        chat = new ChatListener(mc);
    }

    /** 中の窓の大きさ（画素）。 */
    void size(int width, int height) {
        resized |= width != this.width || height != this.height;
        this.width = width;
        this.height = height;
    }

    /** GUI の 1 目盛りの画素（{@link #framed} を通るたびに、本物の式で決まる）。 */
    int scale() { return scale; }

    /** プレイヤーの一覧のキーを押しているか。 */
    void list(boolean on) { list = on; }

    boolean leaving() { return leaving; }

    // ------------------------------------------------------------------ 窓の大きさ

    /** 処理の間だけ、{@code Minecraft} の窓の大きさと GUI の倍率を、中の窓の物にする。 */
    void framed(Runnable task) {
        Window w = mc.getWindow();
        int width = w.getWidth(), height = w.getHeight();
        double before = w.getGuiScale();
        mouse.turned = false;
        w.setWidth(this.width);
        w.setHeight(this.height);
        try {
            scale = w.calculateScale(mc.options.guiScale().get(), mc.isEnforceUnicode());
            w.setGuiScale(scale);
            if (resized && mc.screen != null) mc.screen.resize(mc, w.getGuiScaledWidth(), w.getGuiScaledHeight());
            resized = false;
            task.run();
        } finally {
            w.setWidth(width);
            w.setHeight(height);
            w.setGuiScale(before);
        }
    }

    // ------------------------------------------------------------------ 1 刻み（順は Minecraft#tick と同じ）

    void tick() {
        chat.tick();
        gui.tick(false);
        int totem = ClientParts.get(ClientParts.TOTEM_TICKS, mc.gameRenderer);
        if (totem > 0) ClientParts.set(ClientParts.TOTEM_TICKS, mc.gameRenderer, totem - 1);
        if (totem == 1) ClientParts.set(ClientParts.TOTEM, mc.gameRenderer, null);
    }

    void tickScreen() {
        if (mc.screen != null) {
            if (mc.screen instanceof InBedChatScreen bed && !mc.player.isSleeping()) bed.onPlayerWokeUp();
        } else if (mc.player.isDeadOrDying()) {
            mc.setScreen(null); // 死んでいれば、本物が死亡の画面にする
        } else if (mc.player.isSleeping()) {
            mc.setScreen(new InBedChatScreen());
        }
        if (mc.screen == null) return;
        ClientParts.set(ClientParts.MISS, mc, 10000);
        mc.screen.tick();
        if (!gui.getDebugOverlay().showDebugScreen()) gui.clearCache();
    }

    // ------------------------------------------------------------------ 描く

    /**
     * HUD と画面を描かせる。要る絵がまだ揃っていなければ null（前に出した物をそのまま見せる）。
     */
    @Nullable
    Drawn paint(Stamps stamps) {
        if (painted != mc.screen) stamps.forget();
        painted = mc.screen;
        boolean listed = ClientParts.get(ClientParts.DOWN, mc.options.keyPlayerList);
        ClientParts.set(ClientParts.DOWN, mc.options.keyPlayerList, list);
        RenderSystem.enableScissor(0, 0, 0, 0); // 受け口を通らずに GL へ描く物があっても、外の画面には出さない
        try {
            DeltaTracker timer = mc.getTimer();
            Brush under = new Brush(mc, stamps, strokes, scale);
            gui.leftHeight = gui.rightHeight = 39;
            ClientParts.totem(mc.gameRenderer, under, timer.getGameTimeDeltaPartialTick(false)); // 本物も HUD の下
            RenderSystem.disableDepthTest(); // ここと下の enable は Gui#render と同じ
            for (var layer : ClientParts.layers(gui)) { // 描く前後の催しは出さない（外の MOD が、外の HUD を中へ描く）
                layer.layer().render(under, timer);
                under.pose().translate(0, 0, LAYER);
            }
            RenderSystem.enableDepthTest();
            List<Mark> hud = under.done(), screen = List.of();
            boolean whole = under.whole();
            if (mc.screen != null) {
                RenderSystem.enableDepthTest();
                Brush over = new Brush(mc, stamps, strokes, scale);
                mc.screen.renderWithTooltip(over, (int) mouse.x, (int) mouse.y, timer.getRealtimeDeltaTicks());
                screen = over.done();
                whole &= over.whole();
            }
            settle();
            stamps.develop();
            return whole ? Drawn.of(hud, screen) : null;
        } finally {
            settle();
            ClientParts.set(ClientParts.DOWN, mc.options.keyPlayerList, listed);
        }
    }

    /** GL の状態を、画面を描き始めるときの物へ戻す。 */
    private static void settle() {
        RenderSystem.disableScissor();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    // ------------------------------------------------------------------ 画面を閉じる口

    /** 死亡の画面の「タイトルへ戻る」は、外のワールドごと切断する。中のワールドだけを出るボタンに替える。 */
    void opened(ScreenEvent.Init.Post e) {
        if (!(e.getScreen() instanceof DeathScreen)) return;
        Component title = Component.translatable("deathScreen.titleScreen");
        for (var l : List.copyOf(e.getListenersList())) {
            if (!(l instanceof Button b) || !b.getMessage().equals(title)) continue;
            e.removeListener(b);
            e.addListener(Button.builder(Component.literal("中のワールドを出る"), x -> leaving = true).bounds(b.getX(), b.getY(), b.getWidth(), b.getHeight()).build());
        }
    }

    /** 開いている画面に、マウスかキーを渡す。 */
    void act(Consumer<Screen> what) {
        if (mc.screen == null) return;
        mc.screen.afterMouseAction();
        what.accept(mc.screen);
    }
}
