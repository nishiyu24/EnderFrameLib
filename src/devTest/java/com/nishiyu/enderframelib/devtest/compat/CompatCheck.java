package com.nishiyu.enderframelib.devtest.compat;

import com.nishiyu.enderframelib.devtools.game.Worlds;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.devtest.compat.mc.RealInput;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.HostStageTimes;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtest.container.SampleMachine;
import com.nishiyu.enderframelib.devtools.DevTools;
import io.github.bulixengine.web.DOMRect;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

/**
 * ほかの MOD と一緒に動かしたときの実機の確認（EF7-2。{@code -Dcompat.check=recipe+world}。開発の起動だけ）: 平らなワールドを作り、機械の画面から
 * レシピの画面へ行って戻り（recipe。JEI が要る）、ワールドに貼った画面の色と前後関係を画素で見て、描き直しの回数を数える（world）。ページの寿命
 * （{@link PagesCheck}。pages。ほかの MOD は要らない）も見る。trackers は {@link TrackersCheck}（追跡表示。EF3-3）、screens は
 * {@link ScreensCheck}（ワールドに置いた画面の描き直しと細かさ。EF3-2）、resting は {@link RestCheck}（要らないページを動かさないこと。EF3-1）、
 * input は {@link InputCheck}（ワールドの画面への入力。EF5-1）、front は {@link FrontCheck}（画面の手前に出る HUD と通知。EF14-3）、zoom は {@link ZoomCheck}（ページごとの拡大・縮小。EF14-4）、controls は {@link ControlsCheck}（窓・メニュー・ツールチップ・色・ファイルとテーマ。EF15）、tilt は {@link TiltCheck}（傾けた・付いて動くホログラムと、止めたエンティティ。EF14-2）、container は {@link ContainerCheck}（アイテムの枠のある画面。EF7-3）、
 * typing と keys は {@link TypingCheck}（ページの欄に打つこと。EF7-3）、duo は {@link DuoCheck}（専用サーバーに 2 人。EF7-3）、join は {@link JoinCheck}（EnderFrameLib の無いサーバー。EF10-1）、
 * settings は {@link SettingsCheck}（プレイヤーの設定。EF5-2）、notices は {@link NoticesCheck}（画像が出ない理由の知らせ。EF5-3）、nogpu は {@link NoGpuCheck}（ページを描く準備ができない PC。EF1-19）、speech は {@link SpeechCheck}（日本語の表示と読み上げ。EF5-6）、
 * reload は {@link ReloadCheck}（ファイルを直したらすぐ替わること。EF6-1）、jei は {@link JeiCheck}（JEI との連携。EF6-5。JEI が要る）、
 * viewer は {@link ViewerCheck}（レシピを見る MOD と一緒の操作。EF7-5。JEI・EMI・REI のどれかが要る）、kubejs は {@link KubeCheck}（KubeJS のスクリプトのページ。EF12-2。KubeJS が要る）、script は {@link ScriptCheck}（ページの {@code <script>}。EF12-3）、
 * example は {@link ExampleCheck}（サンプルの MOD。EF11-4。examples/tiny-quarry の JAR が要る）、
 * items は {@link ItemsCheck}（値で渡したアイテムの絵。EF11-2）、crafts は {@link CraftsCheck}（レシピのページと、順に替わる材料の絵。EF14-1）、menu は {@link MenuCheck}（メニューの型を書かない容れ物のページ。EF11-3）、part は {@link PartCheck}（画面の一部に置いたページ。EF8-7）、tips は {@link TipsCheck}（ツールチップのページ。EF8-7）、place は {@link PlaceCheck}（ページが違う場所に出るフレームが無いこと。EF8-7）、
 * panel は {@link PanelCheck}（DevTools のパネル。本物の窓・入力・サーバーがいるものだけ）、looks は {@link PanelThemeCheck}（パネルのテーマ）、overlap は通知・ツールチップ・JEI などが重なってもパネルが隠れないこと、shapes はワールド・小さい窓・幅の変更・要素の多いページ（どちらも {@link PanelCheck}。EF13-12）、anyscreen は {@link GamePanelCheck}（ページでない画面とワールドでのパネルと、「計測」のタブ。EF13-16）、
 * pagetime は {@link PageTimeCheck}（わざと遅くしたページの、開くまでと出ている間の時間。EF13-5）、known は {@link KnownPagesCheck}（入っているページを探して試すタブ。EF13-3）、edit は {@link EditCheck}（パネルでページを直して保存する・レイヤー・コンソール。EF13-1・EF13-9）、
 * busy は {@link BusyCheck}（重いページがあるときに待つ時間。EF3-10）、travel は {@link TravelCheck}（ディメンションの移動と復活。EF2-5）、
 * perf は {@link PerfCheck}（実用に足るかの計測。EF0-1）。プレイヤーの設定は、どの起動でも既定にしてから始め、
 * {@code -Dcompat.set=worldRepaints=Unlimited+worldSharpness=1x} の形で変えられる。結果は
 * ログの {@code [compat] 合／否} と、起動先の {@code compat/} の画像。相手の MOD は、起動先の {@code mods/} に置く。どの版の Minecraft でも同じスクリプトを流し、
 * 版で違う操作は {@code compat.mc} の型に置く。
 */
