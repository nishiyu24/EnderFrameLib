package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.sounds.MusicManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 中のワールドで遊ぶ 1 人の、クライアントの側の全て（Minecraft のスレッドだけ）。2 つ目の {@link ClientLevel} と本物の {@link LocalPlayer} を持つ。
 *
 * <p>Minecraft の処理は {@code Minecraft.getInstance()} のワールドとプレイヤーを見るので、中の処理の間だけそれを中の物に入れ替え、必ず元へ戻す
 * （{@link #inside}）。歩く・掘る・置くは、キーの割り当ての「押した」を渡して Minecraft 自身のキーの処理に決めさせる。</p>
 */
@EventBusSubscriber(modid = McWorld.OWNER, value = Dist.CLIENT)
final class InnerClient implements Body, AutoCloseable {
    /** 1 フレームに、届いたパケットの処理に使ってよい時間（ns）。 */
    private static final long HANDLING = 2_000_000;

    @Nullable
    private static InnerClient now;
    private static boolean inside;
    private static final Map<String, Integer> DROPPED = new TreeMap<>();

    /** {@code Minecraft} から借りる欄の中身。 */
    private static final class Held {
        ClientLevel level;
        LocalPlayer player;
        MultiPlayerGameMode mode;
        Entity camera, pick;
        HitResult hit;
        Screen screen;
        Object renderer, particles, buffers, sounds, music, eye, hands, gui, font, mouse, chat, totem;
        int miss, delay, totemTicks;
        float totemX, totemY;

        static Held of(Minecraft mc) {
            Held h = new Held();
            h.level = mc.level;
            h.player = mc.player;
            h.mode = mc.gameMode;
            h.camera = mc.cameraEntity;
            h.pick = mc.crosshairPickEntity;
            h.hit = mc.hitResult;
            h.screen = mc.screen;
            h.renderer = ClientParts.get(ClientParts.RENDERER, mc);
            h.particles = ClientParts.get(ClientParts.PARTICLES, mc);
            h.buffers = ClientParts.get(ClientParts.BUFFERS, mc);
            h.sounds = ClientParts.get(ClientParts.SOUNDS, mc);
            h.music = mc.getMusicManager();
            h.eye = ClientParts.get(ClientParts.CAMERA, mc.gameRenderer);
            h.hands = ClientParts.get(ClientParts.HANDS, mc.gameRenderer);
            h.gui = mc.gui;
            h.font = mc.font;
            h.mouse = mc.mouseHandler;
            h.chat = mc.getChatListener();
            h.totem = ClientParts.get(ClientParts.TOTEM, mc.gameRenderer);
            h.totemTicks = ClientParts.get(ClientParts.TOTEM_TICKS, mc.gameRenderer);
            h.totemX = ClientParts.get(ClientParts.TOTEM_X, mc.gameRenderer);
            h.totemY = ClientParts.get(ClientParts.TOTEM_Y, mc.gameRenderer);
            h.miss = ClientParts.get(ClientParts.MISS, mc);
            h.delay = ClientParts.get(ClientParts.USE_DELAY, mc);
            return h;
        }

        void put(Minecraft mc) {
            mc.level = level;
            mc.player = player;
            mc.gameMode = mode;
            mc.cameraEntity = camera;
            mc.crosshairPickEntity = pick;
            mc.hitResult = hit;
            mc.screen = screen;
            ClientParts.set(ClientParts.RENDERER, mc, renderer);
            ClientParts.set(ClientParts.PARTICLES, mc, particles);
            ClientParts.set(ClientParts.BUFFERS, mc, buffers);
            ClientParts.set(ClientParts.SOUNDS, mc, sounds);
            ClientParts.set(ClientParts.MUSIC, mc, music);
            ClientParts.set(ClientParts.CAMERA, mc.gameRenderer, eye);
            ClientParts.set(ClientParts.HANDS, mc.gameRenderer, hands);
            ClientParts.set(ClientParts.GUI, mc, gui);
            ClientParts.set(ClientParts.FONT, mc, font);
            ClientParts.set(ClientParts.MOUSE, mc, mouse);
            ClientParts.set(ClientParts.CHAT, mc, chat);
            ClientParts.set(ClientParts.TOTEM, mc.gameRenderer, totem);
            ClientParts.set(ClientParts.TOTEM_TICKS, mc.gameRenderer, totemTicks);
            ClientParts.set(ClientParts.TOTEM_X, mc.gameRenderer, totemX);
            ClientParts.set(ClientParts.TOTEM_Y, mc.gameRenderer, totemY);
            ClientParts.set(ClientParts.MISS, mc, miss);
            ClientParts.set(ClientParts.USE_DELAY, mc, delay);
        }
    }

    private final Minecraft mc = Minecraft.getInstance();
    private final ClientPacketListener outer = mc.getConnection();
    private final Wire wire;
    private final InnerLink link;
    /** 頼んだこと。 */
    @Nullable
    private BlockPos at;
    private Tunnel.Pick pick;
    private Held mine = new Held();
    private final LightTexture light;
    private final Camera eye = new Camera();
    private final InnerSounds sounds;
    private final InnerGui gui;
    /** パーティクルとひびを溜めているワールド。 */
    @Nullable
    private ClientLevel drawn;
    /** 次の刻みで渡す「押した」。 */
    private final List<KeyMapping> pressed = new ArrayList<>();
    @Nullable
    private String why;
    /** 入れるまでの、サーバーからの知らせと、答えを待っている確認（無ければ null）。 */
    private String said = "中のワールドを用意しています";
    @Nullable
    private String question;
    private boolean closed;
    private long nanos;

    private InnerClient() {
        var name = Tunnel.inner(mc.player.getGameProfile());
        wire = new Wire(PacketFlow.CLIENTBOUND, Tunnel.UP, outer.registryAccess(), outer.getConnectionType(), outer.getConnection());
        link = new InnerLink(mc, wire, name, outer, reason -> { if (why == null) why = reason; });
        sounds = new InnerSounds(mc, eye);
        gui = new InnerGui(mc);
        mine.gui = gui.gui;
        mine.font = gui.pen;
        mine.mouse = gui.mouse;
        mine.chat = gui.chat;
        mine.renderer = Quiet.levels();
        mine.particles = Quiet.particles();
        mine.buffers = Quiet.buffers();
        mine.sounds = sounds;
        mine.music = new MusicManager(mc); // エンドの終わりの画面が、自分の曲を鳴らして止める。ほかの曲は鳴らさない
        mine.eye = eye;
        mine.hands = new ItemInHandRenderer(mc, mc.getEntityRenderDispatcher(), mc.getItemRenderer());
        light = new LightTexture(mc.gameRenderer, mc);
    }

    /**
     * 中のワールドへ入るよう頼む。入れたかは {@link #ready} と {@link #why} で見る。
     *
     * @param at 遊ぶモニターの左下のブロック（画面で遊ぶなら null）
     */
    static InnerClient enter(@Nullable BlockPos at, Tunnel.Pick pick) {
        if (now != null) now.close();
        DROPPED.clear();
        now = new InnerClient();
        now.ask(at, pick);
        return now;
    }

    private void ask(@Nullable BlockPos at, Tunnel.Pick pick) {
        this.at = at;
        this.pick = pick;
        if (outer.hasChannel(Tunnel.Ask.TYPE)) outer.send(new Tunnel.Ask(true, Optional.ofNullable(at), pick));
        else why = "このサーバーには、中のワールドのサンプルがありません";
    }

    /** 入れるまでの知らせ。 */
    String said() { return said; }

    /** 開く前の確認（無ければ null）。 */
    @Nullable String question() { return question; }

    /** 確認に「はい」と答える。 */
    void agree() {
        question = null;
        ask(at, pick.yes());
    }

    // ------------------------------------------------------------------ 入れ替え

    /** 中のワールドの処理をする。その間だけ {@code Minecraft} のワールドとプレイヤーは中の物になる。落ちたら中のワールドだけをやめる。 */
    private void inside(Runnable task) {
        if (inside || closed) throw new IllegalStateException("入れ子か、閉じた後の処理");
        long t0 = System.nanoTime();
        Held theirs = Held.of(mc);
        inside = true;
        mine.put(mc);
        try {
            task.run();
        } catch (RuntimeException e) {
            McWorld.LOG.error("中のワールドの、クライアントの側の処理が落ちた", e);
            why = "中のワールドの処理が落ちました（ログを見てください）";
        } finally {
            mine = Held.of(mc);
            theirs.put(mc);
            inside = false;
        }
        if (gui.mouse.turned) mc.updateTitle(); // 中の画面の開閉で、窓の題が中の接続の物になっている
        gui.mouse.turned = false;
        if (outer.getConnection().isConnected()) wire.drain(b -> outer.send(new Tunnel.Up(b)));
        nanos += System.nanoTime() - t0;
    }

    /** 今、中のワールドの処理の間か（{@code Minecraft} のワールドとプレイヤーが、中の物になっている）。 */
    static boolean busy() { return inside; }

    /** {@link #inside} のうち、画面と HUD が動く処理。窓の大きさも中の窓の物にする。 */
    private void framed(Runnable task) { inside(() -> gui.framed(task)); }

    /** 中のワールドの、見せない物を数える。 */
    static void drop(String what) { DROPPED.merge(what, 1, Integer::sum); }

    static Map<String, Integer> dropped() { return DROPPED; }

    static void receive(byte[] bytes) { if (now != null) now.wire.receive(bytes); }

    static void shut(String why) { if (now != null && now.why == null) now.why = why; }

    static void say(String text, boolean question) {
        if (now == null) return;
        if (question) now.question = text;
        else now.said = text;
    }

    static void entered(UUID id, String name) { if (now != null) now.link.name(Tunnel.inner(now.mc.player.getGameProfile(), id, name)); }

    // ------------------------------------------------------------------ 1 刻みと 1 フレーム（順は Minecraft#tick と同じ）

    private void deliver(long until) {
        try {
            wire.deliver(Integer.MAX_VALUE, until);
        } catch (RuntimeException e) {
            McWorld.LOG.error("中のワールドから読めないパケットが届いた", e);
            why = "読めないパケットが届きました";
        }
        if (drawn != mc.level) Quiet.world(drawn = mc.level); // 参加したか、次元を移った
    }

    @Override
    public void step(Keys k) {
        if (gone()) return;
        framed(() -> {
            deliver(Long.MAX_VALUE);
            if (mc.player == null) return;
            countDown(ClientParts.USE_DELAY);
            gui.tick();
            mc.gameRenderer.pick(1);
            mc.gameMode.tick();
            gui.tickScreen();
            Map<KeyMapping, Boolean> before = hold(mc.screen == null ? k : Keys.NONE);
            try {
                if (mc.screen == null) {
                    ClientParts.keys(mc);
                    countDown(ClientParts.MISS);
                }
                mc.gameRenderer.itemInHandRenderer.tick();
                if (mc.level.tickRateManager().runsNormally()) mc.levelRenderer.tickRain(eye);
                mc.levelRenderer.tick();
                mc.level.tickEntities();
            } finally {
                before.forEach((key, down) -> {
                    ClientParts.set(ClientParts.DOWN, key, down);
                    ClientParts.set(ClientParts.CLICKS, key, 0);
                });
            }
            mc.level.tick(() -> true);
            mc.level.animateTick(mc.player.getBlockX(), mc.player.getBlockY(), mc.player.getBlockZ());
            mc.particleEngine.tick();
            sounds.forget();
            light.tick();
        });
    }

    private void countDown(java.lang.reflect.Field f) {
        int n = ClientParts.get(f, mc);
        if (n > 0) ClientParts.set(f, mc, n - 1);
    }

    /** キーの割り当てを、渡された押し方にする。元の「押している」を返す。 */
    private Map<KeyMapping, Boolean> hold(Keys k) {
        var o = mc.options;
        Map<KeyMapping, Boolean> want = new java.util.IdentityHashMap<>(), before = new java.util.IdentityHashMap<>();
        want.put(o.keyUp, k.up());
        want.put(o.keyDown, k.down());
        want.put(o.keyLeft, k.left());
        want.put(o.keyRight, k.right());
        want.put(o.keyJump, k.jump());
        want.put(o.keyShift, k.sneak());
        want.put(o.keySprint, k.sprint());
        want.put(o.keyAttack, k.attack());
        want.put(o.keyUse, k.use());
        for (KeyMapping p : pressed) want.putIfAbsent(p, false);
        want.forEach((key, down) -> {
            before.put(key, ClientParts.get(ClientParts.DOWN, key));
            ClientParts.set(ClientParts.DOWN, key, down);
        });
        for (KeyMapping p : pressed) ClientParts.set(ClientParts.CLICKS, p, ClientParts.<Integer>get(ClientParts.CLICKS, p) + 1);
        pressed.clear();
        return before;
    }

    @Override
    public void frame(float partial) {
        if (gone()) return;
        framed(() -> {
            deliver(System.nanoTime() + HANDLING);
            if (mc.player == null) return;
            mc.level.pollLightUpdates();
            mc.level.getChunkSource().getLightEngine().runLightUpdates();
            light.updateLightTexture(partial);
        });
    }

    @Override
    public void draw(Things things, Runnable task) {
        if (gone()) return;
        Quiet.buffers().to = things;
        try {
            inside(task);
        } finally {
            Quiet.buffers().to = null;
        }
    }

    // ------------------------------------------------------------------ HUD と画面

    /** HUD と画面を描かせる。まだ見せられなければ null（前に出した物をそのまま見せる）。 */
    @Nullable
    InnerGui.Drawn paint(Stamps stamps) {
        InnerGui.Drawn[] out = {null};
        if (!gone() && mine.player != null) framed(() -> { if (mc.player != null) out[0] = gui.paint(stamps); });
        return gone() ? null : out[0];
    }

    InnerGui gui() { return gui; }

    /** 開いている中の画面（無ければ null）。 */
    @Nullable
    Screen screen() { return mine.screen; }

    /** 開いている中の画面に、マウスかキーを渡す。 */
    void act(Consumer<Screen> what) { if (!gone()) framed(() -> gui.act(what)); }

    /** 中で働くキー。 */
    private List<KeyMapping> known() {
        var o = mc.options;
        List<KeyMapping> all = new ArrayList<>(List.of(o.keyHotbarSlots));
        all.addAll(List.of(o.keyAttack, o.keyUse, o.keyPickItem, o.keyDrop, o.keySwapOffhand, o.keyInventory, o.keyChat, o.keyCommand, o.keyAdvancements));
        return all;
    }

    @Override
    public void press(InputConstants.Key key) {
        if (screen() == null) for (KeyMapping k : known()) if (k.getKey().equals(key)) pressed.add(k);
    }

    @Override public void scroll(double by) { if (ready()) mine.player.getInventory().swapPaint(by); }

    // ------------------------------------------------------------------ 見る側へ

    /** 参加が済み、足元の塊が届いた。 */
    boolean ready() { return mine.player != null && mine.level.hasChunkAt(mine.player.blockPosition()); }

    /** 入れない・出された理由（無ければ null）。 */
    @Nullable
    String why() { return why; }

    /** 届く塊の数。 */
    int radius() { return Math.min(mc.options.getEffectiveRenderDistance(), ClientParts.chunks(link)); }

    LocalPlayer player() { return mine.player; }

    @Nullable HitResult hit() { return mine.hit; }

    /** ここまでに、描画のスレッドで中のワールドの処理に使った時間（ns）。 */
    long nanos() { return nanos; }

    @Override public ClientLevel world() { return mine.level; }

    @Override public AbstractClientPlayer self() { return mine.player; }

    @Override public Camera camera() { return eye; }

    InnerSounds sounds() { return sounds; }

    /** 今あるパーティクルの数（試し）。 */
    int particles() { return ClientParts.particles((ParticleEngine) mine.particles).values().stream().mapToInt(java.util.Collection::size).sum(); }

    @Override public float waterVision() { return mine.player.getWaterVision(); }

    @Override public NativeImage light() { return ClientParts.pixels(light); }

    @Override public boolean gone() { return closed || why != null; }

    @Override
    public void close() {
        if (closed) return;
        if (outer.getConnection().isConnected() && outer.hasChannel(Tunnel.Ask.TYPE)) outer.send(new Tunnel.Ask(false, Optional.empty(), Tunnel.Pick.USUAL));
        if (mine.level != null) inside(() -> NeoForge.EVENT_BUS.post(new LevelEvent.Unload(mc.level)));
        closed = true;
        sounds.hush();
        Quiet.world(drawn = null);
        wire.disconnect(Component.empty());
        link.close();
        mc.getTextureManager().release(ClientParts.location(light));
        light.close();
        mine = new Held();
        if (now == this) now = null;
    }

    // ------------------------------------------------------------------ 外へ出さない

    @SubscribeEvent
    static void onScreen(ScreenEvent.Init.Post e) { if (inside) now.gui.opened(e); }

    @SubscribeEvent
    static void onToast(ToastAddEvent e) {
        if (!inside) return;
        e.setCanceled(true);
        drop("お知らせ");
    }
}
