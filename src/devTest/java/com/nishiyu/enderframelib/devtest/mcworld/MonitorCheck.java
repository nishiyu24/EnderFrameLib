package com.nishiyu.enderframelib.devtest.mcworld;

import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.NAMED;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.SAVE;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.Y;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.as;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.asked;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.result;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.server;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.command;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.doing;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.frames;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.on;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.shot;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.sleep;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.until;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ClientHooks;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * モニターの実機の確認（{@code -Dmcworld.check=monitor}）: 外のワールドの空中に台とモニターを作り、見るだけの重さ（watch）・見た目（shots）・遊ぶ（play）・抜け方（exits）・
 * 遊んでいる間の重さ（hold）・本物のマウス（mouse。窓が前に出ているときだけ）を順に試す。やめた後の景色（pane・sway・hurry・again・still）は {@link PaneCheck}、手で置く重さと
 * 押し方（place。{@code mcworld.only} に書いたときだけ、1 人で動かす）は {@link PlaceCheck}。段は {@code mcworld.only=watch+…} で選べる。
 */
final class MonitorCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    /** 4×2 のモニター（左下）と、その左に離して置く 2×1 のモニター。どちらも北を向く。 */
    static final BlockPos MAIN = new BlockPos(1, Y, 4), OTHER = new BlockPos(5, Y, 4);
    static final String HOME = "tp @a 0.0 " + Y + " 1.0 0 0";

    private MonitorCheck() {}

    static void run() throws Exception {
        InnerCheck.bad = 0;
        InnerCheck.delete(Path.of("saves", SAVE, "dimensions", "mcworld"));
        McWorldCheck.world(SAVE, WorldPresets.NORMAL);
        InnerCheck.begin();
        // いつも同じ地形で確かめる（洞窟の水や溶岩が流れ続ける地形では、形がいつまでも揃わず、待つ所が長くなる）
        if (System.getProperty("mcworld.innerSeed") == null) System.setProperty("mcworld.innerSeed", "6055585896255084726");
        if (InnerCheck.only("place")) {
            PlaceCheck.run();
            McWorld.LOG.info("[inner] 終わり: 否 {} 件", InnerCheck.bad);
            return;
        }
        room();
        if (asked("watch")) watch();
        if (asked("shots")) shots();
        if (asked("play")) play();
        if (asked("gate")) gate();
        if (asked("hold")) hold();
        if (asked("exits")) exits();
        if (asked("pane")) PaneCheck.look();
        if (asked("sway")) PaneCheck.sway();
        if (asked("hurry")) PaneCheck.hurry();
        if (asked("again")) PaneCheck.again();
        if (asked("still")) PaneCheck.weigh();
        if (asked("mouse")) mouse();
        McWorld.LOG.info("[inner] 終わり: 否 {} 件", InnerCheck.bad);
    }

    // ------------------------------------------------------------------ 台とモニター

    static void room() {
        command("difficulty peaceful", "time set 6000", "weather clear", "gamemode spectator @a", HOME);
        sleep(1000);
        command("fill -12 " + (Y - 1) + " -24 12 " + (Y - 1) + " 12 minecraft:smooth_stone", "fill -12 " + Y + " -24 12 " + (Y + 6) + " 12 minecraft:air", "gamemode survival @a", HOME);
        build(MAIN, 4, 2);
        build(OTHER, 2, 1);
        doing(() -> MC.options.hideGui = false);
        McWorldCheck.settled();
        result(on(() -> Monitor.at(MC.level, MAIN) != null && Monitor.at(MC.level, MAIN).face().equals(new Face(MAIN, Direction.NORTH, 4, 2))), "並べたモニターが 1 枚の画面になる");
    }

    /** 北を向いたモニターを置く（{@code left} は見る人から見て左下）。 */
    static void build(BlockPos left, int width, int height) {
        server(() -> {
            ServerLevel level = MC.getSingleplayerServer().overworld();
            for (int x = 0; x < width; x++) for (int y = 0; y < height; y++) {
                BlockPos p = left.west(x).above(y);
                level.setBlockAndUpdate(p, Monitor.block.defaultBlockState());
                ((Monitor) level.getBlockEntity(p)).setFacing(Direction.NORTH);
            }
            Monitor.draw(level, left);
            return null;
        });
        until(() -> on(() -> Monitor.at(MC.level, left) != null), 5_000, "モニターが映る");
    }

    private static Object shown(BlockPos at) { return server(() -> Monitor.at(MC.getSingleplayerServer().overworld(), at) instanceof Monitor m ? m.who() : "（消えている）"); }

    /** 本物の「使う」のボタンで、照準の先のモニターに入る（スクリプトのキーで動かす）。 */
    static MonitorView enter() {
        MonitorView v = click();
        doing(() -> v.script(Body.Keys.NONE));
        InnerCheck.ready(v);
        return v;
    }

    /** 押した瞬間に開いた物を返す（権限が無ければ、すぐに断られて閉じる）。 */
    static MonitorView click() {
        MonitorView v = on(() -> ClientHooks.onMouseButtonPre(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_PRESS, 0) && MC.screen instanceof MonitorScreen m ? m.view : null);
        String state = on(() -> MC.screen + " " + MC.hitResult);
        on(() -> ClientHooks.onMouseButtonPre(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_RELEASE, 0));
        if (v == null) throw new IllegalStateException("モニターに入れない: " + state);
        return v;
    }

    /** 本物のマウスの催しで、ボタンを押して放す。モニターが受け取れば（外の操作にならなければ）true。 */
    static boolean button(int button) {
        boolean down = on(() -> ClientHooks.onMouseButtonPre(button, GLFW.GLFW_PRESS, 0));
        sleep(60);
        boolean up = on(() -> ClientHooks.onMouseButtonPre(button, GLFW.GLFW_RELEASE, 0));
        if (down != up) throw new IllegalStateException("「押した」と「放した」の片方だけを受け取った: " + down + " " + up);
        return down;
    }

    // ------------------------------------------------------------------ 重さ

    /** 操作を渡さず、映すだけ。中のワールドの処理は入っている。 */
    private static void watch() throws Exception {
        MonitorView v = on(() -> MonitorView.start(Monitor.at(MC.level, MAIN)));
        doing(() -> v.script(Body.Keys.NONE));
        InnerCheck.ready(v);
        shot("monitor-watch");
        weigh(v, "見るだけ", "monitor-watch.txt");
        doing(v::close);
        over(v, "見るのをやめる", null);
    }

    private static void hold() throws Exception {
        MonitorView v = enter();
        weigh(v, "遊んでいる間", "monitor-hold.txt");
        leave(v);
    }

    private static void weigh(MonitorView v, String name, String file) throws Exception {
        InnerCheck.world(6000, false, Difficulty.NORMAL);
        as("gamemode creative @s");
        Vec3 from = on(() -> v.client().player().position());
        McWorldCheck.Times[] t = {new McWorldCheck.Times("立つ"), new McWorldCheck.Times("見回す"), new McWorldCheck.Times("歩く・走る・見回す")};
        for (int round = 0; round <= 2; round++) { // 最初の 1 回は暖機
            boolean count = round > 0;
            as(String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f 0 10", from.x, from.y, from.z));
            InnerCheck.settle(v, 45_000, "初めの場所の形");
            McWorldCheck.phase(count ? t[0] : null, 3000, v, Body.Keys.NONE, 0);
            McWorldCheck.phase(count ? t[1] : null, 5000, v, Body.Keys.NONE, 0.25f);
            McWorldCheck.phase(count ? t[2] : null, 6000, v, new Body.Keys(true, false, false, false, true, false, true), 0.25f);
        }
        StringBuilder text = new StringBuilder("モニター（" + name + "）・4×2 ブロック・ページ " + v.face.pagePixels() * 4 + "x" + v.face.pagePixels() * 2 + "・窓 " + on(() -> MC.getWindow().getWidth() + "x" + MC.getWindow().getHeight()) + "・見える塊 " + on(() -> v.view().radius) + "（ms。描画のスレッド）\n");
        for (McWorldCheck.Times each : t) text.append(each.rows());
        Files.writeString(Path.of("mcworld", file), text);
        McWorld.LOG.info("[inner] 時間 {}", text);
        doing(() -> v.script(Body.Keys.NONE));
        as("gamemode survival @s");
    }

    // ------------------------------------------------------------------ 見た目

    /** 誰も遊んでいない・遊んでいる（正面と斜め）・別のモニターで遊んでいる・コピーのワールドの中のモニター。 */
    private static void shots() {
        sleep(1000);
        shot("monitor-idle");
        MonitorView v = enter();
        sleep(500);
        corners(v, "monitor-front");
        doing(v::close);
        over(v, "閉じる", null);
        command("tp @a 3.5 " + Y + " 1.5 40 0");
        sleep(500);
        MonitorView side = enter();
        sleep(500);
        corners(side, "monitor-oblique");
        float eye = on(() -> MC.gameRenderer.getMainCamera().getYRot());
        result(Math.abs(eye - 40) < 0.1 && Math.abs(on(() -> MC.player.getYRot()) - 40) < 0.1, "遊び始めても、外の目の向きは変わらない", eye);
        leave(side);
        command("tp @a 0.0 " + Y + " -0.3 0 0"); // 隣のモニターも入る所から
        sleep(500);
        MonitorView two = enter();
        shot("monitor-elsewhere");
        leave(two);
        sleep(500);
        shot("monitor-idle-both");
        unseen();
        command(HOME);
        sleep(500);

        McWorldScreen copy = on(() -> {
            McWorldScreen w = new McWorldScreen(false);
            w.full();
            w.script(Body.Keys.NONE);
            MC.setScreen(w);
            return w;
        });
        until(() -> on(() -> copy.view() != null && copy.view().settled()), 30_000, "コピー");
        doing(copy::bare);
        frames(5);
        shot("monitor-copied");
        result(on(() -> copy.view().failures()) == 0, "コピーのワールドのモニターは、消えた画面として描く");
        doing(() -> MC.setScreen(null));
        frames(10);
        result(on(McWorldScreen::pages) == 0, "コピーの画面を、別の画面に替えて閉じても、ページが残らない", on(McWorldScreen::pages));
    }

    /** 外の目がモニターを見ていない間は、ページを描かず、3D も進めない（中の人の刻みは進む）。 */
    private static void unseen() {
        MonitorView v = on(() -> MonitorView.start(Monitor.at(MC.level, MAIN)));
        doing(() -> v.script(Body.Keys.NONE));
        InnerCheck.ready(v);
        long seen = painted(v)[0];
        doing(() -> MC.player.setYRot(180));
        frames(20);
        long[] hidden = painted(v);
        result(seen > 0 && hidden[0] == 0 && hidden[1] >= 15, "見えていない間は描かない（1 秒の、描いた時間 µs・中の刻み）", seen, hidden[0], hidden[1]);
        doing(v::close);
        over(v, "見えないまま閉じる", null);
    }

    private static long[] painted(MonitorView v) {
        long paint = on(McWorldScreen::paintNanos), tick = on(() -> v.client().player().tickCount);
        sleep(1000);
        return new long[] {(on(McWorldScreen::paintNanos) - paint) / 1000, on(() -> v.client().player().tickCount) - tick};
    }

    /** 撮って、ページの四隅が見えるはずの画素を記録する（絵と見比べる。カーソルの当て方と同じ計算）。 */
    private static void corners(MonitorView v, String name) {
        frames(3);
        double w = v.face.pagePixels() * 4, h = v.face.pagePixels() * 2;
        List<String> at = on(() -> Stream.of(new Spot(0, 0), new Spot(w, 0), new Spot(w, h), new Spot(0, h)).map(v::over).map(p -> Math.round(p[0] * MC.getWindow().getWidth()) + "," + Math.round(p[1] * MC.getWindow().getHeight())).toList());
        shot(name);
        McWorld.LOG.info("[inner] 四隅 {} {}", name, at);
    }

    // ------------------------------------------------------------------ 遊ぶ

    private static void play() {
        MonitorView v = enter();
        result(MC.getSingleplayerServer().getPlayerList().getPlayers().getFirst().getGameProfile().getName().equals(shown(MAIN)), "ほかの人の画面に、遊んでいる人の名前が出る", shown(MAIN));
        Vec3 body = on(() -> MC.player.position());
        InnerCheck.stage(v);
        double walk = InnerCheck.speed(v, new Body.Keys(true, false, false, false, false, false, false));
        result(Math.abs(walk - 4.317) < 0.05, "モニターの中を歩く（4.317 ブロック/秒）", String.format(Locale.ROOT, "%.3f", walk));

        as("tp @s 0.5 " + Y + " 0.5 0 0");
        BlockPos dirt = new BlockPos(0, Y, 3);
        command(NAMED + "run setblock 0 " + Y + " 3 minecraft:dirt");
        InnerCheck.both(v, dirt, b -> b.is(Blocks.DIRT));
        InnerCheck.look(v, dirt, 0, 0, 0);
        doing(() -> v.script(new Body.Keys(false, false, false, false, false, false, false, true, false)));
        InnerCheck.press(v, MC.options.keyAttack);
        boolean dug = InnerCheck.both(v, dirt, BlockState::isAir);
        doing(() -> v.script(Body.Keys.NONE));
        result(dug, "掘る");
        as("give @s minecraft:cobblestone 1");
        until(() -> on(() -> v.client().player().getInventory().countItem(Items.COBBLESTONE)) == 1, 3_000, "持つ");
        InnerCheck.hold(v, Items.COBBLESTONE);
        InnerCheck.look(v, dirt.below(), 0, 0.5, 0);
        InnerCheck.press(v, MC.options.keyUse);
        result(InnerCheck.both(v, dirt, b -> b.is(Blocks.COBBLESTONE)), "置く");
        shot("monitor-play");

        chest(v);
        WorldView old = on(v::view);
        on(() -> MC.reloadResourcePacks()).join();
        until(() -> MC.getOverlay() == null, 60_000, "資源の読み直し");
        result(until(() -> on(() -> v.view() != null && v.view() != old), 30_000, "作り直す") && InnerCheck.settle(v, 60_000, "読み直した後の形") && on(() -> MonitorView.now() == v && MC.screen instanceof MonitorScreen && v.view().failures() == 0), "資源を読み直しても、遊び続けられる");
        frames(10);
        shot("monitor-reloaded");
        result(on(() -> MC.player.position()).distanceTo(body) < 0.01 && on(() -> MC.level.getBlockState(new BlockPos(0, Y, 3)).isAir()), "外の人と外のワールドは動かない");
        leave(v);
        doing(() -> KeyMapping.set(MC.options.keyDown.getKey(), true));
        sleep(500);
        doing(() -> KeyMapping.set(MC.options.keyDown.getKey(), false));
        result(on(() -> MC.player.getZ()) < body.z - 0.5, "抜けると、外を歩ける", on(() -> MC.player.getZ()));
        command(HOME);
        sleep(300);
    }

    /** チェストを開き、見えない画面の本物の口（外の窓の座標）で、枠のアイテムを持ち上げる。Esc 1 回目はチェストだけを閉じる。 */
    private static void chest(MonitorView v) {
        BlockPos at = new BlockPos(2, Y, 2);
        command(NAMED + "run setblock 2 " + Y + " 2 minecraft:chest[facing=west]{Items:[{Slot:13b,id:\"minecraft:diamond\",count:3}]}");
        InnerCheck.both(v, at, b -> b.is(Blocks.CHEST));
        as("item replace entity @s weapon.mainhand with minecraft:air");
        InnerCheck.look(v, at, 0, 0, 0);
        InnerCheck.press(v, MC.options.keyUse);
        until(() -> on(() -> v.client().screen() instanceof AbstractContainerScreen<?> c && c.getMenu().slots.size() == 63 && c.getMenu().getSlot(13).hasItem()), 5_000, "チェストが開く");
        sleep(300);
        double[] p = on(() -> {
            AbstractContainerScreen<?> c = (AbstractContainerScreen<?>) v.client().screen();
            var slot = c.getMenu().getSlot(13);
            return v.over(v.play.spot(c.getGuiLeft() + slot.x + 8, c.getGuiTop() + slot.y + 8));
        });
        doing(() -> {
            MC.screen.mouseClicked(p[0] * MC.screen.width, p[1] * MC.screen.height, 0);
            MC.screen.mouseReleased(p[0] * MC.screen.width, p[1] * MC.screen.height, 0);
        });
        boolean held = until(() -> server(() -> InnerCheck.me().containerMenu.getCarried().is(Items.DIAMOND)), 3_000, "持ち上げる");
        shot("monitor-chest");
        result(held, "チェストを開き、外の窓のマウスでアイテムを持ち上げる", String.format(Locale.ROOT, "窓の %.3f, %.3f", p[0], p[1]));
        McWorldCheck.press(GLFW.GLFW_KEY_ESCAPE);
        result(until(() -> on(() -> v.client().screen() == null), 2_000, "チェストを閉じる") && on(() -> MC.screen instanceof MonitorScreen && MonitorView.now() == v), "Esc 1 回目は、中のチェストだけを閉じる");
    }

    /** 受け渡しチェスト: 外の手で置いて入れ、モニターの中で取り出す。 */
    private static void gate() {
        BlockPos at = new BlockPos(-3, Y, 1);
        GateCheck.byHand(at);
        MonitorView v = enter();
        InnerCheck.stage(v);
        GateCheck.run(v, "monitor", at, true, g -> {
            double[] p = v.over(v.play.spot(g[0], g[1]));
            return new double[] {p[0] * MC.screen.width, p[1] * MC.screen.height};
        });
        leave(v);
        command(HOME);
        sleep(300);
    }

    // ------------------------------------------------------------------ 本物のマウス

    private static double[] pointer() {
        double[] x = new double[1], y = new double[1];
        doing(() -> GLFW.glfwGetCursorPos(MC.getWindow().getWindow(), x, y));
        return new double[] {x[0], y[0]};
    }

    /** 入ると捕まえ、動きで中の人だけが向きを変え、中の画面を開くとカーソルがモニターの真ん中に出て、閉じるとまた捕まえ、Esc で外へ返す。 */
    private static void mouse() {
        doing(() -> GLFW.glfwFocusWindow(MC.getWindow().getWindow()));
        sleep(500);
        if (!on(MC::isWindowActive)) {
            McWorld.LOG.warn("[inner] 窓が前に出ていないので、本物のマウスは確かめていない");
            return;
        }
        MonitorView v = click();
        InnerCheck.ready(v);
        result(on(v.play::captured), "入ると、マウスを捕まえる");
        float in = on(() -> v.client().player().getYRot()), out = on(() -> MC.player.getYRot());
        double[] from = pointer();
        doing(() -> GLFW.glfwSetCursorPos(MC.getWindow().getWindow(), from[0] + 200, from[1]));
        frames(5);
        float turned = on(() -> v.client().player().getYRot()) - in;
        result(turned > 5 && on(() -> MC.player.getYRot()) == out, "マウスを動かすと、中の人だけが向きを変える", turned);
        InnerCheck.press(v, MC.options.keyInventory);
        until(() -> on(() -> v.client().screen() != null && !v.play.captured()), 3_000, "持ち物を開く");
        frames(3);
        double[] at = pointer(), want = on(() -> {
            var p = v.over(new Spot(v.face.pagePixels() * v.face.width() / 2.0, v.face.pagePixels() * v.face.height() / 2.0));
            return new double[] {p[0] * MC.getWindow().getScreenWidth(), p[1] * MC.getWindow().getScreenHeight()};
        });
        result(Math.hypot(at[0] - want[0], at[1] - want[1]) < 3, "中の画面を開くと、カーソルがモニターの真ん中に出る", at[0] + ", " + at[1], want[0] + ", " + want[1]);
        McWorldCheck.press(GLFW.GLFW_KEY_ESCAPE);
        frames(3);
        result(on(() -> v.client().screen() == null && v.play.captured()), "閉じると、また捕まえる");
        leave(v);
        result(on(() -> MC.mouseHandler.isMouseGrabbed()), "抜けると、マウスが外の操作に戻る");
    }

    // ------------------------------------------------------------------ 専用サーバーに 2 人で

    /** 手で置くモニターの左下（向きは、置く人の方 = 北）。 */
    private static final BlockPos PLACED = new BlockPos(0, Y, 4);
    private static final String WATCHER = "Watcher";

    private static void say(String... commands) { doing(() -> { for (String c : commands) MC.getConnection().sendCommand(c); }); }

    private static boolean reads(String part, long most) {
        return until(() -> on(() -> Monitor.at(MC.level, PLACED) instanceof Monitor m && (part.isEmpty() ? Idle.why(m).isEmpty() : Idle.why(m).contains(part))), most, "モニターの文 " + part);
    }

    /** 別に動かした専用サーバーに 2 人でつなぐ（{@code -Dmcworld.check=duo}）。{@code Dev}（権限あり）が台とモニターを作って遊び、{@value #WATCHER}（権限なし）が横で見る。 */
    static void duo(String address) {
        InnerCheck.bad = 0;
        InnerCheck.join(address);
        InnerCheck.begin();
        if (on(() -> MC.player.getGameProfile().getName()).equals(WATCHER)) watcher();
        else player();
        McWorld.LOG.info("[inner] 終わり: 否 {} 件", InnerCheck.bad);
    }

    private static void player() {
        until(() -> on(() -> MC.getConnection().getOnlinePlayers().stream().anyMatch(p -> p.getProfile().getName().equals(WATCHER))), 120_000, "もう 1 人");
        say("difficulty peaceful", "gamemode creative @a", "tp @a 0.0 " + Y + " 1.0 0 0");
        sleep(2000);
        say("fill -12 " + (Y - 1) + " -24 12 " + (Y - 1) + " 12 minecraft:smooth_stone", "fill -12 " + Y + " -24 12 " + (Y + 6) + " 12 minecraft:air", "tp @s 0.0 " + Y + " 1.0 0 0", "tp " + WATCHER + " 1.5 " + Y + " 1.0 20 0",
                "item replace entity @s weapon.mainhand with mcworld:monitor 4");
        sleep(1500);
        // 2×2 に、下から手で置く（上の段は、下のモニターの上の面に置く）
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) {
            BlockPos on = PLACED.offset(-x, y - 1, 0);
            doing(() -> MC.gameMode.useItemOn(MC.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(on).add(0, 0.5, 0), Direction.UP, on, false)));
            sleep(300);
        }
        result(until(() -> on(() -> Monitor.at(MC.level, PLACED) instanceof Monitor m && m.face().equals(new Face(PLACED, Direction.NORTH, 2, 2))), 5_000, "1 枚になる"), "手で並べて置くと、こちらを向いた 1 枚の画面になる");
        say("gamemode survival @a", "item replace entity @s weapon.mainhand with minecraft:air");
        sleep(1000);
        MonitorView v = enter();
        say(NAMED + "as @e[name=" + on(() -> v.client().player().getScoreboardName()) + "] run effect give @s minecraft:water_breathing infinite", // 前の検査が水の中に残していても、溺れて死の画面にならない
                NAMED + "as @e[name=" + on(() -> v.client().player().getScoreboardName()) + "] run effect give @s minecraft:resistance infinite 4");
        shot("duo-player");
        sleep(20_000); // その間に、もう 1 人が見て、押す
        result(on(() -> MonitorView.now() == v && v.client().why() == null), "もう 1 人が押しても、遊び続けられる");
        McWorldCheck.press(GLFW.GLFW_KEY_ESCAPE);
        result(until(() -> on(() -> v.still() && MC.screen == null && MonitorView.now() == v), 15_000, "抜ける"), "抜けると、景色が残る");
        sleep(8000); // もう 1 人が押して、断られる
        enter();
        sleep(6000);
        McWorldCheck.leave(); // いきなり切る
        result(on(() -> MonitorView.now() == null && McWorldScreen.pages() == 0), "切断すると、中のワールドもページも閉じる");
    }

    private static void watcher() {
        result(until(() -> on(() -> Monitor.at(MC.level, PLACED) instanceof Monitor m && m.getScreenWidth() == 2 && m.getScreenHeight() == 2), 60_000, "モニター"), "ほかの人が置いたモニターが見える");
        result(reads("", 10_000), "誰も遊んでいないモニター");
        result(reads("Dev が遊んでいます", 60_000), "遊んでいる人の名前が出る");
        shot("duo-watcher-playing");
        boolean mine = button(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        sleep(500);
        result(mine && on(() -> MonitorView.now() == null && MC.screen == null), "ほかの人が遊んでいる間は、押しても始まらない");
        result(reads("Dev が遊んでいます", 2_000), "押した後も、遊んでいる人の名前のまま");
        result(reads("", 60_000), "抜けると、誰も遊んでいないモニターに戻る");
        shot("duo-watcher-idle");
        MonitorView v = click();
        result(until(() -> on(() -> MonitorView.now() == null && MC.screen == null), 10_000, "断られる") && "中のワールドに入る権限がありません".equals(on(v::why)), "権限の無い人は断られ、理由が出る", on(v::why));
        result(reads("Dev が遊んでいます", 60_000), "入り直すと、また名前が出る");
        result(reads("", 60_000), "いきなり切断しても、誰も遊んでいないモニターに戻る");
    }

    // ------------------------------------------------------------------ 抜ける

    /** Esc でやめ、残った景色を消す。 */
    private static void leave(MonitorView v) {
        McWorldCheck.press(GLFW.GLFW_KEY_ESCAPE);
        rests(v, "Esc");
        doing(v::close);
        over(v, "景色を消す", null);
    }

    /** やめた後に、景色だけが残り、中のワールド・組み立てのスレッドは残らず、外の操作に戻るか。 */
    private static void rests(MonitorView v, String how) {
        boolean still = until(() -> on(v::still), 15_000, how);
        boolean here = on(() -> MonitorView.now() == v && v.why() == null && McWorldScreen.pages() == 1 && !(MC.screen instanceof MonitorScreen));
        boolean world = until(() -> server(() -> InnerWorld.level() == null), 60_000, "中のワールドを閉じる");
        boolean idle = List.of("", "（消えている）").contains(shown(MAIN));
        boolean threads = until(MonitorCheck::threads, 3_000, "組み立てのスレッド");
        result(still && here && world && idle && threads, "やめる: " + how + "（景色が残る）", "止まった " + still, "景色と操作 " + here, "中のワールド " + world, "名前が消えた " + idle, "スレッド " + threads);
    }

    private static boolean threads() { return Thread.getAllStackTraces().keySet().stream().noneMatch(t -> t.getName().equals("mcworld-build")); }

    /** 抜けた後に、中のワールド・ページ・音・組み立てのスレッドが残らず、モニターが「誰も遊んでいない」に戻るか。 */
    private static void over(MonitorView v, String how, @Nullable String why) {
        boolean shut = until(() -> on(() -> MonitorView.now() == null && !(MC.screen instanceof MonitorScreen)), 5_000, how);
        boolean said = why == null || why.equals(on(v::why));
        boolean page = until(() -> on(McWorldScreen::pages) == 0, 3_000, "ページが無くなる");
        boolean world = until(() -> server(() -> InnerWorld.level() == null), 60_000, "中のワールドを閉じる");
        boolean idle = List.of("", "（消えている）").contains(shown(MAIN));
        boolean threads = until(MonitorCheck::threads, 3_000, "組み立てのスレッド");
        result(shut && said && page && world && idle && threads, "抜ける: " + how, "閉じた " + shut, "理由 " + on(v::why), "ページ " + page, "中のワールド " + world, "名前が消えた " + idle, "スレッド " + threads);
    }

    /** 音を鳴らしたまま離れる。閉じた後に残っていてはいけない物を返す（呼んだ側の変数が握り続けないように、手続きを分ける）。 */
    private static List<java.lang.ref.WeakReference<Object>> far() {
        MonitorView far = enter();
        as("playsound minecraft:music_disc.cat record @s ~ ~ ~ 1");
        until(() -> on(() -> !far.client().sounds().live().isEmpty()), 3_000, "鳴る");
        List<SoundInstance> playing = on(() -> far.client().sounds().live());
        List<java.lang.ref.WeakReference<Object>> parts = on(() -> Stream.of(far, far.view(), far.client().world(), far.client().player()).map(o -> new java.lang.ref.WeakReference<Object>(o)).toList());
        command("tp @a 0.0 " + Y + " -12 0 0");
        over(far, "離れる", InnerWorld.FAR);
        long t0 = System.nanoTime(); // 止めた音は、Minecraft の次の刻みの後に一覧から消える
        boolean silent = until(() -> on(() -> playing.stream().noneMatch(MC.getSoundManager()::isActive)), 1_000, "音が消える");
        result(!playing.isEmpty() && silent, "中のワールドの音が残らない", playing.stream().map(p -> p.getLocation().getPath()).distinct().toList(), (System.nanoTime() - t0) / 1_000_000 + " ms");
        command(HOME);
        sleep(500);
        return parts;
    }

    private static void exits() {
        var volume = MC.options.getSoundSourceOptionInstance(SoundSource.MASTER);
        doing(() -> volume.set(0.004)); // 0 だと鳴らし始めない

        List<java.lang.ref.WeakReference<Object>> parts = far();

        MonitorView broken = enter();
        command("setblock -1 " + (Y + 1) + " 4 minecraft:air");
        over(broken, "モニターの一部を壊す", InnerWorld.BROKEN);
        build(MAIN, 4, 2);
        sleep(300);

        MonitorView hurt = enter();
        command("damage @p 1 minecraft:generic");
        over(hurt, "外の体が傷つく", "傷ついたので、中のワールドから出ました");
        sleep(700);

        MonitorView other = enter();
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        rests(other, "別の画面が開く");
        result(on(() -> MC.screen instanceof InventoryScreen), "替わった先の画面は残る");
        doing(() -> MC.setScreen(null));
        doing(other::close);
        frames(5);

        MonitorView dead = enter();
        command("kill @a");
        over(dead, "外の体が死ぬ", null);
        result(until(() -> on(() -> MC.screen instanceof DeathScreen), 3_000, "死の画面"), "死の画面が出る", on(() -> String.valueOf(MC.screen)));
        doing(() -> {
            MC.player.respawn();
            MC.setScreen(null);
        });
        until(() -> on(() -> MC.player.isAlive() && MC.screen == null), 5_000, "生き返る");
        command(HOME);
        McWorldCheck.settled();

        MonitorView gone = enter();
        McWorldCheck.leave();
        result(on(() -> MonitorView.now() == null && McWorldScreen.pages() == 0 && !(MC.screen instanceof MonitorScreen)), "ワールドを出る（切断）", on(() -> String.valueOf(MC.screen)), on(gone::why));
        McWorldCheck.world(SAVE, WorldPresets.NORMAL);
        until(() -> on(() -> Monitor.at(MC.level, MAIN) != null), 10_000, "保存したモニター");
        result("".equals(shown(MAIN)), "開き直しても、名前は残っていない", shown(MAIN));
        McWorldCheck.settled();
        List<java.lang.ref.WeakReference<Object>> inner = watching();
        forgotten(inner, "景色を残している間も、中のワールドはメモリに残らない");
        MonitorView v = on(MonitorView::now);
        doing(v::close);
        over(v, "景色を消す", null);
        forgotten(parts, "抜けた中のワールドがメモリに残らない");
        doing(() -> volume.set(0.0));
    }

    /** やめて、景色だけにする。残っていてはいけない物を返す。 */
    private static List<java.lang.ref.WeakReference<Object>> watching() {
        MonitorView v = enter();
        List<java.lang.ref.WeakReference<Object>> parts = on(() -> Stream.of(v.client().world(), v.client().player()).map(o -> new java.lang.ref.WeakReference<Object>(o)).toList());
        McWorldCheck.press(GLFW.GLFW_KEY_ESCAPE);
        rests(v, "Esc");
        return parts;
    }

    private static void forgotten(List<java.lang.ref.WeakReference<Object>> parts, String what) {
        until(() -> {
            System.gc();
            sleep(200);
            return parts.stream().allMatch(r -> r.get() == null);
        }, 8_000, "メモリから消える");
        result(parts.stream().allMatch(r -> r.get() == null), what, parts.stream().map(java.lang.ref.WeakReference::get).filter(java.util.Objects::nonNull).map(o -> o.getClass().getSimpleName()).toList());
    }
}
