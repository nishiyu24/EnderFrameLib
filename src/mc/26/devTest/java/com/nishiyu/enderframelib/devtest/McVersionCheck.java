package com.nishiyu.enderframelib.devtest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.api.client.ScreenSupport;
import com.nishiyu.enderframelib.client.ClientWebManager;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * ほかの版の Minecraft で頁が映り、押せて打てるかの確認: {@code gradlew -Pmc=<版> runMcworldClient -PefJvm=mc.check=1}。世界を作り、
 * 画面のブロック・ホログラム・HUD・開いた画面を {@code screenshots/} へ撮って、自分で閉じる。
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class McVersionCheck {
    private static final boolean ASKED = System.getProperty("mc.check") != null;
    private static final boolean KEYS = "keys".equals(System.getProperty("mc.check"));
    private static final String PAGE = "enderframelib:mc_version_check";
    /** 最初の画面が開くときに入る（このクラスは Minecraft より先に読まれる）。 */
    private static Minecraft mc;
    private static final AtomicLong FRAMES = new AtomicLong();
    private static boolean started;

    private McVersionCheck() {}

    @SubscribeEvent
    static void onScreen(ScreenEvent.Opening event) {
        if (!ASKED || started || !(event.getNewScreen() instanceof TitleScreen || event.getNewScreen() instanceof AccessibilityOnboardingScreen)) return;
        started = true;
        mc = Minecraft.getInstance();
        Thread t = new Thread(McVersionCheck::run, "mc-check");
        t.setDaemon(true);
        t.start();
    }

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Post event) { FRAMES.incrementAndGet(); }

    private static void run() {
        try {
            openWorld();
            if (!KEYS) showEverywhere();
            command("ef hud clear @a");
            mc.execute(() -> mc.player.connection.sendCommand("ef open " + PAGE));
            say(until(() -> mc.screen instanceof EnderScreen, 10_000), "ef open で画面が開く: %s", mc.screen);
            sleep(2000);
            shot("open");
            if (mc.screen instanceof EnderScreen page) typeInThePage(page.support());
        } catch (Throwable e) {
            EnderFrameLib.LOGGER.error("[mc-check] 止まった", e);
        }
        EnderFrameLib.LOGGER.info("[mc-check] 終わり");
        mc.execute(mc::stop);
    }

    /** HUD・ホログラム・画面のブロックと、その前後の関係。 */
    private static void showEverywhere() throws InterruptedException {
        shot("plain");
        step("hud", "ef hud set @a enderframelib:hud_test");
        step("hud_off", "ef hud clear @a");
        step("hologram", "ef hologram spawn check_floating -2.5 -58.5 7.0 " + PAGE + " 3 2 north true 384 256");
        step("hologram_off", "ef hologram remove check_floating");
        step("screen", "ef screen place 3 -60 7 north 3 2 " + PAGE + " 384 256 check_wall");
        step("world", "ef hologram spawn check_floating -2.5 -58.5 7.0 " + PAGE + " 3 2 north true 384 256",
                "setblock 1 -60 5 minecraft:gold_block", "setblock -2 -60 5 minecraft:light_blue_stained_glass", "ef hud set @a enderframelib:hud_test");
    }

    /**
     * 頁の欄を選んで打つ。文字と変換の途中は Minecraft が画面へ渡すのと同じ口から入れ、キーボードの文字を届けるかは Minecraft の側の印で見る。
     * {@code -PefJvm=mc.check=keys} なら、欄を選んだまま 20 秒待ち、本物のキーボードで打った結果を記録する。
     */
    private static void typeInThePage(ScreenSupport page) throws InterruptedException {
        press(page, 24, 118);
        say(!takesKeys(), "欄を選ぶ前は、文字を頼まない");
        press(page, 100, 165);
        frames(10);
        say(takesKeys(), "欄を選ぶと、Minecraft が文字を届ける");
        if (KEYS) {
            for (int i = 0; i < 20; i++) {
                EnderFrameLib.LOGGER.info("[mc-check] 打って下さい: 欄は「{}」 変換の途中は「{}」", page.inputValue("text"), composition(page));
                sleep(1000);
            }
            shot("keys");
            return;
        }
        type("abcあ");
        compose("にほんご");
        shot("composing");
        say("にほんご".equals(composition(page)), "変換の途中の文字が欄に出る: %s", composition(page));
        compose(null);
        type("日本語");
        frames(20);
        say("abcあ日本語".equals(page.inputValue("text")), "確定した文字だけが残る: %s", page.inputValue("text"));
        shot("typed");
        press(page, 300, 230);
        frames(10);
        say(!takesKeys(), "欄の外を押すと、文字を頼むのをやめる");
    }

    /** Minecraft が、キーボードの文字を画面へ届けるか（26.1.2・26.2 では、日本語の入力を許すか）。 */
    private static boolean takesKeys() {
        try {
            var on = com.mojang.blaze3d.platform.TextInputManager.class.getDeclaredField("textInputEnabled");
            on.setAccessible(true);
            return on.getBoolean(mc.textInputManager());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void type(String text) {
        mc.submit(() -> text.codePoints().forEach(c -> mc.screen.charTyped(new CharacterEvent(c)))).join();
        frames(10);
    }

    /** 変換の途中の文字（null なら、変換が終わった）。 */
    private static void compose(String text) {
        mc.submit(() -> KeyboardHandler.submitPreeditEvent(mc.screen, text == null ? null : new PreeditEvent(text, text.length(), List.of(text), 0))).join();
        frames(20);
    }

    private static String composition(ScreenSupport page) {
        return ClientWebManager.getSession(page.sessionId()).view().input().edit().map(e -> e.composition()).orElse("");
    }

    private static void step(String name, String... lines) throws InterruptedException {
        command(lines);
        sleep(1500);
        shot(name);
    }

    /** 頁の (x, y) を左クリックする。 */
    private static void press(ScreenSupport page, int x, int y) {
        mc.submit(() -> {
            var at = page.toScreenRect(x, y, 1, 1);
            var event = new MouseButtonEvent(at.getX(), at.getY(), new MouseButtonInfo(mouseLeft(), 0));
            mc.screen.mouseClicked(event, false);
            mc.screen.mouseReleased(event);
        }).join();
        frames(5);
    }

    /** 左のボタンの番号（GLFW は 0、SDL は 1）。 */
    private static int mouseLeft() { return com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT; }

    private static void openWorld() {
        mc.submit(() -> {
            var o = mc.options;
            o.onboardAccessibility = false;
            o.pauseOnLostFocus = false;
            o.renderDistance().set(6);
            o.framerateLimit().set(60);
            o.tutorialStep = TutorialSteps.NONE;
            o.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0);
            mc.getWindow().setWindowed(1280, 720);
        }).join();
        mc.execute(() -> mc.createWorldOpenFlows().createFreshLevel("check-" + System.currentTimeMillis(),
                new LevelSettings("check", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT),
                new WorldOptions(1, false, false), r -> r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen));
        if (!until(() -> mc.level != null && mc.player != null && mc.screen == null && mc.getOverlay() == null, 45_000)) throw new IllegalStateException("世界が開かない: " + mc.screen);
        command("gamerule send_command_feedback false", "time set 6000", "weather clear", "tp @a 0.5 -60 0.5 0 0");
        frames(60);
    }

    private static void command(String... lines) {
        MinecraftServer server = mc.getSingleplayerServer();
        server.submit(() -> Arrays.asList(lines).forEach(l -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), l))).join();
    }

    private static void shot(String name) throws InterruptedException {
        CountDownLatch done = new CountDownLatch(1);
        mc.execute(() -> Screenshot.grab(mc.gameDirectory, "mc_check_" + name + ".png", mc.getMainRenderTarget(), 1, m -> done.countDown()));
        done.await(20, java.util.concurrent.TimeUnit.SECONDS);
        EnderFrameLib.LOGGER.info("[mc-check] 撮った {}", Path.of("screenshots", "mc_check_" + name + ".png").toAbsolutePath());
    }

    private static void say(boolean good, String what, Object... args) {
        EnderFrameLib.LOGGER.info("[mc-check] {} {}", good ? "合" : "否", String.format(what, args));
    }

    private static void frames(int n) {
        long to = FRAMES.get() + n;
        until(() -> FRAMES.get() >= to, 60_000);
    }

    private static boolean until(BooleanSupplier done, long ms) {
        for (long end = System.currentTimeMillis() + ms; !done.getAsBoolean(); sleep(20)) if (System.currentTimeMillis() > end) return false;
        return true;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
