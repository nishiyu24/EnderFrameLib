package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPreset;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.resources.ResourceKey;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 実機の確認（{@code -Dmcworld.check=shots+live+hand+perf+models+inner+monitor+shelf+lag}。gradlew runMcworldClient）: 試すワールドを作り、本物の画面とコピーの画面を同じ視点で
 * 撮り（shots）、変化への追い付き・歩く速さ・後片付けを見て（live）、命令とキーで開け閉めし（hand）、時間を測り（perf）、模型の欠けを数え（models）、
 * 中のワールドで遊んで（inner。{@link InnerCheck}）、モニターで遊んで（monitor。{@link MonitorCheck}）、ほかのワールドをコピーで開き（shelf。{@link ShelfCheck}）、変わったブロックが絵に出るまでを測り（lag。{@link LagCheck}）、
 * ゲームを閉じる。結果は起動先の {@code mcworld/} に置く。スクリプトは自分のスレッドで進み、Minecraft に触る所だけを
 * Minecraft のスレッドへ渡す。
 */
@EventBusSubscriber(modid = McWorld.OWNER, value = Dist.CLIENT)
final class McWorldCheck {
    private static final String ASKED = System.getProperty("mcworld.check", ""), ONLY = System.getProperty("mcworld.only", ""), PLACE = System.getProperty("mcworld.place", "forest");
    private static final long SEED = Long.getLong("mcworld.seed", 20240613L);
    private static final int RADIUS = Integer.getInteger("mcworld.radius", 12), ROUNDS = Integer.getInteger("mcworld.rounds", 3), HZ = Integer.getInteger("mcworld.hz", 144);
    /** 段の長さの倍率（1 = 手早い確かめ、2 = 報告に使う計測）。 */
    private static final int LONG = Integer.getInteger("mcworld.long", 1);
    /** 窓のまま確かめる（既定は、本物の画面と同じ大きさに広げる）。 */
    static final boolean WINDOWED = Boolean.getBoolean("mcworld.window");
    private static final Path OUT = Path.of("mcworld");

    private static final Minecraft MC = Minecraft.getInstance();
    private static final AtomicLong FRAMES = new AtomicLong();
    private static boolean started;
    /** 今測っている段（無ければ null）と、前のフレームまでの時間。 */
    @Nullable
    static volatile Times measuring;
    /** 描き直しと数える時間（ns）。変わっていないページも「描くか」を確かめるので、0 より大きいだけでは見分けられない（確かめるだけなら数 µs）。 */
    private static final long PAINTED = 150_000;
    /** 1 つ前のフレームの、こちらの仕事・フレームの長さ（ns）・ページを描き直したか。 */
    private record Frame(long host, long frame, boolean painted) { }
    @Nullable
    private static Frame before;
    private static long lastUi, lastHost, lastFrame, lastPaint;

    private McWorldCheck() {}

