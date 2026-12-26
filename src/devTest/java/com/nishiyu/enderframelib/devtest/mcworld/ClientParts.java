package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.fml.util.ObfuscationReflectionHelper;

/** クライアントの側で触る、Minecraft の非公開の所の全て。正式に出すときは、ここを access transformer に替える。 */
final class ClientParts {
    /** 外の世界の物と入れ替える欄。 */
    static final Field RENDERER = of(Minecraft.class, "levelRenderer"), PARTICLES = of(Minecraft.class, "particleEngine"), MISS = of(Minecraft.class, "missTime"),
            USE_DELAY = of(Minecraft.class, "rightClickDelay"), GRABBED = of(MouseHandler.class, "mouseGrabbed"), DOWN = of(KeyMapping.class, "isDown"),
            CLICKS = of(KeyMapping.class, "clickCount");
    private static final Field LEVEL = of(ClientPacketListener.class, "level"), DATA = of(ClientPacketListener.class, "levelData"), LEVELS = of(ClientPacketListener.class, "levels"),
            CHUNKS = of(ClientPacketListener.class, "serverChunkRadius"), SIMULATED = of(ClientPacketListener.class, "serverSimulationDistance"),
            LIGHT = of(LightTexture.class, "lightPixels"), LIGHT_AT = of(LightTexture.class, "lightTextureLocation");
    private static final Method KEYS = ObfuscationReflectionHelper.findMethod(Minecraft.class, "handleKeybinds");

    private ClientParts() {}

    private static Field of(Class<?> in, String name) { return ObfuscationReflectionHelper.findField(in, name); }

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
    static void keys(Minecraft mc) {
        try {
            KEYS.invoke(mc);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        } catch (InvocationTargetException e) {
            throw e.getCause() instanceof RuntimeException r ? r : new IllegalStateException(e.getCause());
        }
    }

    static NativeImage pixels(LightTexture t) { return get(LIGHT, t); }

    static ResourceLocation location(LightTexture t) { return get(LIGHT_AT, t); }
}
