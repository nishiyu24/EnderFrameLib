package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.SortedSet;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EnderDragonRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.client.gui.GuiLayerManager;
import org.joml.Vector3f;

/** クライアントの側で触る、Minecraft の非公開の所の全て。正式に出すときは、ここを access transformer に替える。 */
final class ClientParts {
    /** 外のワールドの物と入れ替える欄。 */
    static final Field RENDERER = of(Minecraft.class, "levelRenderer"), PARTICLES = of(Minecraft.class, "particleEngine"), MISS = of(Minecraft.class, "missTime"),
            USE_DELAY = of(Minecraft.class, "rightClickDelay"), DOWN = of(KeyMapping.class, "isDown"),
            CLICKS = of(KeyMapping.class, "clickCount"), BUFFERS = of(Minecraft.class, "renderBuffers"), SOUNDS = of(Minecraft.class, "soundManager"),
            MUSIC = of(Minecraft.class, "musicManager"), CAMERA = of(GameRenderer.class, "mainCamera"), HANDS = of(GameRenderer.class, "itemInHandRenderer");
    /** HUD・文字・マウス・チャットの受け手（中のワールドは自分の物を持つ）と、不死のトーテムの動き。 */
    static final Field GUI = of(Minecraft.class, "gui"), FONT = of(Minecraft.class, "font"), MOUSE = of(Minecraft.class, "mouseHandler"), CHAT = of(Minecraft.class, "chatListener"),
            TOTEM = of(GameRenderer.class, "itemActivationItem"), TOTEM_TICKS = of(GameRenderer.class, "itemActivationTicks"), TOTEM_X = of(GameRenderer.class, "itemActivationOffX"),
            TOTEM_Y = of(GameRenderer.class, "itemActivationOffY");
    /** 書体の、字形の引き方。 */
    static final Field FONTS = of(Font.class, "fonts"), FISHY = of(Font.class, "filterFishyGlyphs");
    private static final Field LAYER_MANAGER = of(Gui.class, "layerManager"), LAYERS = of(GuiLayerManager.class, "layers");
    /** 奥行きを比べているか（{@code RenderSystem} が覚えている状態。GL には聞かない）。 */
    private static final Object DEPTH_MODE = depthMode();
    private static final Field ENABLED = of(DEPTH_MODE.getClass(), "enabled");
    /** 直接描く処理が頂点を書く口。 */
    static final Field TESSELATOR = of(Tesselator.class, "instance");
    /** エンティティのいるワールド。 */
    static final Field WHERE = of(Entity.class, "level");
    /** {@code EntityRenderDispatcher} のワールド（外のワールドの描画と共有する）。 */
    static final Field DISPATCHER_LEVEL = of(EntityRenderDispatcher.class, "level");
    /** 中のワールドの {@code LevelRenderer} のワールドと、{@code ParticleEngine} の作り手の表。 */
    static final Field RENDERER_LEVEL = of(LevelRenderer.class, "level"), PROVIDERS = of(ParticleEngine.class, "providers");
    private static final Field CRACKS = of(LevelRenderer.class, "destructionProgress"), PARTICLE_LISTS = of(ParticleEngine.class, "particles"),
            LIGHTS = of(RenderSystem.class, "shaderLightDirections"), TEXTURES = of(TextureManager.class, "byPath");
    private static final Field LEVEL = of(ClientPacketListener.class, "level"), DATA = of(ClientPacketListener.class, "levelData"), LEVELS = of(ClientPacketListener.class, "levels"),
            CHUNKS = of(ClientPacketListener.class, "serverChunkRadius"), SIMULATED = of(ClientPacketListener.class, "serverSimulationDistance"),
            LIGHT = of(LightTexture.class, "lightPixels"), LIGHT_AT = of(LightTexture.class, "lightTextureLocation");
    private static final Method KEYS = method(Minecraft.class, "handleKeybinds"), FOV = method(GameRenderer.class, "getFov", Camera.class, float.class, boolean.class),
            HURT = method(GameRenderer.class, "bobHurt", PoseStack.class, float.class), WALK = method(GameRenderer.class, "bobView", PoseStack.class, float.class),
            OUTLINED = method(GameRenderer.class, "shouldRenderBlockOutline"), OUTLINE = method(LevelRenderer.class, "renderHitOutline", PoseStack.class, VertexConsumer.class,
            Entity.class, double.class, double.class, double.class, BlockPos.class, BlockState.class),
            WEATHER = method(LevelRenderer.class, "renderSnowAndRain", LightTexture.class, float.class, double.class, double.class, double.class), BORDER = method(LevelRenderer.class, "renderWorldBorder", Camera.class),
            TOTEM_DRAW = method(GameRenderer.class, "renderItemActivationAnimation", GuiGraphics.class, float.class);