    @SubscribeEvent
    static void onScreen(ScreenEvent.Opening event) {
        if (ASKED.isEmpty() || started || !(event.getNewScreen() instanceof TitleScreen || event.getNewScreen() instanceof AccessibilityOnboardingScreen)) return;
        started = true;
        Thread t = new Thread(McWorldCheck::run, "mcworld-check");
        t.setDaemon(true);
        t.start();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void onFrame(RenderFrameEvent.Pre event) {
        if (ASKED.isEmpty()) return;
        FRAMES.incrementAndGet();
        Times t = measuring;
        long now = System.nanoTime(), ui = McWorldScreen.uiNanos(), paint = McWorldScreen.paintNanos();
        long host = MC.screen instanceof McWorldScreen s ? s.hostNanos() : MonitorView.now() != null ? MonitorView.now().play.hostNanos() : 0;
        // 前のフレームの UI の時間は、この後（フレームの初めの受け渡し）で足される。ほかの値は 1 つ取っておき、同じフレームの物どうしを組にする
        if (t != null && before != null) t.add(ui - lastUi, before.host, before.frame, before.painted);
        before = t != null && lastFrame != 0 && host >= lastHost ? new Frame(host - lastHost, now - lastFrame, paint - lastPaint > PAINTED) : null;
        lastFrame = t == null ? 0 : now;
        lastUi = ui;
        lastHost = host;
        lastPaint = paint;
    }

    // ------------------------------------------------------------------ スクリプトのツール

    static <T> T on(Callable<T> task) {
        return MC.submit(() -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).join();
    }

    static void doing(Runnable task) { MC.submit(task).join(); }

    static void frames(int n) { until(new BooleanSupplier() {
        private final long to = FRAMES.get() + n;
        @Override public boolean getAsBoolean() { return FRAMES.get() >= to; }
    }, 60_000, "フレーム"); }

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean until(BooleanSupplier done, long ms, String what) {
        long end = System.currentTimeMillis() + ms;
        while (!done.getAsBoolean()) {
            if (System.currentTimeMillis() > end) {
                McWorld.LOG.warn("[check] {} を待ちきれない", what);
                return false;
            }
            sleep(5);
        }
        return true;
    }

    static void command(String... lines) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.submit(() -> { for (String l : lines) server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), l); }).join();
    }

    // ------------------------------------------------------------------ スクリプト

    private static void run() {
        try {
            until(() -> MC.getOverlay() == null, 120_000, "読み込み");
            doing(McWorldCheck::settings);
            frames(5);
            Files.createDirectories(OUT);
            if (ASKED.contains("shots") || ASKED.contains("live") || ASKED.contains("hand") || ASKED.contains("perf") || ASKED.contains("things") || ASKED.contains("window")) world("mcworld-check", WorldPresets.NORMAL);
            if (ASKED.contains("shots")) shots();
            if (ASKED.contains("window")) window();
            if (ASKED.contains("things")) ThingsCheck.run();
            if (ASKED.contains("live")) live();
            if (ASKED.contains("hand")) hand();
            if (ASKED.contains("perf")) perf();
            if (ASKED.contains("inner")) InnerCheck.run();
            if (ASKED.contains("monitor")) MonitorCheck.run();
            if (ASKED.contains("shelf")) ShelfCheck.run();
            if (ASKED.contains("lag")) LagCheck.run();
            if (ASKED.contains("duo")) MonitorCheck.duo(System.getProperty("mcworld.join", "127.0.0.1:25599"));
            if (ASKED.contains("remote")) InnerCheck.remote(System.getProperty("mcworld.join", "127.0.0.1:25599"));
            if (ASKED.contains("models")) {
                leave();
                world("mcworld-blocks", WorldPresets.DEBUG);
                models();
                blocks();
            }
            McWorld.LOG.info("[check] 終わり");
        } catch (Throwable e) {
            McWorld.LOG.error("[check] 止まった", e);
        }
        if (!ASKED.contains("stay")) MC.execute(MC::stop);
    }

    static void settings() {
        var o = MC.options;
        o.ambientOcclusion().set(true);
        o.graphicsMode().set(GraphicsStatus.FANCY);
        o.cloudStatus().set(CloudStatus.FANCY);
        o.renderDistance().set(RADIUS);
        o.simulationDistance().set(5);
        o.gamma().set(0.5);
        o.enableVsync().set(false);
        o.framerateLimit().set(HZ);
        o.pauseOnLostFocus = false;
        o.bobView().set(true);
        o.glintSpeed().set(0.5);
        o.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        o.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0);
        MC.getWindow().setFramerateLimit(HZ);
        MC.getWindow().setWindowed(1280, 720);
        McWorldScreen.measure();
    }

    static void world(String name, ResourceKey<WorldPreset> kind) {
        boolean there = Files.isDirectory(Path.of("saves", name));
        MC.execute(() -> {
            if (there) {
                MC.createWorldOpenFlows().openWorld(name, () -> McWorld.LOG.error("[check] ワールド {} が開けない", name));
            } else {
                GameRules rules = new GameRules();
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DOFIRETICK).set(false, null);
                rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
                rules.getRule(GameRules.RULE_ANNOUNCE_ADVANCEMENTS).set(false, null);
                var settings = new LevelSettings(name, GameType.SPECTATOR, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);
                MC.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(SEED, true, false),
                        r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(kind).value().createWorldDimensions(), MC.screen);
            }
        });
        until(() -> MC.level != null && MC.player != null && MC.screen == null && MC.getOverlay() == null, 180_000, "ワールド");
        frames(60);
    }

    static void leave() {
        doing(() -> {
            if (MC.level == null) return;
            MC.level.disconnect();
            MC.disconnect(new TitleScreen());
        });
        until(() -> MC.level == null, 60_000, "ワールドを出る");
        frames(20);
    }

    /** 本物のワールドの塊と形が落ち着くまで待つ。 */
    static void settled() {
        long[] calm = {System.currentTimeMillis()};
        int[] last = {-1};
        until(() -> {
            int now = on(() -> MC.level.getChunkSource().getLoadedChunksCount() * 2 + (MC.levelRenderer.hasRenderedAllSections() ? 1 : 0));
            if (now != last[0] || (now & 1) == 0) {
                last[0] = now;
                calm[0] = System.currentTimeMillis();
            }
            sleep(50);
            return System.currentTimeMillis() - calm[0] > 2500;
        }, 180_000, "本物のワールド");
    }

    // ------------------------------------------------------------------ 並べて撮る

    /** 撮る所。{@code at} は {@code tp} の引数（座標と向き）を作る。 */
    private record Spot(String name, String dimension, long time, Callable<String> at) { }

    static String near(String biome, int above, float yaw, float pitch) {
        MinecraftServer server = MC.getSingleplayerServer();
        return server.submit(() -> {
            ServerLevel level = server.overworld();
            var id = net.minecraft.resources.ResourceLocation.withDefaultNamespace(biome);
            var found = level.findClosestBiome3d(b -> b.is(id), BlockPos.ZERO.atY(80), 6400, 32, 64);
            BlockPos p = found == null ? BlockPos.ZERO : found.getFirst();
            level.getChunk(p.getX() >> 4, p.getZ() >> 4);
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ());
            return String.format(Locale.ROOT, "%d.5 %d %d.5 %s %s", p.getX(), y + above, p.getZ(), yaw, pitch);
        }).join();
    }

    private static List<Spot> spots() {
        String over = "minecraft:overworld";
        List<Spot> s = new ArrayList<>();
        s.add(new Spot("plains-noon", over, 6000, () -> near("plains", 6, 40, 12)));
        s.add(new Spot("forest-morning", over, 1000, () -> near("forest", 12, -60, 20)));
        s.add(new Spot("cherry-noon", over, 6000, () -> near("cherry_grove", 10, 120, 18)));
        s.add(new Spot("swamp-noon", over, 6000, () -> near("swamp", 5, 20, 15)));
        s.add(new Spot("jungle-noon", over, 6000, () -> near("jungle", 6, 20, 20)));
        s.add(new Spot("snow-noon", over, 6000, () -> near("snowy_plains", 6, 200, 12)));
        s.add(new Spot("badlands-evening", over, 11800, () -> near("badlands", 12, 90, 14)));
        s.add(new Spot("ocean-sunset", over, 12700, () -> near("ocean", 4, 90, 4)));
        s.add(new Spot("ocean-under", over, 6000, () -> near("warm_ocean", -4, 40, 10)));
        s.add(new Spot("plains-night", over, 18000, () -> near("plains", 6, 90, -12)));
        s.add(new Spot("plains-sunrise", over, 23300, () -> near("plains", 6, -90, 0)));
        s.add(new Spot("close", over, 6000, () -> near("plains", 1, 25, 30)));
        s.add(new Spot("torches", over, 18000, () -> {
            String at = near("birch_forest", 1, 30, 20);
            String[] v = at.split(" ");
            int x = (int) Math.floor(Double.parseDouble(v[0])), y = Integer.parseInt(v[1]), z = (int) Math.floor(Double.parseDouble(v[2]));
            command("execute in minecraft:overworld run tp @a " + at);
            sleep(1500);
            command("fill " + (x - 12) + " " + (y - 2) + " " + (z - 12) + " " + (x + 12) + " " + (y - 2) + " " + (z + 12) + " minecraft:stone_bricks",
                    "fill " + (x - 12) + " " + (y - 1) + " " + (z - 12) + " " + (x + 12) + " " + (y + 8) + " " + (z + 12) + " minecraft:air",
                    "setblock " + (x - 3) + " " + (y - 1) + " " + (z + 5) + " minecraft:torch", "setblock " + (x + 2) + " " + (y - 1) + " " + (z + 8) + " minecraft:lantern",
                    "setblock " + (x - 6) + " " + (y - 1) + " " + (z + 9) + " minecraft:campfire", "setblock " + (x) + " " + (y - 1) + " " + (z + 6) + " minecraft:red_stained_glass",
                    "setblock " + (x - 1) + " " + (y - 1) + " " + (z + 7) + " minecraft:glass", "setblock " + (x - 5) + " " + (y - 1) + " " + (z + 6) + " minecraft:grass_block",
                    "setblock " + (x - 4) + " " + (y - 1) + " " + (z + 8) + " minecraft:lava", "setblock " + (x + 4) + " " + (y - 1) + " " + (z + 6) + " minecraft:glowstone");
            return at;
        }));
        s.add(new Spot("nether", "minecraft:the_nether", 6000, () -> "8.5 60 8.5 30 5"));
        s.add(new Spot("end", "minecraft:the_end", 6000, () -> "60.5 75 0.5 90 10"));
        return s;
    }

    private static void shots() throws Exception {
        for (Spot s : spots()) {
            if (!ONLY.isEmpty() && !Arrays.asList(ONLY.split("\\+")).contains(s.name)) continue;
            String at = s.at.call();
            command("time set " + s.time, "weather clear", "execute in " + s.dimension + " run tp @a " + at);
            until(() -> on(() -> MC.level != null && MC.screen == null && MC.level.dimension().location().toString().equals(s.dimension)), 60_000, "次元");
            sleep(1000);
            command("execute in " + s.dimension + " run kill @e[type=!minecraft:player]");
            doing(() -> {
                MC.options.hideGui = true;
                MC.player.getAbilities().flying = true;
                MC.player.setDeltaMovement(0, 0, 0);
            });
            settled();
            pair(s.name);
            McWorld.LOG.info("[check] 撮った: {} ({} {})", s.name, s.dimension, at);
        }
    }

    /** 今の本物のプレイヤーの視点で、本物の画面とコピーの画面を撮る。 */
    static void pair(String name) {
        shot(name + "-real");
        McWorldScreen screen = open(false);
        long t0 = System.currentTimeMillis();
        until(() -> on(() -> screen.view() != null && (screen.view().settled() || screen.view().failures() > 0)), 30_000, name + " のコピー");
        long t1 = System.currentTimeMillis();
        doing(screen::bare);
        doing(() -> screen.view().count());
        frames(20);
        shot(name + "-ours");
        if (screen == MC.screen) doing(() -> McWorld.LOG.info("[check] {}: 組み終わるまで {} ms、失敗 {}、{}、{}", name, t1 - t0, screen.view().failures(), screen.view().counts(), screen.view().things().pictures()));
        doing(() -> MC.setScreen(null));
        frames(5);
    }

    /** 窓のまま開いて、窓の大きさが正しく伝わるかを確かめ、外のワールドごと撮る。続けて、同じ視点を画面いっぱいで撮る（縮めれば窓の中と同じ絵になる）。 */
    private static void window() {
        command("time set 6000", "weather clear", "gamemode survival @a", "effect give @a minecraft:resistance infinite 5 true", "tp @a " + near(PLACE, 1, 0, 5));
        doing(() -> MC.options.hideGui = false);
        sleep(1500);
        settled();
        for (boolean whole : new boolean[] {false, true}) {
            McWorldScreen s = on(() -> {
                McWorldScreen w = new McWorldScreen(false);
                if (whole) w.full();
                w.script(Body.Keys.NONE);
                MC.setScreen(w);
                return w;
            });
            until(() -> on(() -> s.view() != null && s.view().settled()), 30_000, "窓のコピー");
            frames(20);
            Eye eye = on(() -> s.view().eye());
            boolean right = eye.pixels() == (whole ? 720 : 504) && Math.abs(eye.aspect() - 16 / 9f) < 0.01;
            McWorld.LOG.info("[check] {} 窓の大きさ{} 高さ {} 画素、縦横の比 {}", right ? "合" : "否", whole ? "（画面いっぱい）" : "", eye.pixels(), eye.aspect());
            shot(whole ? "window-full" : "window");
            doing(() -> MC.setScreen(null));
            frames(5);
        }
        command("gamemode spectator @a", "effect clear @a");
    }

    static void shot(String name) {
        doing(() -> {
            try (NativeImage img = Screenshot.takeScreenshot(MC.getMainRenderTarget())) {
                img.writeToFile(OUT.resolve(name + ".png"));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    // ------------------------------------------------------------------ 動かして確かめる

    /** 開いたままワールドを変えて追い付くか、歩く速さが本物の値か、閉じたら全て放れるか。 */
    private static void live() {
        String[] v = near("savanna", 1, 0, 25).split(" ");
        int x = (int) Math.floor(Double.parseDouble(v[0])), y = 140, z = (int) Math.floor(Double.parseDouble(v[2]));
        String floor = "fill " + (x - 20) + " " + (y - 1) + " " + (z - 20) + " " + (x + 20) + " " + (y - 1) + " " + (z + 20) + " ";
        command("time set 6000", "weather clear", "execute in minecraft:overworld run tp @a " + x + ".5 " + y + " " + z + ".5 0 25", "forceload add " + (x - 20) + " " + (z - 20) + " " + (x + 20) + " " + (z + 20));
        sleep(1500);
        command(floor + "minecraft:smooth_stone", "fill " + (x - 20) + " " + y + " " + (z + 18) + " " + (x + 20) + " " + (y + 3) + " " + (z + 18) + " minecraft:oak_planks");
        doing(() -> MC.options.hideGui = true);
        settled();
        McWorldScreen screen = open(false);
        until(() -> on(() -> screen.view() != null && screen.view().settled()), 30_000, "コピー");
        doing(screen::bare);
        command("setblock " + (x - 2) + " " + y + " " + (z + 5) + " minecraft:redstone_lamp[lit=true]", "setblock " + (x + 2) + " " + y + " " + (z + 5) + " minecraft:oak_stairs",
                "setblock " + x + " " + (y - 1) + " " + (z + 4) + " minecraft:air", "setblock " + (x + 4) + " " + y + " " + (z + 7) + " minecraft:red_wool",
                "fill " + (x - 6) + " " + (y + 4) + " " + (z + 3) + " " + (x - 1) + " " + (y + 4) + " " + (z + 9) + " minecraft:stone");
        sleep(700);
        until(() -> on(() -> screen.view().settled()), 10_000, "変化");
        frames(10);
        shot("edit-ours");
        doing(() -> MC.setScreen(null));
        frames(10);
        shot("edit-real");
        command("fill " + (x - 6) + " " + y + " " + (z + 3) + " " + (x + 6) + " " + (y + 4) + " " + (z + 9) + " minecraft:air", floor + "minecraft:smooth_stone");
        sleep(700);

        McWorldScreen walk = open(false);
        until(() -> on(() -> walk.view() != null && walk.view().settled()), 30_000, "コピー");
        doing(() -> walk.walker().getAbilities().flying = false);
        double[] at = {x + 0.5, y, z - 18};
        String speeds = String.format(Locale.ROOT, "歩く %.3f（本物 4.317） 走る %.3f（5.612） しゃがむ %.3f（1.295） ブロック/秒", speed(walk, at, new Body.Keys(true, false, false, false, false, false, false)),
                speed(walk, at, new Body.Keys(true, false, false, false, false, false, true)), speed(walk, at, new Body.Keys(true, false, false, false, false, true, false)));
        doing(() -> walk.walker().place(at[0], at[1], at[2], 0, 0));
        double[] top = {0};
        doing(() -> walk.script(new Body.Keys(false, false, false, false, true, false, false)));
        for (long end = System.currentTimeMillis() + 500; System.currentTimeMillis() < end; sleep(5)) top[0] = Math.max(top[0], on(() -> walk.walker().getY()) - y);
        doing(() -> walk.script(new Body.Keys(true, false, false, false, false, false, true)));
        sleep(7500);
        McWorld.LOG.info("[check] {} 跳ぶ高さ {}（1.252） 壁の前で止まる z {}（{}）", speeds, String.format(Locale.ROOT, "%.3f", top[0]),
                String.format(Locale.ROOT, "%.3f", on(() -> walk.walker().getZ())), z + 18 - 0.3);
        doing(() -> MC.setScreen(null));

        List<java.lang.ref.WeakReference<WorldView>> gone = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            McWorldScreen s = open(false);
            until(() -> on(() -> s.view() != null && s.view().settled()), 30_000, "コピー");
            gone.add(on(() -> new java.lang.ref.WeakReference<>(s.view())));
            doing(() -> MC.setScreen(null));
            frames(5);
        }
        until(() -> {
            System.gc();
            sleep(200);
            return gone.stream().allMatch(r -> r.get() == null);
        }, 6_000, "放したワールドの回収");
        long threads = Thread.getAllStackTraces().keySet().stream().filter(t -> t.getName().equals("mcworld-build")).count();
        McWorld.LOG.info("[check] 閉じた後: 残っているワールド {}（4 のうち）、組み立てのスレッド {}", gone.stream().filter(r -> r.get() != null).count(), threads);
        command("forceload remove all");
    }

    /** 平らな所を 2 秒歩いた速さ（ブロック/秒。走り出しの 0.5 秒を除く）。 */
    private static double speed(McWorldScreen screen, double[] at, Body.Keys keys) {
        doing(() -> {
            screen.walker().place(at[0], at[1], at[2], 0, 0);
            screen.script(keys);
        });
        sleep(500);
        double[] from = on(() -> new double[] {screen.walker().getZ(), screen.walker().tickCount});
        sleep(1500);
        double[] to = on(() -> new double[] {screen.walker().getZ(), screen.walker().tickCount});
        doing(() -> screen.script(Body.Keys.NONE));
        sleep(150); // 走りが次の測りに残らないように
        return (to[0] - from[0]) / (to[1] - from[1]) * 20;
    }

    /** 命令で開き、Esc で捕捉を解いてから閉じ、開いたまま資源を読み直し、水の中を泳ぐ。 */
    private static void hand() {
        command("time set 6000", "weather clear", "execute in minecraft:overworld run tp @a " + near("warm_ocean", -4, 40, 10));
        sleep(1000);
        settled();
        boolean known = on(() -> net.neoforged.neoforge.client.ClientCommandHandler.runCommand("efdevc mc"));
        until(() -> on(() -> MC.screen instanceof McWorldScreen s && s.view() != null && s.view().settled()), 30_000, "命令で開く");
        McWorldScreen screen = on(() -> MC.screen instanceof McWorldScreen s ? s : null);
        if (screen == null) throw new IllegalStateException("命令で開かない（受け取った " + known + "）");
        boolean held = on(screen::captured);
        press(org.lwjgl.glfw.GLFW.GLFW_KEY_F3);
        sleep(1200);
        shot("hand-status");
        press(org.lwjgl.glfw.GLFW.GLFW_KEY_F3);
        press(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        boolean first = on(() -> MC.screen == screen), free = on(() -> !screen.captured());
        if (first) press(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        McWorld.LOG.info("[check] 命令で開いた。捕捉 {} → Esc 1 回目: 開いたまま {}・捕捉を解いた {} → 2 回目: 閉じた {}", held, first, free, on(() -> MC.screen == null));

        McWorldScreen swim = open(false);
        until(() -> on(() -> swim.view() != null && swim.view().settled()), 30_000, "コピー");
        doing(() -> swim.walker().getAbilities().flying = false);
        doing(swim::bare);
        frames(5);
        shot("reload-before");
        WorldView old = on(swim::view);
        on(() -> MC.reloadResourcePacks()).join();
        until(() -> MC.getOverlay() == null, 60_000, "資源の読み直し");
        until(() -> on(() -> swim.view() != old && swim.view() != null && swim.view().settled()), 30_000, "読み直した後のコピー");
        doing(swim::bare);
        frames(20);
        shot("reload-after");
        McWorld.LOG.info("[check] 資源の読み直し: 作り直した {}、失敗 {}", on(() -> swim.view() != old), on(() -> swim.view().failures()));

        doing(() -> swim.script(new Body.Keys(true, false, false, false, false, false, true)));
        sleep(1500);
        double[] from = on(() -> new double[] {swim.walker().getX(), swim.walker().getZ(), swim.walker().tickCount});
        sleep(1000);
        double[] to = on(() -> new double[] {swim.walker().getX(), swim.walker().getZ(), swim.walker().tickCount});
        McWorld.LOG.info("[check] 泳ぐ: 姿勢 {}、{} ブロック/秒、失敗 {}", on(() -> swim.walker().getPose()),
                String.format(Locale.ROOT, "%.3f", Math.hypot(to[0] - from[0], to[1] - from[1]) / (to[2] - from[2]) * 20), on(() -> swim.view().failures()));
        doing(() -> MC.setScreen(null));
        frames(5);
    }

    /** 本物のキーの受け口（GLFW の知らせと同じ所）へ、押して離す。 */
    static void press(int key) {
        long window = MC.getWindow().getWindow();
        doing(() -> {
            MC.keyboardHandler.keyPress(window, key, 0, org.lwjgl.glfw.GLFW.GLFW_PRESS, 0);
            MC.keyboardHandler.keyPress(window, key, 0, org.lwjgl.glfw.GLFW.GLFW_RELEASE, 0);
        });
        frames(3);
    }

    // ------------------------------------------------------------------ 模型の欠け

    private static void models() throws IOException {
        Map<String, Set<String>> found = new TreeMap<>();
        int[] states = new int[1], missingStates = new int[1], kinds = new int[1];
        doing(() -> {
            var shaper = MC.getBlockRenderer().getBlockModelShaper();
            var missing = MC.getModelManager().getMissingModel();
            BlockAtlas atlas = BlockAtlas.capture(MC.getModelManager().getAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
            var rules = RegionView.Rules.of(MC.level, 0);
            var biomes = MC.level.getChunk(MC.player.blockPosition()).getSection(0).getBiomes();
            for (Block b : BuiltInRegistries.BLOCK) {
                kinds[0]++;
                String id = BuiltInRegistries.BLOCK.getKey(b).toString();
                for (BlockState s : b.getStateDefinition().getPossibleStates()) {
                    states[0]++;
                    if (s.getRenderShape() == RenderShape.MODEL && shaper.getBlockModel(s) == missing) {
                        missingStates[0]++;
                        if (s == b.defaultBlockState()) note(found, "既定の状態の模型が無い", id);
                    }
                }
                BlockState s = b.defaultBlockState();
                if (s.getRenderShape() != RenderShape.MODEL && s.getFluidState().isEmpty()) {
                    note(found, s.getRenderShape() == RenderShape.INVISIBLE ? "見えない（描く模型を持たない）" : "ブロックエンティティだけが描く", id);
                    continue;
                }
                if (b instanceof EntityBlock e && e.newBlockEntity(BlockPos.ZERO, s) instanceof net.minecraft.world.level.block.entity.BlockEntity made
                        && MC.getBlockEntityRenderDispatcher().getRenderer(made) != null) note(found, "模型に加えて、ブロックエンティティも描く", id);
                SectionCopy[] around = new SectionCopy[27];
                around[13] = SectionCopy.lone(s, 8, 8, 8, biomes);
                RegionView region = new RegionView(rules, around, 0, 4, 0, k -> net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
                try {
                    SectionMesh mesh = SectionBuilder.build(MC.getBlockRenderer(), atlas, region, new BlockPos(0, 64, 0), List.of());
                    if (mesh.quads == 0) note(found, "模型はあるが面が 1 つも出ない", id);
                    for (var q : mesh.groups) if (q != null) for (short n : q.sprite) if (n < 0 || atlas.sprites[n].name.equals("minecraft:missingno")) note(found, "絵が欠けている", id);
                } catch (RuntimeException e) {
                    note(found, "組み立てで落ちる", id + " " + e);
                }
            }
        });
        StringBuilder out = new StringBuilder("ブロック " + kinds[0] + " 種・状態 " + states[0] + "。模型の無い状態 " + missingStates[0] + "\n");
        found.forEach((k, v) -> out.append('\n').append(k).append("（").append(v.size()).append("）\n  ").append(String.join("\n  ", v)).append('\n'));
        Files.writeString(OUT.resolve("models.txt"), out);
        McWorld.LOG.info("[check] 模型: ブロック {} 種・状態 {}、模型の無い状態 {}、{}", kinds[0], states[0], missingStates[0], found.entrySet().stream().map(e -> e.getKey() + " " + e.getValue().size()).toList());
    }

    private static void note(Map<String, Set<String>> found, String what, String id) { found.computeIfAbsent(what, k -> new TreeSet<>()).add(id); }

    /** 全ての状態を並べたワールド（{@code debug_all_block_states}）を、本物と並べて撮る。 */
    private static void blocks() {
        String[] at = {"20 78 20 -45 35", "80 78 80 -45 35", "150 78 30 -45 35", "60 74 150 -135 25"};
        for (int i = 0; i < at.length; i++) {
            command("tp @a " + at[i]);
            doing(() -> {
                MC.options.hideGui = true;
                MC.player.getAbilities().flying = true;
            });
            settled();
            pair("blocks-" + (i + 1));
        }
    }

    // ------------------------------------------------------------------ 時間

    /** 1 つの段の値（ns。Minecraft のスレッドが足す）。 */
    static final class Times {
        final String name;
        private final long[] ui = new long[1 << 15], host = new long[1 << 15], frame = new long[1 << 15];
        /** そのフレームにページを描き直したか（ワールドに貼った面は、間のフレームでは前の絵を貼る）。 */
        private final boolean[] drawn = new boolean[1 << 15];
        private int n;

        Times(String name) { this.name = name; }

        void add(long uiNs, long hostNs, long frameNs, boolean painted) {
            if (n == ui.length) return;
            ui[n] = uiNs;
            host[n] = hostNs;
            drawn[n] = painted;
            frame[n++] = frameNs;
        }

        /** 一番長い「UI と 3D」（ms）。 */
        double most() { return Arrays.stream(ui, 0, n).max().orElse(0) / 1e6; }

        /** 一番長いフレーム（ms）。 */
        double longest() { return Arrays.stream(frame, 0, n).max().orElse(0) / 1e6; }

        String rows() {
            long[] both = new long[n];
            for (int i = 0; i < n; i++) both[i] = ui[i] + host[i];
            long[] some = java.util.stream.IntStream.range(0, n).filter(i -> drawn[i]).mapToLong(i -> ui[i]).toArray();
            return name + "（" + n + " フレーム）\n    UI と 3D   " + row(ui) + (some.length == n ? "" : "\n    描き直しだけ " + row(some) + "（" + some.length + " フレーム）") + "\n    コピーの仕事  " + row(host) + "\n    合わせて    " + row(both) + "\n    フレーム    " + row(frame) + "\n";
        }

        private String row(long[] v) {
            long[] s = Arrays.copyOf(v, Math.min(v.length, n));
            int n = s.length;
            Arrays.sort(s);
            return n == 0 ? "-" : String.format(Locale.ROOT, "p50 %7.3f  p95 %7.3f  p99 %7.3f  max %7.3f", s[n / 2] / 1e6, s[n * 95 / 100] / 1e6, s[n * 99 / 100] / 1e6, s[n - 1] / 1e6);
        }
    }

    private static void perf() throws Exception {
        boolean nether = PLACE.equals("nether");
        String dimension = nether ? "minecraft:the_nether" : "minecraft:overworld", at = nether ? "8.5 60 8.5 30 5" : near(PLACE, 2, 0, 5);
        command("time set 6000", "weather clear", "execute in " + dimension + " run tp @a " + at);
        until(() -> on(() -> MC.level != null && MC.screen == null && MC.level.dimension().location().toString().equals(dimension)), 60_000, "次元");
        sleep(1000);
        settled();
        doing(() -> {
            MC.options.hideGui = false;
            MC.options.framerateLimit().set(HZ);
            MC.getWindow().setFramerateLimit(HZ);
        });
        Times[] with = {new Times("読み込み"), new Times("立つ"), new Times("歩く・走る・見回す"), new Times("飛ぶ"), new Times("夕方（光の焼き直し）")}, without = {new Times("3D なし")};
        for (int round = 0; round <= ROUNDS; round++) {
            boolean count = round > 0; // 最初の 1 回は暖機
            McWorldScreen screen = open(false);
            measuring = count ? with[0] : null;
            until(() -> on(() -> screen.view() != null && (screen.view().settled() || screen.view().failures() > 0)), 30_000, "コピー");
            measuring = null;
            doing(() -> screen.view().count());
            frames(5);
            WorldScene.Counts before = on(() -> screen.view().counts());
            McWorld.LOG.info("[check] {} 回目 窓 {}x{} 量 {}", round, MC.getWindow().getWidth(), MC.getWindow().getHeight(), before);
            phase(count ? with[1] : null, 2000 * LONG, screen, Body.Keys.NONE, 0);
            phase(count ? with[2] : null, 6000 * LONG, screen, new Body.Keys(true, false, false, false, true, false, true), 0.25f);
            doing(() -> {
                screen.walker().place(screen.walker().getX(), screen.walker().getY() + 25, screen.walker().getZ(), 0, 15);
                screen.walker().getAbilities().flying = true;
            });
            phase(count ? with[3] : null, 5000 * LONG, screen, new Body.Keys(true, false, false, false, false, false, true), 0.35f);
            Thread sunset = new Thread(() -> {
                for (int t = 11000; t <= 14000; t += 40 / LONG) {
                    command("time set " + t);
                    sleep(50);
                }
            }, "mcworld-sunset");
            sunset.setDaemon(true);
            sunset.start();
            phase(count ? with[4] : null, 5000 * LONG, screen, Body.Keys.NONE, 0.05f);
            sunset.join();
            command("time set 6000");
            doing(() -> screen.view().count());
            frames(5);
            McWorld.LOG.info("[check] {} 回目の終わり 失敗 {} 量 {} {}", round, on(() -> screen.view().failures()), on(() -> screen.view().counts()), on(() -> screen.view().things().pictures()));
            doing(() -> MC.setScreen(null));
            frames(30);
            McWorldScreen plain = open(true);
            frames(60);
            phase(count ? without[0] : null, 2500 * LONG, plain, Body.Keys.NONE, 0);
            doing(() -> MC.setScreen(null));
            frames(30);
        }
        StringBuilder s = new StringBuilder(PLACE + "・1280x720・見える塊 " + RADIUS + "・上限 " + HZ + " fps・" + ROUNDS + " 回（ms。描画のスレッド）\n");
        for (Times t : with) s.append(t.rows());
        for (Times t : without) s.append(t.rows());
        Files.writeString(OUT.resolve("perf-" + PLACE + ".txt"), s);
        McWorld.LOG.info("[check] 時間 {}", s);
    }

    private static McWorldScreen open(boolean empty) {
        return on(() -> {
            McWorldScreen w = new McWorldScreen(false);
            if (!WINDOWED) w.full();
            if (empty) w.empty();
            w.script(Body.Keys.NONE);
            MC.setScreen(w);
            return w;
        });
    }

    static void phase(@Nullable Times to, long ms, Playing screen, Body.Keys keys, float turn) {
        doing(() -> screen.script(keys));
        measuring = to;
        long end = System.currentTimeMillis() + ms, t0 = System.nanoTime(), frame = FRAMES.get();
        float[] turned = {0};
        while (System.currentTimeMillis() < end) {
            if (turn != 0 && FRAMES.get() != frame) {
                frame = FRAMES.get();
                float want = (System.nanoTime() - t0) / 1e9f * 144 * turn, d = want - turned[0];
                turned[0] = want;
                doing(() -> { if (screen.view() != null) screen.view().body.self().turn(d / 0.15, 0); });
            }
            sleep(1);
        }
        measuring = null;
    }
}