public final class CompatCheck {
    private static final String ASKED = System.getProperty("compat.check", "");
    private static final Path OUT = Path.of("compat");
    private static final Minecraft MC = Minecraft.getInstance();
    private static final AtomicLong FRAMES = new AtomicLong();
    /** フレームの間の、最も長い時間（ナノ秒。スクリプトが 0 に戻して測る）。 */
    static final AtomicLong longestGap = new AtomicLong();
    private static long lastFrame = System.nanoTime();
    /** レシピの画面を開く口（JEI があれば {@code DevTestJeiPlugin} が入れる）。 */
    public static volatile @Nullable Runnable recipes;
    /** 起動からタイトル画面までの時間（ms）。 */
    static volatile long titleMs;
    private static String world = "";

    private CompatCheck() {}

    /** 最初の画面が開いた（{@link CompatStart}）。 */
    static void start() {
        titleMs = java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime();
        Thread t = new Thread(CompatCheck::run, "compat-check");
        t.setDaemon(true);
        t.start();
    }

    private static volatile @Nullable Runnable atFrameEnd;

    /** 次のフレームを描き終えた所で、{@code task} に聞く。{@link #on} と違い、絵と、動いているものの位置が、同じ時刻のものになる。 */
    static <T> T atFrameEnd(java.util.function.Supplier<T> task) {
        java.util.concurrent.CompletableFuture<T> out = new java.util.concurrent.CompletableFuture<>();
        atFrameEnd = () -> {
            try {
                out.complete(task.get());
            } catch (RuntimeException e) {
                out.completeExceptionally(e);
            }
        };
        return out.join();
    }

    /** 1 フレームが終わった。 */
    static void frame() {
        long now = System.nanoTime();
        longestGap.accumulateAndGet(now - lastFrame, Math::max);
        lastFrame = now;
        FRAMES.incrementAndGet();
        Runnable run = atFrameEnd;
        atFrameEnd = null;
        if (run != null) run.run();
    }

    // ------------------------------------------------------------------ ツール（スクリプトのスレッドから、Minecraft に触る所だけを渡す）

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

    static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean until(BooleanSupplier done, long ms) {
        for (long end = System.currentTimeMillis() + ms; !done.getAsBoolean(); sleep(20)) if (System.currentTimeMillis() > end) return false;
        return true;
    }

    static long frameCount() { return FRAMES.get(); }

    static void frames(int n) {
        long to = FRAMES.get() + n;
        until(() -> FRAMES.get() >= to, 60_000);
    }

