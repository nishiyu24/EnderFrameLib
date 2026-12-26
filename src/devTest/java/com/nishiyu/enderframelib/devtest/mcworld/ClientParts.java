package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.SortedSet;
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.BlockDestructionProgress;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import org.joml.Vector3f;

/** クライアントの側で触る、Minecraft の非公開の所の全て。正式に出すときは、ここを access transformer に替える。 */
final class ClientParts {
    /** 外の世界の物と入れ替える欄。 */
    static final Field RENDERER = of(Minecraft.class, "levelRenderer"), PARTICLES = of(Minecraft.class, "particleEngine"), MISS = of(Minecraft.class, "missTime"),
            USE_DELAY = of(Minecraft.class, "rightClickDelay"), GRABBED = of(MouseHandler.class, "mouseGrabbed"), DOWN = of(KeyMapping.class, "isDown"),
            CLICKS = of(KeyMapping.class, "clickCount"), BUFFERS = of(Minecraft.class, "renderBuffers"), SOUNDS = of(Minecraft.class, "soundManager"),
            CAMERA = of(GameRenderer.class, "mainCamera"), HANDS = of(GameRenderer.class, "itemInHandRenderer");
    /** 直接描く処理が頂点を書く口。 */
    static final Field TESSELATOR = of(Tesselator.class, "instance");
    /** {@code EntityRenderDispatcher} の世界（外の世界の描画と共有する）。 */
    static final Field DISPATCHER_LEVEL = of(EntityRenderDispatcher.class, "level");
    /** 中の世界の {@code LevelRenderer} の世界と、{@code ParticleEngine} の作り手の表。 */
    static final Field RENDERER_LEVEL = of(LevelRenderer.class, "level"), PROVIDERS = of(ParticleEngine.class, "providers");
    private static final Field CRACKS = of(LevelRenderer.class, "destructionProgress"), PARTICLE_LISTS = of(ParticleEngine.class, "particles"),
            LIGHTS = of(RenderSystem.class, "shaderLightDirections");
    private static final Field LEVEL = of(ClientPacketListener.class, "level"), DATA = of(ClientPacketListener.class, "levelData"), LEVELS = of(ClientPacketListener.class, "levels"),
            CHUNKS = of(ClientPacketListener.class, "serverChunkRadius"), SIMULATED = of(ClientPacketListener.class, "serverSimulationDistance"),
            LIGHT = of(LightTexture.class, "lightPixels"), LIGHT_AT = of(LightTexture.class, "lightTextureLocation");
    private static final Method KEYS = method(Minecraft.class, "handleKeybinds"), FOV = method(GameRenderer.class, "getFov", Camera.class, float.class, boolean.class),
            HURT = method(GameRenderer.class, "bobHurt", PoseStack.class, float.class), WALK = method(GameRenderer.class, "bobView", PoseStack.class, float.class),
            OUTLINED = method(GameRenderer.class, "shouldRenderBlockOutline"), OUTLINE = method(LevelRenderer.class, "renderHitOutline", PoseStack.class, VertexConsumer.class,
            Entity.class, double.class, double.class, double.class, BlockPos.class, BlockState.class),
            WEATHER = method(LevelRenderer.class, "renderSnowAndRain", LightTexture.class, float.class, double.class, double.class, double.class), BORDER = method(LevelRenderer.class, "renderWorldBorder", Camera.class);

    private ClientParts() {}

    private static Field of(Class<?> in, String name) { return ObfuscationReflectionHelper.findField(in, name); }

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
    static void login(ClientPacketListener to, ClientLevel level, ClientLevel.ClientLevelData data, Set<ResourceKey<Level>> levels, int chunks, int simulated) {
        set(LEVEL, to, level);
        set(DATA, to, data);
        set(LEVELS, to, levels);
        set(CHUNKS, to, chunks);
        set(SIMULATED, to, simulated);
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

    /** ひびの入ったブロックの表。 */
    static Long2ObjectMap<SortedSet<BlockDestructionProgress>> cracks(LevelRenderer r) { return get(CRACKS, r); }

    static Map<ParticleRenderType, Queue<Particle>> particles(ParticleEngine of) { return get(PARTICLE_LISTS, of); }

    /** 面の向きの陰の、2 つの光の向き（{@code RenderSystem} が持つ配列そのもの）。 */
    static Vector3f[] lights() { return get(LIGHTS, null); }

    static NativeImage pixels(LightTexture t) { return get(LIGHT, t); }

    static ResourceLocation location(LightTexture t) { return get(LIGHT_AT, t); }
}