    private static final Field RENDERERS = of(EntityRenderDispatcher.class, "renderers"), DRAGON_MODEL = of(EnderDragonRenderer.class, "model"), DRAGON = of(EnderDragonRenderer.DragonModel.class, "entity");
    /** 読み込みの画面の、閉じてよいかの聞き先。 */
    static final Field RECEIVED = of(ReceivingLevelScreen.class, "levelReceived");

    private ClientParts() {}

    /** 竜の模型は、最後に描いた竜を覚えている（そのワールドごとメモリに残る）。次に描くときに入れ直されるので、放してよい。 */
    static void forgetDragon(Minecraft mc) {
        if (ClientParts.<Map<?, ?>>get(RENDERERS, mc.getEntityRenderDispatcher()).get(EntityType.ENDER_DRAGON) instanceof EnderDragonRenderer r) set(DRAGON, get(DRAGON_MODEL, r), null);
    }

    static Field of(Class<?> in, String name) { return ObfuscationReflectionHelper.findField(in, name); }

    private static Method method(Class<?> in, String name, Class<?>... of) { return ObfuscationReflectionHelper.findMethod(in, name, of); }

    @SuppressWarnings("unchecked")
    private static <T> T call(Method m, Object of, Object... with) {
        try {
            return (T) m.invoke(of, with);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        }
    }

    @SuppressWarnings("unchecked")
    static <T> T get(Field f, Object of) {
        try {
            return (T) f.get(of);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    static void set(Field f, Object of, Object value) {
        try {
            f.set(of, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code handleLogin} が決める欄（親の他の処理が読む）。 */
    static void login(ClientPacketListener to, Set<ResourceKey<Level>> levels, int chunks, int simulated) {
        set(LEVELS, to, levels);
        set(CHUNKS, to, chunks);
        set(SIMULATED, to, simulated);
    }

    /** 受け手の、今のワールド。 */
    static void level(ClientPacketListener to, ClientLevel level, ClientLevel.ClientLevelData data) {
        set(LEVEL, to, level);
        set(DATA, to, data);
    }

    /** サーバーが送る塊の半径。 */
    static void chunks(ClientPacketListener to, int radius) { set(CHUNKS, to, radius); }

    static int chunks(ClientPacketListener of) { return get(CHUNKS, of); }

    /** 溜まった「押した」と押し続けているキーから、攻撃・設置・枠の選択などをする（Minecraft 自身の処理）。 */
    static void keys(Minecraft mc) { call(KEYS, mc); }

    /** 手を描く画角（度）。 */
    static double fov(GameRenderer r, Camera eye, float partial) { return call(FOV, r, eye, partial, false); }

    /** 傷ついたときの傾きと、歩くときの揺れ（{@code Minecraft#getCameraEntity} の分）。 */
    static void sway(GameRenderer r, PoseStack pose, float partial, boolean walking) {
        call(HURT, r, pose, partial);
        if (walking) call(WALK, r, pose, partial);
    }

    /** 見ているブロックに枠線を描くか（遊び方と、持っている物による）。 */
    static boolean outlined(GameRenderer r) { return call(OUTLINED, r); }

    static void outline(LevelRenderer r, PoseStack pose, VertexConsumer to, Entity eye, Vec3 at, BlockPos p, BlockState state) { call(OUTLINE, r, pose, to, eye, at.x, at.y, at.z, p, state); }

    static void weather(LevelRenderer r, LightTexture light, float partial, Vec3 at) { call(WEATHER, r, light, partial, at.x, at.y, at.z); }

    static void border(LevelRenderer r, Camera eye) { call(BORDER, r, eye); }

    private static Object depthMode() {
        Object depth = get(of(GlStateManager.class, "DEPTH"), null);
        return get(of(depth.getClass(), "mode"), depth);
    }

    static boolean depthTested() { return get(ENABLED, DEPTH_MODE); }

    /** HUD の層（下から）。 */
    static List<GuiLayerManager.NamedLayer> layers(Gui of) { return get(LAYERS, get(LAYER_MANAGER, of)); }

    /** 不死のトーテムが働いたときの、画面いっぱいの動き。 */
    static void totem(GameRenderer r, GuiGraphics to, float partial) { call(TOTEM_DRAW, r, to, partial); }

    /** ひびの入ったブロックの表。 */
    static Long2ObjectMap<SortedSet<BlockDestructionProgress>> cracks(LevelRenderer r) { return get(CRACKS, r); }

    static Map<ParticleRenderType, Queue<Particle>> particles(ParticleEngine of) { return get(PARTICLE_LISTS, of); }

    /** 名前の付いた絵の表（試しの記録用）。 */
    static Map<ResourceLocation, AbstractTexture> textures(TextureManager of) { return get(TEXTURES, of); }

    /** 面の向きの陰の、2 つの光の向き（{@code RenderSystem} が持つ配列そのもの）。 */
    static Vector3f[] lights() { return get(LIGHTS, null); }

    static NativeImage pixels(LightTexture t) { return get(LIGHT, t); }

    static ResourceLocation location(LightTexture t) { return get(LIGHT_AT, t); }
}