    static void command(String... lines) {
        MinecraftServer server = MC.getSingleplayerServer();
        server.submit(() -> { for (String l : lines) server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), l); }).join();
    }

    static void say(boolean good, String what, Object... args) {
        EnderFrameLib.LOGGER.info("[compat] {} {}", good ? "合" : "否", String.format(Locale.ROOT, what, args));
    }

    /** 合否を決めない値を控える。 */
    static void note(String what, Object... args) { EnderFrameLib.LOGGER.info("[compat] 値 {}", String.format(Locale.ROOT, what, args)); }

    private static void run() {
        try {
            until(() -> MC.getOverlay() == null, 120_000);
            if (!ASKED.contains("keys")) doing(RealInput::detach);
            for (String mod : List.of("jei", "emi", "roughlyenoughitems", "sodium", "iris", "controlify", "legendarytooltips", "obscure_tooltips")) {
                ModList.get().getModContainerById(mod).ifPresent(m -> EnderFrameLib.LOGGER.info("[compat] {} {}", mod, m.getModInfo().getVersion()));
            }
            Files.createDirectories(OUT);
            ThreadUse.watch();
            settings();
            options();
            if (ASKED.contains("tips")) TipsCheck.register();
            if (ASKED.contains("duo")) DuoCheck.run();
            else if (ASKED.contains("join")) JoinCheck.run();
            else world();
            if (ASKED.contains("nogpu")) NoGpuCheck.run();
            if (ASKED.contains("pages")) PagesCheck.run();
            if (ASKED.contains("trackers")) TrackersCheck.run();
            if (ASKED.contains("screens")) ScreensCheck.run();
            if (ASKED.contains("sharpness")) ScreensCheck.sharpness();
            if (ASKED.contains("far")) FarCheck.run();
            if (ASKED.contains("resting")) RestCheck.run();
            if (ASKED.contains("busy")) BusyCheck.run();
            if (ASKED.contains("memory")) MemoryCheck.run();
            if (ASKED.contains("input")) InputCheck.run();
            if (ASKED.contains("tilt")) TiltCheck.run();
            if (ASKED.contains("front")) FrontCheck.run();
            if (ASKED.contains("zoom")) ZoomCheck.run();
            if (ASKED.contains("controls")) ControlsCheck.run();
            if (ASKED.contains("container")) ContainerCheck.run();
            if (ASKED.contains("typing")) TypingCheck.run();
            if (ASKED.contains("keys")) TypingCheck.byHand();
            if (ASKED.contains("tips")) TipsCheck.run();
            if (ASKED.contains("items")) ItemsCheck.run();
            if (ASKED.contains("menu")) MenuCheck.run();
            if (ASKED.contains("kubejs")) KubeCheck.run();
            if (ASKED.contains("example")) ExampleCheck.run();
            if (ASKED.contains("script")) ScriptCheck.run();
            if (ASKED.contains("part")) PartCheck.run();
            if (ASKED.contains("place")) PlaceCheck.run();
            if (ASKED.contains("settings")) SettingsCheck.run();
            if (ASKED.contains("notices")) NoticesCheck.run();
            if (ASKED.contains("speech")) SpeechCheck.run();
            if (ASKED.contains("reload")) ReloadCheck.run();
            if (ASKED.contains("problems")) ProblemsCheck.run();
            if (ASKED.contains("pagetest")) PageTestCheck.run();
            if (ASKED.contains("panel")) PanelCheck.run();
            if (ASKED.contains("looks")) PanelThemeCheck.run();
            if (ASKED.contains("anyscreen")) GamePanelCheck.run();
            if (ASKED.contains("pagetime")) PageTimeCheck.run();
            if (ASKED.contains("known")) KnownPagesCheck.run();
            if (ASKED.contains("edit")) EditCheck.run();
            if (ASKED.contains("overlap")) PanelCheck.overlap();
            if (ASKED.contains("shapes")) PanelCheck.shapes();
            if (ASKED.contains("aitools")) AiToolsCheck.run();
            if (ASKED.contains("travel")) TravelCheck.run();
            if (ASKED.contains("perf")) PerfCheck.run();
            if (ASKED.contains("viewer")) ViewerCheck.run();
            if (ASKED.contains("jei")) JeiCheck.run();
            if (ASKED.contains("crafts")) CraftsCheck.run();
            if (ASKED.contains("recipe")) recipe();
            if (ASKED.contains("world")) surfaces();
            if (ASKED.contains("recipe")) {
                leave(false);
                world();
                leave(true);
            }
            if (ASKED.contains("aigame")) AiGameCheck.run(); // 終わると、タイトルの画面にいる
            EnderFrameLib.LOGGER.info("[compat] スレッド{}", ThreadUse.report());
            // 使われ始めたら、数（論理コア数 − 1）が Minecraft のスレッドと取り合うので、EF3-9 を見直す
            say(ThreadUse.count(ThreadUse.PAINTERS) == 0, "エンジンの作業スレッドは使われない（%d 本）", ThreadUse.count(ThreadUse.PAINTERS));
            EnderFrameLib.LOGGER.info("[compat] 終わり");
        } catch (Throwable e) {
            EnderFrameLib.LOGGER.error("[compat] 止まった", e);
        }
        if (!ASKED.contains("stay")) MC.execute(MC::stop);
    }

    /** 前の起動が残した設定に左右されないよう既定に戻し、{@code compat.set} の値を入れる（設定ファイルには書かない）。 */
    private static void settings() {
        var config = EnderConfigManager.getConfig(EnderFrameLib.MODID);
        config.fields.forEach(EnderConfigManager.FieldSpec::resetToDefault);
        EnderConfigManager.getConfig(DevTools.MODID).fields.forEach(EnderConfigManager.FieldSpec::resetToDefault);
        for (String pair : System.getProperty("compat.set", "").split("\\+")) {
            if (pair.isEmpty()) continue;
            String key = pair.substring(0, pair.indexOf('=')), value = pair.substring(pair.indexOf('=') + 1);
            if (config.fields.stream().noneMatch(f -> f.key().equals(key) && f.setFromString(value))) throw new IllegalArgumentException("設定に無い: " + pair);
        }
        doing(config::notifyListeners);
    }

    private static void options() {
        doing(() -> {
            var o = MC.options;
            o.onboardAccessibility = false;
            o.pauseOnLostFocus = false;
            o.renderDistance().set(8);
            o.fov().set(70);
            o.bobView().set(false);
            o.enableVsync().set(false);
            o.framerateLimit().set(120);
            o.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
            o.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0);
            MC.getWindow().setWindowed(1280, 720);
        });
    }

    private static void world() {
        doing(Worlds::keepDrawing);
        MC.execute(() -> Worlds.create(world = "compat-" + System.currentTimeMillis()));
        entered();
        command("gamerule doDaylightCycle false", "gamerule doWeatherCycle false", "gamerule doMobSpawning false", "time set 6000", "weather clear", "tp @a 0.5 -60 0.5 0 0");
        frames(60);
    }

    private static void entered() {
        if (!until(() -> MC.level != null && MC.player != null && MC.screen == null && MC.getOverlay() == null, 180_000)) throw new IllegalStateException("ワールドが開かない");
    }

    /** 今のワールドを閉じて（サーバーも止まる）、同じものを開き直す。 */
    static void reopen() {
        doing(Worlds::leave);
        until(() -> MC.level == null && MC.screen instanceof TitleScreen, 30_000);
        MC.execute(() -> MC.createWorldOpenFlows().openWorld(world, () -> {}));
        entered();
        frames(60);
    }

    // ------------------------------------------------------------------ レシピの画面へ行って戻る

    private static void recipe() {
        MC.execute(() -> MC.player.connection.sendCommand("efdev machine"));
        if (!until(() -> MC.screen instanceof SampleMachine.MachineScreen, 10_000)) {
            say(false, "機械の画面が開かない");
            return;
        }
        var machine = MC.screen;
        say(until(() -> number("count") >= 2, 10_000), "機械の値が動く（%d）", number("count"));
        press();
        say(until(() -> number("pressed") == 1, 5000), "ボタンが効く（%d）", number("pressed"));
        shot("machine");
        asked();
        if (recipes == null) {
            say(false, "レシピを見る MOD が無い");
            return;
        }
        for (int round = 1; round <= 2; round++) {
            doing(recipes);
            say(until(() -> MC.screen != null && MC.screen != machine, 5000), "レシピの画面が開く: %s", MC.screen == null ? "無し" : MC.screen.getClass().getName());
            frames(5);
            if (round == 1) shot("recipe");
            sleep(7000); // 隠れた画面を片付ける時間（5 秒）より長く見る
            say(viewers() == 1, "レシピを見ている間も、サーバーは機械を見ている人と数える（%d 人）", viewers());
            doing(() -> key(InputConstants.KEY_ESCAPE));
            say(until(() -> MC.screen == machine, 5000), "Esc で機械の画面へ戻る");
            int back = number("count");
            say(until(() -> number("count") >= back + 2, 3000), "戻った後も値が動く（%d → %d）", back, number("count"));
            int want = round + 1;
            press();
            say(until(() -> number("pressed") == want, 5000), "戻った後もボタンが効く（%d）", number("pressed"));
        }
        shot("machine-back");
        // レシピを見ている間に、サーバーがコンテナを閉じる
        doing(recipes);
        until(() -> MC.screen != machine, 5000);
        MinecraftServer server = MC.getSingleplayerServer();
        server.submit(() -> server.getPlayerList().getPlayers().forEach(p -> p.closeContainer())).join();
        say(until(() -> MC.screen == null && viewers() == 0 && ClientWebManager.getSession(SampleMachine.INSTANCE) == null, 5000),
                "レシピの裏でコンテナが閉じたら、見ている人もセッションも残らない（%d 人）", viewers());
        // Esc で閉じる
        MC.execute(() -> MC.player.connection.sendCommand("efdev machine"));
        until(() -> MC.screen instanceof SampleMachine.MachineScreen && viewers() == 1, 5000);
        sleep(500);
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> MC.screen == null && viewers() == 0 && ClientWebManager.getSession(SampleMachine.INSTANCE) == null, 5000),
                "Esc で閉じたら、見ている人もセッションも残らない（%d 人）", viewers());
    }

    /** 毎フレーム動くページに、レシピを見る MOD が毎フレーム範囲を聞いても、描画のスレッドでは文書を調べない（EF3-11）。 */
    private static void asked() {
        SessionContext s = ClientWebManager.getSession(SampleMachine.INSTANCE);
        AtomicLong moves = new AtomicLong();
        doing(() -> s.post(() -> move(s, moves)));
        frames(30);
        long[] from = on(() -> new long[] {FRAMES.get(), s.stats().logicFrames(), s.stats().answered()});
        sleep(2000);
        long[] to = on(() -> new long[] {FRAMES.get(), s.stats().logicFrames(), s.stats().answered()});
        moves.set(Long.MIN_VALUE); // 止める
        say(to[1] - from[1] > (to[0] - from[0]) / 2 && to[2] - from[2] <= 2, "動くページに毎フレーム聞かれても、描画のスレッドで答えを作らない（%d フレーム、論理 %d フレーム、作った答え %d 個）",
                to[0] - from[0], to[1] - from[1], to[2] - from[2]);
    }

    private static void move(SessionContext s, AtomicLong moves) {
        long n = moves.incrementAndGet();
        if (n < 0) return;
        s.element("press").getStyle().setProperty("outline", n % 2 == 0 ? "1px solid red" : "none");
        s.view().window().requestAnimationFrame(t -> move(s, moves));
    }

    /** 機械を開いたまま（{@code behind} なら、その上でレシピを見たまま）ワールドを離れても、落ちず、セッションが残らない。 */
    private static void leave(boolean behind) {
        MC.execute(() -> MC.player.connection.sendCommand("efdev machine"));
        until(() -> MC.screen instanceof SampleMachine.MachineScreen, 5000);
        sleep(500);
        if (behind && recipes != null) {
            doing(recipes);
            until(() -> !(MC.screen instanceof SampleMachine.MachineScreen), 5000);
        }
        MC.execute(Worlds::leave);
        boolean left = until(() -> MC.level == null && MC.screen instanceof TitleScreen, 30_000);
        frames(20);
        say(left && ClientWebManager.getSession(SampleMachine.INSTANCE) == null, "%sワールドを離れても、落ちず、セッションが残らない", behind ? "レシピを見たまま" : "機械を開いたまま");
    }

    private static int viewers() {
        MinecraftServer server = MC.getSingleplayerServer();
        return server.submit(() -> SampleMachine.state().viewers().size()).join();
    }

    /** HUD とチャットを出すか（F1）。 */
    static void showHud(boolean shown) { if (MC.options.hideGui == shown) MC.options.hideGui = !shown; }

    /** キーを押して離す（本物の入力の口）。 */
    static void key(int key) {
        OsInput.key(key, InputConstants.PRESS);
        OsInput.key(key, InputConstants.RELEASE);
    }

    /** 機械のページの数（まだ無ければ -1）。 */
    private static int number(String id) {
        return on(() -> {
            SessionContext s = ClientWebManager.getSession(SampleMachine.INSTANCE);
            if (s == null) return -1;
            String text = s.answer(() -> s.element(id) == null ? "" : s.element(id).getTextContent(), () -> "");
            return text.matches("\\d+") ? Integer.parseInt(text) : -1;
        });
    }

    /** ページのボタンを画面の上から押す。 */
    private static void press() {
        doing(() -> {
            if (!(MC.screen instanceof SampleMachine.MachineScreen screen)) return;
            SessionContext s = ClientWebManager.getSession(SampleMachine.INSTANCE);
            DOMRect r = s.answer(() -> s.element("press").getBoundingClientRect(), () -> null);
            if (r == null) return;
            var at = screen.toScreenRect((int) r.getX(), (int) r.getY(), (int) r.getWidth(), (int) r.getHeight());
            double x = at.getX() + at.getWidth() / 2.0, y = at.getY() + at.getHeight() / 2.0;
            screen.mouseClicked(x, y, 0);
            screen.mouseReleased(x, y, 0);
        });
    }

    // ------------------------------------------------------------------ ワールドに貼った画面

    private static final String SWATCHES = "enderframelib:devtest_swatches";

    private static void surfaces() {
        command("ef dev place 1 -60 8 north 3 2 " + SWATCHES + " 96 64 compat_wall",
                "ef dev place -4 -57 10 north 3 2 enderframelib:animation_test 320 240 compat_moving",
                "ef hologram spawn compat_near 3.5 -58.5 8.0 " + SWATCHES + " 1.5 1 north",
                "ef hologram spawn compat_hidden -4.5 -58.5 8.0 " + SWATCHES + " 1.5 1 north",
                // 素の Minecraft が最大の明るさで描く灰色の板（シェーダーの下での色の比べ相手）。26 は文の引用符も字にして板が広がるので、ホログラムから離す
                "summon minecraft:text_display 7.0 -59.5 8.0 {text:'\"          \"',background:-8355712,line_width:200,brightness:{block:15,sky:15},Rotation:[180f,0f],transformation:{translation:[0f,0f,0f],scale:[4f,4f,4f],left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}}",
                "setblock 1 -60 5 minecraft:gold_block", // 画面の左下の前
                "setblock -1 -59 5 minecraft:light_blue_stained_glass", // 画面の右上の前
                "fill -5 -60 6 -3 -58 6 minecraft:stone"); // 奥のホログラムを隠す壁
        frames(120);
        sleep(2000);
        boolean shaders = shaders();
        EnderFrameLib.LOGGER.info("[compat] シェーダー {}", shaders ? "あり" : "なし");
        for (int time : new int[] {6000, 18000}) {
            command("time set " + time);
            frames(90);
            sleep(1500);
            String when = time == 6000 ? "day" : "night";
            doing(() -> showHud(false));
            frames(3);
            probe(when, shaders);
            shot("world-" + when);
            doing(() -> showHud(true));
        }
        paints("置いた画面 2 とホログラム 2");
        command("ef dev item @a " + SWATCHES, "ef hud set @a enderframelib:hud_test", "time set 6000");
        frames(90);
        shot("hand-hud");
        command("ef hud clear @a");
        frames(5);
        paints("手に持った画面も");
    }

    /** 画素で見る点: 名前・ワールドの点・ページの色（{@code null} ならページの色でないこと）。 */
    private record Spot(String name, double x, double y, double z, int @Nullable [] page, int @Nullable [] not) {}

    private static void probe(String when, boolean shaders) {
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] plain = pixel(img, 7.0, -59.0, 8), page = pixel(img, 0.5, -58.5, 8);
                // 白飛びを見る: シェーダーの下でも、素の Minecraft が光らせた物より明るくならない
                say(shaders ? light(page) <= light(plain) + 24 : near(page, plain, 6), "%s ページの灰色 %d,%d,%d は、素の Minecraft が光らせた同じ灰色の板 %d,%d,%d より明るく飛ばない", when,
                        page[0], page[1], page[2], plain[0], plain[1], plain[2]);
            }
        });
        int[] white = {255, 255, 255}, gray = {128, 128, 128}, green = {0, 192, 0}, red = {192, 0, 0}, blue = {0, 0, 192};
        Spot[] spots = {
                new Spot("画面 左上 白", 1.5, -58.5, 8, white, null), new Spot("画面 中上 灰", 0.5, -58.5, 8, gray, null),
                new Spot("画面 中下 赤", 0.5, -59.5, 8, red, null), new Spot("画面 右下 青", -0.5, -59.5, 8, blue, null),
                new Spot("手前の金の塊が画面を隠す", 1.5, -59.5, 8, null, green), new Spot("手前の色ガラスが画面に重なる", -0.5, -58.5, 8, null, white),
                new Spot("ホログラム 中下 赤", 3.5, -58.75, 8, red, null), new Spot("ホログラム 右下 青", 3.0, -58.75, 8, blue, null),
                new Spot("壁が奥のホログラムを隠す", -4.5, -58.75, 8, null, red)};
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                for (Spot s : spots) {
                    int[] got = pixel(img, s.x, s.y, s.z);
                    // シェーダーは光と色を作り替えるので、値は控えるだけにして、黒くつぶれていないかと色の順だけを見る
                    boolean good = s.page != null ? (shaders ? alike(got, s.page) : near(got, s.page, 6)) : !near(got, s.not, shaders ? 5 : 24);
                    say(good, "%s %s: 画面 %d,%d,%d%s", when, s.name, got[0], got[1], got[2],
                            s.page != null ? String.format(Locale.ROOT, "（ページ %d,%d,%d）", s.page[0], s.page[1], s.page[2]) : "");
                }
            }
        });
    }

    private static int light(int[] c) { return (c[0] + c[1] + c[2]) / 3; }

    static boolean near(int[] a, int[] b, int by) {
        for (int i = 0; i < 3; i++) if (Math.abs(a[i] - b[i]) > by) return false;
        return true;
    }

    /** 明るさは違ってよいが、強い成分と弱い成分の順がページと同じで、見える明るさか。 */
    private static boolean alike(int[] got, int[] page) {
        int max = Math.max(got[0], Math.max(got[1], got[2]));
        if (max < 24) return false;
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) if (page[i] > page[j] + 60 && got[i] <= got[j]) return false;
        return true;
    }

    /** ワールドの点が映る所の 5×5 の平均（目は {@code (0.5, 目の高さ, 0.5)}、南を向いている）。 */
    static int[] pixel(NativeImage img, double x, double y, double z) {
        var eye = MC.gameRenderer.getMainCamera().getPosition();
        double f = img.getHeight() / 2.0 / Math.tan(Math.toRadians(MC.options.fov().get() / 2.0)), depth = z - eye.z;
        int px = (int) Math.round(img.getWidth() / 2.0 + (eye.x - x) / depth * f), py = (int) Math.round(img.getHeight() / 2.0 + (eye.y - y) / depth * f);
        return average(img, px, py);
    }

    /** 画面の点 {@code px, py} の 5×5 の平均。 */
    static int[] average(NativeImage img, int px, int py) {
        int[] sum = new int[3];
        for (int dy = -2; dy <= 2; dy++) for (int dx = -2; dx <= 2; dx++) {
            int abgr = Picture.abgr(img, Math.clamp(px + dx, 0, img.getWidth() - 1), Math.clamp(py + dy, 0, img.getHeight() - 1));
            for (int c = 0; c < 3; c++) sum[c] += abgr >> (8 * c) & 255;
        }
        return new int[] {sum[0] / 25, sum[1] / 25, sum[2] / 25};
    }

    /** 3 秒の間に、面を貼った回数と描き直した回数（1 フレームあたり）。影の描画も面を貼ると、1 枚につき 2 回になる。 */
    private static void paints(String what) {
        doing(() -> {
            HostStageTimes.GAME.reset();
            HostStageTimes.GAME.enable(true);
        });
        long from = FRAMES.get();
        sleep(3000);
        String table = on(HostStageTimes.GAME::report);
        EnderFrameLib.LOGGER.info("[compat] {}: {} フレーム、{} fps\n{}", what, FRAMES.get() - from, MC.getFps(), table);
        doing(() -> HostStageTimes.GAME.enable(false));
    }

    private static boolean shaders() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            return (boolean) api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /** 窓の全体（パネルが寄っていれば、その分も）を撮る。 */
    static void shot(String name) { WindowShot.take().write(OUT.resolve(name + ".png")); }
}
