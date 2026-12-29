package com.nishiyu.enderframelib.devtest.compat;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.server.MinecraftServer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/** 1.21.1 の {@code CompatCheck}（{@code src/devTest}）のうち、共通の台本が使う道具。台本のスレッドから、Minecraft に触る所だけを渡す。 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class CompatCheck {
    private static final AtomicLong FRAMES = new AtomicLong();

    private CompatCheck() {}

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Post event) { FRAMES.incrementAndGet(); }

    /** 世界の画面への入力。 */
    public static void input() { InputCheck.run(); }

    /** 品物の枠のある画面。 */
    public static void container() { ContainerCheck.run(); }

    public static <T> T on(Callable<T> task) {
        return Minecraft.getInstance().submit(() -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).join();
    }

    public static void doing(Runnable task) { Minecraft.getInstance().submit(task).join(); }

    public static void command(String... lines) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        server.submit(() -> Arrays.asList(lines).forEach(l -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), l))).join();
    }

    public static void say(boolean good, String what, Object... args) {
        EnderFrameLib.LOGGER.info("[mc-check] {} {}", good ? "合" : "否", String.format(Locale.ROOT, what, args));
    }

    public static void frames(int n) {
        long to = FRAMES.get() + n;
        until(() -> FRAMES.get() >= to, 60_000);
    }

    public static boolean until(BooleanSupplier done, long ms) {
        for (long end = System.currentTimeMillis() + ms; !done.getAsBoolean(); sleep(20)) if (System.currentTimeMillis() > end) return false;
        return true;
    }

    public static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    /** {@code screenshots/mc_check_<名前>.png} へ撮る。 */
    public static void shot(String name) {
        Minecraft mc = Minecraft.getInstance();
        CountDownLatch done = new CountDownLatch(1);
        mc.execute(() -> Screenshot.grab(mc.gameDirectory, "mc_check_" + name + ".png", mc.getMainRenderTarget(), 1, m -> done.countDown()));
        try {
            done.await(20, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
        EnderFrameLib.LOGGER.info("[mc-check] 撮った {}", Path.of("screenshots", "mc_check_" + name + ".png").toAbsolutePath());
    }
}
