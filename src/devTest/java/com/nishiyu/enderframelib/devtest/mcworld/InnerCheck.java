package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.authlib.GameProfile;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.command;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.doing;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.frames;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.on;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.shot;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.sleep;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.until;

import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 中のワールドの実機の確認（{@code -Dmcworld.check=inner}）: 開く・歩く・掘る・置く・仕掛け・倒される・ポータル・保存・外への漏れ・重さを、画面とキーの口から順に試す。
 * 結果は {@code [inner] 合} か {@code [inner] 否} で出す。中のワールドは毎回新しく作る（{@code mcworld.keep=true} なら前のものを使う）。
 * {@code mcworld.only=play+machines+…} で段を選べる。
 */
final class InnerCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    static final String SAVE = "mcworld-check", NAMED = "mcworld run execute in overworld ";
    /** 試す台の高さ（地形の上の空中）。 */
    static final int Y = 200;
    /** 外のワールドの、受け渡しチェストの場所。 */
    private static final BlockPos GATE = new BlockPos(0, Y, 6);

    static int bad;
    /** 外の人。中の処理の間は {@code Minecraft.player} が中の人に替わるので、入る前に Minecraft のスレッドで読んでおく。 */
    private static volatile GameProfile outer;

    private InnerCheck() {}

    static void result(boolean ok, String what, Object... values) {
        if (!ok) bad++;
        McWorld.LOG.info("[inner] {} {} {}", ok ? "合" : "否", what, values.length == 0 ? "" : java.util.Arrays.toString(values));
    }

    static <T> T server(Callable<T> task) {
        return MC.getSingleplayerServer().submit(() -> {
            try {
                return task.call();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).join();
    }


    /** 中のプレイヤーとして命令を実行する（{@code @a} と {@code type=player} は、一覧に載る外の人だけを指す）。 */
    static void as(String line) { command(NAMED + "as @e[name=" + Tunnel.inner(outer).getName() + "] at @s run " + line); }

    /** 中のワールドの時刻・湧き・難しさ（{@code /time}・{@code /gamerule}・{@code /difficulty} は外のワールドを変える）。 */
    static void world(long time, boolean spawning, Difficulty difficulty) {
        server(() -> {
            var data = InnerWorld.level().data();
            data.setDayTime(time);
            data.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(spawning, null);
            data.setDifficulty(difficulty);
            return null;
        });
    }

    static ServerPlayer me() { return InnerWorld.player(outer.getId()); }

    // ------------------------------------------------------------------ 画面の側

    /** 外の人を覚える（入る前に呼ぶ）。 */
    static void begin() { doing(() -> outer = MC.player.getGameProfile()); }

    private static McWorldScreen open() {
        begin();
        McWorldScreen s = on(() -> {
            McWorldScreen w = new McWorldScreen(true);
            if (!McWorldCheck.WINDOWED) w.full();
            w.script(Body.Keys.NONE);
            MC.setScreen(w);
            return w;
        });
        ready(s);
        return s;
    }

    /** 入れて、形が揃うまで待つ。 */
    static void ready(Playing s) {
        until(() -> on(() -> s.view() != null || s.client() != null && s.client().why() != null), 120_000, "中のワールド");
        String why = on(() -> s.client() == null ? "中のワールドが無い" : s.client().why());
        if (why != null) throw new IllegalStateException(why);
        if (!on(() -> s.client().player().isDeadOrDying())) unhurt(s);
    }

    /** 形が揃うまで待つ。その間に、溺れたり襲われたりしない。 */
    private static void unhurt(Playing s) {
        boolean here = MC.getSingleplayerServer() != null; // 専用サーバーの側には触れない
        if (here) server(() -> { me().setInvulnerable(true); return null; });
        settle(s, 90_000, "中のワールドの形");
        if (here) server(() -> { me().setInvulnerable(false); return null; });
    }

    /** 形が揃うまで待つ。5 秒ごとに、まだ揃わない物を出す。 */
    static boolean settle(Playing s, long most, String what) {
        long end = System.currentTimeMillis() + most;
        while (System.currentTimeMillis() < end) {
            if (until(() -> on(() -> s.client().ready() && s.view() != null && s.view().settled()), Math.min(5_000, end - System.currentTimeMillis()), what)) return true;
            McWorld.LOG.info("[inner] まだ: {}。クライアントの塊 {}、中の人 {}、サーバーの塊 {}", on(() -> s.view() == null ? "-" : s.view().left()), on(() -> s.client().world() == null ? 0 : s.client().world().getChunkSource().getLoadedChunksCount()),
                    on(() -> s.client().player() == null ? "-" : s.client().player().position()), MC.getSingleplayerServer() == null ? "-" : server(() -> InnerWorld.level().getChunkSource().getLoadedChunksCount()));
        }
        return false;
    }

    private static void close() {
        doing(() -> MC.setScreen(null));
        until(() -> server(() -> InnerWorld.level() == null), 60_000, "中のワールドを閉じる");
    }

    static void press(Playing s, KeyMapping key) { doing(() -> s.view().body.press(key.getKey())); }

    static void look(Playing s, BlockPos at, double dx, double dy, double dz) {
        doing(() -> {
            var p = s.client().player();
            var to = at.getCenter().add(dx, dy, dz).subtract(p.getEyePosition());
            p.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
            p.setXRot((float) Math.toDegrees(-Math.atan2(to.y, Math.hypot(to.x, to.z))));
        });
        sleep(150);
    }

    /** マウスと同じ道で右へ 45 度向き、サーバーにも届くか。 */
    private static void turns(Playing s, String where) {
        float from = on(() -> s.client().player().getYRot());
        doing(() -> s.view().body.self().turn(300, 0));
        sleep(400);
        float now = on(() -> s.client().player().getYRot()), told = server(() -> me().getYRot());
        result(Math.abs(Mth.degreesDifference(from, now) - 45) < 0.1 && Math.abs(Mth.degreesDifference(now, told)) < 0.1, where + "で見回せる", from, now, told);
    }

    /** 持ち物の枠（手前の 9 つ）から選ぶ。 */
    static void hold(Playing s, Item item) {
        int slot = on(() -> s.client().player().getInventory().findSlotMatchingItem(item.getDefaultInstance()));
        if (slot < 0 || slot > 8) throw new IllegalStateException(item + " が手前の枠に無い: " + slot);
        press(s, MC.options.keyHotbarSlots[slot]);
        sleep(150);
    }

    private static int count(Inventory in, Item item) { return in.countItem(item); }

    /** クライアントとサーバーの中のワールドで、ブロックが条件に合うまで待つ。 */
    static boolean both(Playing s, BlockPos at, Predicate<BlockState> want) {
        return until(() -> server(() -> want.test(InnerWorld.level().getBlockState(at))) && on(() -> want.test(s.client().world().getBlockState(at))), 5_000, at.toShortString());
    }

    // ------------------------------------------------------------------ スクリプト

    static void run() throws Exception {
        bad = 0;
        if (!Boolean.getBoolean("mcworld.keep")) {
            delete(Path.of("saves", SAVE, "dimensions", "mcworld"));
            Files.deleteIfExists(Path.of("saves", SAVE, "data", "mcworld_gate.dat")); // 前の回のポータルの段が残した物
        }
        McWorldCheck.world(SAVE, WorldPresets.NORMAL);
        far = server(() -> {
            MC.getSingleplayerServer().saveEverything(true, true, true);
            return InnerTravelGameTest.files(Path.of("saves", SAVE));
        });
        double idle = 0;
        if (asked("weigh")) {
            sleep(6000); // 外のワールドの刻みの平均が落ち着くまで
            idle = tickMillis();
        }
        if (asked("things")) hands();
        if (asked("look")) DeskCheck.real();
        long t0 = System.currentTimeMillis();
        McWorldScreen s = open();
        McWorld.LOG.info("[inner] 開いてから全ての形が出るまで {} ms、場所 {}、見える塊 {}", System.currentTimeMillis() - t0, on(() -> s.client().player().position()), on(() -> s.view().radius));
        frames(10);
        shot("inner-spawn");
        result(server(() -> me().gameMode.getGameModeForPlayer()) == GameType.SURVIVAL && on(() -> !s.client().player().isSpectator() && !s.client().player().isCreative()), "遊び方はサバイバル（外は観戦）");
        if (asked("play")) play(s);
        if (asked("machines")) machines(s);
        if (asked("things")) things(s);
        if (asked("play") || asked("machines")) same(s);
        McWorldScreen now = s;
        if (asked("death")) {
            death(s);
            now = rejoin(s);
        }
        if (only("old")) result(kept(now, new BlockPos(3000, Y - 3, 3000)) && where(now) == Level.OVERWORLD, "前の版の中のワールド（mcworld:inner）が、場所と持ち物ごと続きから開く", on(() -> s.client().player().position()));
        if (asked("doors")) {
            doors(now);
            now = open;
        }
        DeskCheck.run(now);
        if (asked("gate")) {
            stage(now);
            GateCheck.outside(GATE);
            McWorldScreen at = now;
            GateCheck.run(now, "window", GATE, false, g -> at.at(g[0], g[1]));
            GateCheck.permission(now, GATE, g -> at.at(g[0], g[1]));
        }
        if (only("gatekept")) GateCheck.kept();
        if (only("gatecrash")) {
            stage(now);
            GateCheck.crash(now, GATE);
        }
        if (asked("weigh")) weigh(now, idle);
        if (asked("crowd")) crowd(now);
        if (asked("perf")) perf(now);
        if (asked("far")) far(now);
        if (asked("keep")) keep(now);
        McWorld.LOG.info("[inner] 終わり: 否 {} 件", bad);
    }

    static boolean asked(String part) {
        String only = System.getProperty("mcworld.only", "");
        return only.isEmpty() || List.of(only.split("\\+")).contains(part);
    }

    /** 名指しされたときだけの段。 */
    static boolean only(String part) { return List.of(System.getProperty("mcworld.only", "").split("\\+")).contains(part); }

    /** 平らな台を作り、中のプレイヤーを置く。 */
    static void stage(Playing s) {
        as("gamemode spectator @s"); // 台ができるまで落ちない
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        until(() -> on(() -> s.client().player().blockPosition().distManhattan(new BlockPos(0, Y, 0)) < 12 && s.client().ready() && s.view().settled()), 60_000, "台の周りの塊");
        command(NAMED + "run fill -12 " + (Y - 1) + " -12 12 " + (Y - 1) + " 24 minecraft:stone", NAMED + "run fill -12 " + Y + " -12 12 " + (Y + 6) + " 24 minecraft:air",
                NAMED + "run kill @e[type=item]");
        world(6000, false, Difficulty.NORMAL);
        as("gamemode survival @s");
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        until(() -> on(() -> !s.client().player().isSpectator() && s.client().player().position().distanceTo(new net.minecraft.world.phys.Vec3(0.5, Y, 0.5)) < 0.1), 10_000, "台の上");
        sleep(500);
    }

    private static void play(McWorldScreen s) {
        stage(s);
        double walk = speed(s, new Body.Keys(true, false, false, false, false, false, false)), run = speed(s, new Body.Keys(true, false, false, false, false, false, true)),
                sneak = speed(s, new Body.Keys(true, false, false, false, false, true, false));
        result(Math.abs(walk - 4.317) < 0.05 && Math.abs(run - 5.612) < 0.08 && Math.abs(sneak - 1.295) < 0.03, "歩く・走る・しゃがむ（4.317・5.612・1.295 ブロック/秒）", text(walk), text(run), text(sneak));
        var there = on(() -> s.client().player().position());
        result(server(() -> me().position()).distanceTo(there) < 0.3, "サーバーの位置と合う", there);

        as("tp @s 0.5 " + Y + " 0.5 0 0");
        BlockPos dirt = new BlockPos(0, Y, 3);
        command(NAMED + "run setblock 0 " + Y + " 3 minecraft:dirt");
        both(s, dirt, b -> b.is(Blocks.DIRT));
        look(s, dirt, 0, 0, 0);
        shot("inner-before-dig");
        int from = on(() -> s.client().player().tickCount);
        doing(() -> s.script(new Body.Keys(false, false, false, false, false, false, false, true, false)));
        press(s, MC.options.keyAttack);
        boolean dug = until(() -> on(() -> s.client().world().getBlockState(dirt).isAir()), 5_000, "掘る");
        int took = on(() -> s.client().player().tickCount) - from;
        doing(() -> s.script(Body.Keys.NONE));
        result(dug && both(s, dirt, BlockState::isAir) && took >= 14 && took <= 20, "素手で土を掘る（本物は 15 刻み）", took);
        doing(() -> s.script(new Body.Keys(true, false, false, false, false, false, false)));
        until(() -> on(() -> count(s.client().player().getInventory(), Items.DIRT)) == 1, 4_000, "拾う");
        doing(() -> s.script(Body.Keys.NONE));
        result(on(() -> count(s.client().player().getInventory(), Items.DIRT)) == 1 && server(() -> count(me().getInventory(), Items.DIRT)) == 1, "落ちた土を拾う（両側の持ち物）");

        as("tp @s 0.5 " + Y + " 0.5 0 0");
        sleep(200);
        hold(s, Items.DIRT);
        BlockPos floor = new BlockPos(1, Y - 1, 3);
        look(s, floor, 0, 0.5, 0);
        press(s, MC.options.keyUse);
        result(both(s, floor.above(), b -> b.is(Blocks.DIRT)) && server(() -> count(me().getInventory(), Items.DIRT)) == 0 && on(() -> count(s.client().player().getInventory(), Items.DIRT)) == 0,
                "土を置く（両側のブロックと持ち物）");
        shot("inner-after-place");

        as("give @s minecraft:diamond_pickaxe");
        command(NAMED + "run setblock 0 " + Y + " 3 minecraft:stone");
        both(s, dirt, b -> b.is(Blocks.STONE));
        hold(s, Items.DIAMOND_PICKAXE);
        look(s, dirt, 0, 0, 0);
        int at = on(() -> s.client().player().tickCount);
        doing(() -> s.script(new Body.Keys(false, false, false, false, false, false, false, true, false)));
        press(s, MC.options.keyAttack);
        until(() -> on(() -> s.client().world().getBlockState(dirt).isAir()), 5_000, "石を掘る");
        int stone = on(() -> s.client().player().tickCount) - at;
        doing(() -> s.script(Body.Keys.NONE));
        result(both(s, dirt, BlockState::isAir) && stone >= 10 && stone <= 13, "ダイヤのツルハシで石を掘る（本物は、前に掘った後の間 5 刻みと、6 刻み）", stone);
        result(until(() -> server(() -> me().getMainHandItem().getDamageValue()) == 1, 2_000, "耐久"), "ツルハシの耐久が 1 減る");
    }

    /** 手に持つ物（本物の画面と中のワールドで、同じ順に撮る）。 */
    private static final List<String> HELD = List.of("air", "diamond_sword", "grass_block", "golden_pickaxe[enchantments={levels:{\"minecraft:efficiency\":1}}]", "shield");

    /** 本物の手。外の人に同じ物を持たせて空を見上げる。 */
    private static void hands() {
        command("time set 6000", "weather clear", "gamemode creative @a", "execute as @a at @s run tp @s ~ 200 ~ 0 -60", "effect clear @a");
        doing(() -> {
            MC.options.hideGui = false;
            MC.player.getAbilities().flying = true;
            MC.player.onUpdateAbilities();
            MC.player.setDeltaMovement(0, 0, 0);
        });
        for (int i = 0; i < HELD.size(); i++) {
            command("item replace entity @a weapon.mainhand with " + HELD.get(i));
            sleep(1200);
            shot("hand" + i + "-real");
            for (int k = 1; i == 3 && k < 4; k++) {
                sleep(3000);
                shot("hand3-real" + k);
            }
        }
        command("gamemode spectator @a", "clear @a");
    }

    /** モブ・アイテム・手・ひび・枠線・パーティクル・音を、中のワールドで出す。 */
    private static void things(McWorldScreen s) {
        stage(s);
        doing(() -> MC.options.hideGui = false);
        doing(s::bare);
        as("gamemode creative @s");
        as("tp @s 0.5 " + Y + " 0.5 0 -60");
        for (int i = 0; i < HELD.size(); i++) {
            as("item replace entity @s weapon.mainhand with " + HELD.get(i));
            sleep(1200);
            shot("hand" + i + "-ours");
            for (int k = 1; i == 3 && k < 4; k++) { // 付呪の輝きの帯が動く
                sleep(3000);
                shot("hand3-ours" + k);
            }
        }
        as("item replace entity @s weapon.mainhand with air");
        as("gamemode survival @s");
        as("tp @s 0.5 " + Y + " 0.5 0 20");
        BlockPos stone = new BlockPos(0, Y, 3);
        command(NAMED + "run setblock 0 " + Y + " 3 minecraft:stone", NAMED + "run summon item 2 " + Y + " 4 {Item:{id:\"diamond\",count:3},PickupDelay:32767}",
                NAMED + "run summon cow -2 " + Y + " 5 {NoAI:1b,Rotation:[180f,0f],CustomName:'\"うし\"',CustomNameVisible:1b}", NAMED + "run setblock 3 " + Y + " 6 minecraft:chest[facing=north]",
                NAMED + "run setblock -4 " + Y + " 6 minecraft:campfire");
        both(s, stone, b -> b.is(Blocks.STONE));
        look(s, stone, 0, 0.3, 0);
        sleep(600);
        shot("inner-outline");
        int sounds = on(() -> s.client().sounds().asked());
        var volume = MC.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER);
        doing(() -> volume.set(0.004)); // 0 だと鳴らし始めない
        doing(() -> s.script(new Body.Keys(false, false, false, false, false, false, false, true, false)));
        press(s, MC.options.keyAttack);
        sleep(2500);
        shot("inner-crack");
        var heard = on(() -> s.client().sounds().heard());
        int parts = on(() -> s.client().particles());
        result(on(() -> s.client().sounds().asked()) - sounds >= 5 && heard.stream().anyMatch(v -> v.z < -1 && v.z > -5 && Math.abs(v.x) < 2), "石を叩く音が、目の前から鳴る", heard);
        result(parts > 0, "叩いた所から破片が飛ぶ", parts);
        doing(() -> {
            volume.set(0.0);
            s.script(Body.Keys.NONE);
        });
        command(NAMED + "run setblock 0 " + Y + " 3 minecraft:air");
        look(s, new BlockPos(-2, Y, 5), 0, 0.5, 0);
        command(NAMED + "run damage @e[type=cow,name=\"うし\",limit=1] 1 minecraft:generic");
        result(until(() -> on(() -> {
            for (var e : s.client().world().entitiesForRendering()) {
                if (!(e instanceof net.minecraft.world.entity.animal.Cow cow) || cow.hurtTime == 0 || !cow.hasCustomName()) continue; // 地上の、別の牛ではない
                cow.hurtTime = 100; // 赤いのは 0.5 秒だけなので、撮り終わるまで延ばす
                return true;
            }
            return false;
        }), 3_000, "傷つく"), "牛が傷つく（赤くなる絵は inner-cow）");
        shot("inner-cow");
        look(s, new BlockPos(3, Y, 6), 0, 0, 0);
        as("tp @s 2.5 " + Y + " 3.5");
        look(s, new BlockPos(3, Y, 6), 0, 0, 0);
        // 使うと、画面が手前に出て蓋が見えない。開いた知らせだけが届いた形にして撮る
        BlockPos chest = new BlockPos(3, Y, 6);
        doing(() -> s.client().world().getBlockEntity(chest).triggerEvent(1, 1));
        result(until(() -> on(() -> ((net.minecraft.world.level.block.entity.ChestBlockEntity) s.client().world().getBlockEntity(chest)).getOpenNess(1)) > 0.95, 3_000, "蓋"), "チェストの蓋が開く");
        shot("inner-chest-open");
        result(on(() -> s.view().things().counts()).contains("描けない") == false, "描けない種類が無い", on(() -> s.view().things().counts()));
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        command(NAMED + "run fill -2 " + Y + " -2 2 " + (Y + 3) + " 3 minecraft:water");
        sleep(1200);
        shot("inner-water");
        command(NAMED + "run fill -12 " + Y + " -12 12 " + (Y + 6) + " 24 minecraft:air", NAMED + "run setblock 0 " + Y + " 0 minecraft:fire");
        sleep(700);
        shot("inner-fire");
        command(NAMED + "run setblock 0 " + Y + " 0 minecraft:air", NAMED + "run fill 0 " + Y + " 0 0 " + (Y + 1) + " 0 minecraft:stone");
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        sleep(250);
        shot("inner-wall");
        McWorld.LOG.info("[inner] 壁の中: 目 {}、ブロック {}", on(() -> s.client().player().getEyePosition()), on(() -> s.client().world().getBlockState(new BlockPos(0, Y + 1, 0))));
        command(NAMED + "run fill 0 " + Y + " 0 0 " + (Y + 1) + " 0 minecraft:air", NAMED + "run kill @e[type=!player]");
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        result(rain(s, true), "中のワールドに雨が降る", on(() -> s.client().world().getRainLevel(1)), on(() -> s.client().world().getBiome(s.client().player().blockPosition()).getRegisteredName()));
        shot("inner-rain");
        rain(s, false);
        as("gamemode survival @s");
    }

    private static String text(double v) { return String.format(Locale.ROOT, "%.3f", v); }

    static double speed(Playing s, Body.Keys keys) {
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        sleep(300);
        doing(() -> s.script(keys));
        sleep(700);
        double[] a = on(() -> new double[] {s.client().player().getZ(), s.client().player().tickCount});
        sleep(1200);
        double[] b = on(() -> new double[] {s.client().player().getZ(), s.client().player().tickCount});
        doing(() -> s.script(Body.Keys.NONE));
        sleep(300);
        return (b[0] - a[0]) / (b[1] - a[1]) * 20;
    }

    /** レッドストーン・水・落ちる砂・容れ物。全て本物の規則に任せ、両側の結果だけを見る。 */
    private static void machines(McWorldScreen s) {
        stage(s);
        as("clear @s");
        for (String item : List.of("lever", "water_bucket", "sand", "chest", "oak_sapling", "bone_meal 64")) as("give @s minecraft:" + item);
        sleep(300);
        command(NAMED + "run setblock 2 " + Y + " 3 minecraft:piston[facing=up]", NAMED + "run setblock 2 " + (Y + 1) + " 3 minecraft:red_wool", NAMED + "run setblock 1 " + Y + " 3 minecraft:redstone_block",
                NAMED + "run setblock 1 " + Y + " 3 minecraft:stone");
        BlockPos stone = new BlockPos(1, Y, 3), lever = stone.above();
        both(s, stone, b -> b.is(Blocks.STONE));
        hold(s, Items.LEVER);
        look(s, stone, 0, 0.45, 0);
        press(s, MC.options.keyUse);
        boolean put = both(s, lever, b -> b.is(Blocks.LEVER));
        look(s, lever, 0, -0.35, 0);
        press(s, MC.options.keyUse);
        boolean on = both(s, lever, b -> b.is(Blocks.LEVER) && b.getValue(BlockStateProperties.POWERED));
        result(put && on && both(s, new BlockPos(2, Y + 2, 3), b -> b.is(Blocks.RED_WOOL)), "レバーを置いて引くと、ピストンが羊毛を押す", put, on);

        BlockPos under = new BlockPos(3, Y - 1, 1);
        hold(s, Items.SAND);
        look(s, under, 0, 0.5, 0);
        press(s, MC.options.keyUse);
        boolean sand = both(s, under.above(), b -> b.is(Blocks.SAND));
        command(NAMED + "run fill 3 " + (Y - 4) + " 1 3 " + (Y - 4) + " 1 minecraft:stone", NAMED + "run setblock 3 " + (Y - 1) + " 1 minecraft:air");
        result(sand && both(s, under.below(2), b -> b.is(Blocks.SAND)), "砂の下を抜くと落ちる");

        BlockPos box = new BlockPos(0, Y - 1, 2);
        hold(s, Items.CHEST);
        look(s, box, 0, 0.5, 0);
        press(s, MC.options.keyUse);
        boolean chest = both(s, box.above(), b -> b.is(Blocks.CHEST));
        look(s, box.above(), 0, 0, 0);
        press(s, MC.options.keyUse);
        boolean opened = until(() -> on(() -> s.client().screen() instanceof ContainerScreen), 3_000, "チェスト");
        doing(() -> s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        result(chest && opened && until(() -> server(() -> me().containerMenu == me().inventoryMenu), 3_000, "チェストを閉じる") && on(() -> s.client().screen() == null && MC.screen == s), "チェストを置いて開け、Esc で閉じる");

        command(NAMED + "run setblock -2 " + (Y - 1) + " 1 minecraft:dirt");
        BlockPos soil = new BlockPos(-2, Y - 1, 1);
        both(s, soil, b -> b.is(Blocks.DIRT));
        hold(s, Items.OAK_SAPLING);
        look(s, soil, 0, 0.5, 0);
        press(s, MC.options.keyUse);
        boolean sapling = both(s, soil.above(), b -> b.is(Blocks.OAK_SAPLING));
        hold(s, Items.BONE_MEAL);
        for (int i = 0; i < 60 && !on(() -> s.client().world().getBlockState(soil.above()).is(Blocks.OAK_LOG)); i++) {
            look(s, soil.above(), 0, -0.2, 0);
            press(s, MC.options.keyUse);
            sleep(100);
        }
        result(sapling && both(s, soil.above(), b -> b.is(Blocks.OAK_LOG)), "苗木に骨粉をやると木になる");

        BlockPos pool = new BlockPos(-2, Y - 1, 3);
        hold(s, Items.WATER_BUCKET);
        look(s, pool, 0, 0.5, 0);
        press(s, MC.options.keyUse);
        result(both(s, pool.above(), b -> b.is(Blocks.WATER)) && both(s, pool.above().west(2), b -> b.is(Blocks.WATER)), "水を流すと広がる");
        sleep(1500);
        shot("inner-machines");
    }

    /** ゾンビに倒され、中の初めの場所で復活する。外のプレイヤーは何も起きない。 */
    private static void death(McWorldScreen s) {
        stage(s);
        world(18000, false, Difficulty.HARD);
        double health = on(() -> MC.player.getHealth());
        var old = on(() -> s.client().player());
        for (int i = 0; i < 4; i++) command(NAMED + "run summon minecraft:zombie " + (i - 1) + " " + Y + " 4");
        boolean seen = until(() -> on(() -> s.client().world().getEntityCount()) >= 5, 3_000, "ゾンビが見える");
        boolean hurt = until(() -> on(() -> s.client().player().getHealth()) < 20, 20_000, "襲われる");
        boolean shown = until(() -> on(() -> s.client().screen() instanceof DeathScreen), 40_000, "死亡の画面");
        sleep(1500); // ボタンは 1 秒押せない
        shot("inner-death");
        boolean stays = on(() -> s.client().screen() instanceof DeathScreen);
        DeskCheck.button(s, 0);
        boolean back = until(() -> on(() -> s.client().player() != old && s.client().player().getHealth() == 20 && s.client().screen() == null), 10_000, "復活");
        sleep(1000);
        result(seen && hurt, "ゾンビが見えて、襲ってくる");
        result(shown && stays, "倒されると死亡の画面が出て、押すまで待つ");
        result(back && server(() -> me().level() == InnerWorld.level() && me().isAlive()) && server(() -> !MC.getSingleplayerServer().getPlayerList().getPlayers().contains(me())),
                "ボタンで中のワールドに復活する。一覧にも載らない", on(() -> s.client().player().position()));
        result(on(() -> MC.player.getHealth()) == health && on(() -> MC.screen == s), "外のプレイヤーと画面はそのまま");
        command(NAMED + "run kill @e[type=minecraft:zombie]");
        until(() -> on(() -> s.view().settled()), 30_000, "復活した所の形");
    }

    /** 死んだまま出て入り直すと（本物と同じく、塊は届かない）、死亡の画面から復活できる。 */
    private static McWorldScreen rejoin(McWorldScreen before) {
        as("kill @s");
        until(() -> on(() -> before.client().screen() instanceof DeathScreen), 5_000, "死亡の画面");
        sleep(1500); // サーバーが、死んだプレイヤーを片付けるまで
        close();
        McWorldScreen s = open();
        boolean shown = until(() -> on(() -> s.client().screen() instanceof DeathScreen), 10_000, "入り直した後の死亡の画面");
        sleep(1500);
        shot("inner-death-again");
        DeskCheck.button(s, 0);
        boolean back = until(() -> on(() -> s.client().player().getHealth() == 20 && s.client().screen() == null), 10_000, "復活");
        if (back) unhurt(s);
        result(shown && back && settle(s, 20_000, "復活した所の形"), "死んだまま入り直しても、死亡の画面から復活して、周りが見える");
        return s;
    }

    // ------------------------------------------------------------------ ポータル

    /** 訪れた次元の、クライアントとサーバーのワールド（閉じた後に残っていないかを {@link #keep} が見る）。 */
    private static final List<WeakReference<Level>> VISITED = new ArrayList<>();
    /** 中のワールドに入る前の、外のネザーとエンドのファイル。 */
    private static Map<String, String> far = Map.of();

    private static ResourceKey<Level> where(Playing s) { return on(() -> s.client().world().dimension()); }

    /** 次元を移り、着いた所の形が揃うまで待つ。 */
    private static boolean arrive(Playing s, ResourceKey<Level> name, long most) {
        long t0 = System.currentTimeMillis();
        boolean moved = until(() -> on(() -> s.client().world().dimension() == name && s.client().player().level() == s.client().world()), most, name.location() + " へ移る");
        long t1 = System.currentTimeMillis();
        if (on(() -> s.client().screen() instanceof net.minecraft.client.gui.screens.ReceivingLevelScreen)) {
            frames(4);
            shot("inner-loading-" + name.location().getPath());
        }
        boolean shown = moved && settle(s, 90_000, name.location() + " の形") && until(() -> on(() -> s.client().screen() == null), 35_000, "読み込みの画面が閉じる");
        McWorld.LOG.info("[inner] {} へ: 移るまで {} ms、形が揃うまで {} ms、場所 {}、塊 {}、外の次元の塊 {}", name.location(), t1 - t0, System.currentTimeMillis() - t1, on(() -> s.client().player().position()),
                on(() -> s.client().world().getChunkSource().getLoadedChunksCount()), outerChunks());
        VISITED.add(on(() -> new WeakReference<>(s.client().world())));
        VISITED.add(server(() -> new WeakReference<>(me().level())));
        return shown && server(() -> me().level() instanceof InnerLevel l && l.dimension() == name);
    }

    private static List<Integer> outerChunks() { return server(() -> Stream.of(Level.NETHER, Level.END).map(MC.getSingleplayerServer()::getLevel).map(l -> l.getChunkSource().getLoadedChunksCount()).toList()); }

    /** 中のプレイヤーのいる次元で、中の人の周りの {@code block} を探す。 */
    private static BlockPos find(Block block, int around, int high) {
        return server(() -> BlockPos.findClosestMatch(me().blockPosition(), around, high, p -> me().level().getBlockState(p).is(block)).map(BlockPos::immutable).orElse(null));
    }

    private static String middle(BlockPos at) { return String.format(Locale.ROOT, "%.1f %.1f %.1f", at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5); }

    /** ネザーとエンドへ行って戻る。外のワールドの描画・画面・ネザー・エンドは、そのまま。 */
    private static void doors(McWorldScreen s) throws IOException {
        stage(s);
        var level = on(() -> MC.level);
        List<Integer> outer = outerChunks();
        as("effect give @s minecraft:resistance infinite 4");
        as("effect give @s minecraft:fire_resistance infinite 0 true");
        command(NAMED + "run fill 3 " + Y + " 3 6 " + (Y + 4) + " 3 minecraft:obsidian", NAMED + "run fill 4 " + (Y + 1) + " 3 5 " + (Y + 3) + " 3 minecraft:air");
        // ポータルが遠くにできる地形だと、戻るときに元のポータルが探す範囲（128 ブロック）から外れ、本物でも新しいポータルが建つ
        server(() -> {
            InnerWorld.level().owner().guard(() -> {
                InnerLevel nether = InnerWorld.level().owner().levels().get(Level.NETHER);
                for (BlockPos p : BlockPos.betweenClosed(-3, 119, -3, 3, 125, 3)) nether.setBlockAndUpdate(p, (p.getY() == 119 ? Blocks.NETHERRACK : Blocks.AIR).defaultBlockState());
            });
            return null;
        });
        as("clear @s");
        as("give @s minecraft:flint_and_steel");
        sleep(300);
        hold(s, Items.FLINT_AND_STEEL);
        BlockPos sill = new BlockPos(4, Y, 3);
        as("tp @s 4.5 " + Y + " 0.5 0 0");
        sleep(300);
        look(s, sill, 0, 0.45, 0);
        press(s, MC.options.keyUse);
        result(both(s, sill.above(), b -> b.is(Blocks.NETHER_PORTAL)), "火打ち石で、ネザーのポータルが開く");
        as("tp @s 5 " + Y + " 0.5 0 0");
        sleep(800);
        shot("inner-portal");
        int sounds = on(() -> s.client().sounds().asked());
        as("tp @s 5 " + (Y + 1) + " 3.5 0 0");
        sleep(2500);
        shot("inner-portal-in"); // 歪みと、紫の絵
        boolean nether = arrive(s, Level.NETHER, 20_000);
        result(nether && on(() -> s.client().sounds().asked()) > sounds, "ポータルをくぐると、中のネザーに着く", on(() -> s.client().player().position()));
        frames(10);
        shot("inner-nether");
        BlockPos there = server(() -> me().blockPosition());
        for (int turn = 1; turn < 4; turn++) {
            as("tp @s ~ ~ ~ " + turn * 90 + " 10");
            sleep(700);
            shot("inner-nether" + turn);
        }
        result(on(() -> MC.level == level && MC.player.level() == level && MC.screen == s) && outerChunks().equals(outer), "外のワールドの描画と、外のネザー・エンドはそのまま", outer, outerChunks());
        weighed(s, "ネザーに立つ");

        // ポータルの外に出てから入り直すと、元のポータルに戻る
        as("tp @s ~ ~ ~2.5");
        sleep(1500);
        as("tp @s " + middle(there) + " 0 0");
        boolean back = arrive(s, Level.OVERWORLD, 20_000);
        result(back && on(() -> s.client().player().position()).distanceTo(sill.above().getBottomCenter()) < 3, "戻ると、元のポータルに出る", on(() -> s.client().player().position()));
        frames(5);
        shot("inner-portal-back");

        // 中のネザーにいるまま出て、入り直す
        as("tp @s 0.5 " + Y + " 0.5 0 0");
        sleep(500);
        as("tp @s 5 " + (Y + 1) + " 3.5 0 0");
        arrive(s, Level.NETHER, 20_000);
        as("tp @s ~ ~ ~2.5 0 10");
        sleep(500);
        turns(s, "ネザー");
        close();
        McWorldScreen again = open();
        result(where(again) == Level.NETHER && server(() -> me().level() instanceof InnerLevel l && l.dimension() == Level.NETHER), "ネザーで出ると、ネザーの続きから始まる", on(() -> again.client().player().position()));
        frames(5);
        shot("inner-nether-again");
        as("tp @s " + middle(there) + " 0 0");
        arrive(again, Level.OVERWORLD, 20_000);
        end(again);
        result(on(() -> MC.level == level && MC.screen == again) && outerChunks().equals(outer), "エンドから戻っても、外のワールドの描画と、外のネザー・エンドはそのまま", outer, outerChunks());
        close();
        ready(open = open());
    }

    /** {@link #doors} が開き直した画面。 */
    private static McWorldScreen open;

    /** エンドで竜に会い、倒して、出口から終わりの画面を通って戻る。 */
    private static void end(McWorldScreen s) {
        stage(s);
        as("effect give @s minecraft:resistance infinite 4");
        command(NAMED + "run fill -3 " + (Y - 1) + " 1 -3 " + (Y - 1) + " 1 minecraft:end_portal");
        sleep(500);
        turns(s, "ネザーから戻ったオーバーワールド");
        look(s, new BlockPos(-3, Y - 1, 1), 0, 0, 0);
        shot("inner-end-portal");
        as("tp @s -2.5 " + (Y - 0.5) + " 1.5 0 0");
        boolean there = arrive(s, Level.END, 20_000);
        result(there && on(() -> s.client().world().getBlockState(new BlockPos(100, 48, 0)).is(Blocks.OBSIDIAN)), "エンドのポータルで、中のエンドの足場に着く", on(() -> s.client().player().position()));
        turns(s, "エンド");
        boolean dragon = until(() -> server(() -> !((InnerLevel) me().level()).getDragons().isEmpty()), 60_000, "竜");
        as("gamemode creative @s");
        as("tp @s 60 90 0 90 10");
        doing(() -> {
            s.client().player().getAbilities().flying = true;
            s.client().player().onUpdateAbilities();
        });
        settle(s, 60_000, "島の形");
        frames(10);
        shot("inner-end");
        boolean seen = until(() -> on(() -> java.util.stream.StreamSupport.stream(s.client().world().entitiesForRendering().spliterator(), false).anyMatch(e -> e instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon)), 30_000, "竜が見える");
        for (int i = 0; i < 6; i++) { // 竜の方を向いて撮る
            server(() -> {
                var d = ((InnerLevel) me().level()).getDragons();
                if (!d.isEmpty()) me().lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, d.getFirst().position());
                return null;
            });
            sleep(300);
            shot("inner-dragon" + i);
            sleep(1200);
        }
        as("execute at @e[type=ender_dragon,limit=1] run tp @s ~12 ~2 ~12 facing entity @e[type=ender_dragon,limit=1]");
        sleep(150);
        shot("inner-dragon-near");
        result(dragon && seen && !on(() -> s.view().things().counts()).contains("描けない"), "竜がいる", on(() -> s.view().things().counts()));
        weighed(s, "エンドで竜の前");
        as("tp @s 0 100 20 180 30");
        command(NAMED + "as @e[name=" + Tunnel.inner(outer).getName() + "] in the_end run damage @e[type=ender_dragon,limit=1] 10000 minecraft:player_attack by @s");
        sleep(6000);
        shot("inner-dragon-dies");
        boolean open = until(() -> find(Blocks.END_PORTAL, 40, 100) != null, 120_000, "出口が開く");
        shot("inner-end-exit");
        BlockPos exit = open ? find(Blocks.END_PORTAL, 40, 100) : BlockPos.ZERO;
        as("gamemode survival @s");
        as("tp @s " + middle(exit) + " 0 0");
        boolean credits = until(() -> on(() -> s.client().screen() instanceof net.minecraft.client.gui.screens.WinScreen), 10_000, "終わりの画面");
        sleep(6000);
        shot("inner-credits");
        result(open && credits && on(() -> MC.screen == s), "竜を倒すと出口が開き、入ると終わりの画面が出る", exit);
        doing(() -> s.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        boolean home = arrive(s, Level.OVERWORLD, 20_000);
        result(home && server(() -> me().isAlive() && InnerWorld.level().owner().levels().get(Level.END).getDragonFight().hasPreviouslyKilledDragon()) && !server(() -> MC.getSingleplayerServer().getWorldData().endDragonFightData().dragonKilled()),
                "終わりの画面を閉じると、中のオーバーワールドに戻る。外の竜は倒れていない", on(() -> s.client().player().position()));
        frames(5);
        shot("inner-home");
        as("effect clear @s");
    }

    /** 見える範囲の全てのブロックが、サーバーとクライアントで同じか。 */
    private static void same(McWorldScreen s) {
        int[] seen = new int[2];
        List<String> where = new java.util.ArrayList<>();
        until(() -> {
            seen[0] = seen[1] = 0;
            where.clear();
            BlockPos at = on(() -> s.client().player().blockPosition());
            int bottom = on(() -> s.client().world().getMinBuildHeight()), top = on(() -> s.client().world().getMaxBuildHeight());
            for (int cx = -3; cx <= 3; cx++) for (int cz = -3; cz <= 3; cz++) {
                int x0 = (at.getX() >> 4) + cx << 4, z0 = (at.getZ() >> 4) + cz << 4;
                int[] a = server(() -> states(InnerWorld.level(), x0, z0, bottom, top)), b = on(() -> states(s.client().world(), x0, z0, bottom, top));
                for (int i = 0; i < a.length; i++) {
                    if (a[i] == b[i] || grown(Block.stateById(a[i]), Block.stateById(b[i]))) continue;
                    seen[1]++;
                    if (where.size() < 4) where.add("塊 " + (x0 >> 4) + "," + (z0 >> 4) + " の " + i + " 番: " + net.minecraft.world.level.block.Block.stateById(a[i]) + " / " + net.minecraft.world.level.block.Block.stateById(b[i]));
                }
                seen[0] += a.length;
            }
            return seen[1] == 0;
        }, 5_000, "両側の一致");
        result(seen[1] == 0, "両側のブロック（7×7 塊）の違い", seen[1] + " / " + seen[0], where);
    }

    /** サトウキビとサボテンの育ち具合か、火の燃え具合だけの違いか。Minecraft は、これをクライアントへ送らない。 */
    private static boolean grown(BlockState a, BlockState b) { return a.getBlock() == b.getBlock() && (a.is(Blocks.SUGAR_CANE) || a.is(Blocks.CACTUS) || a.is(Blocks.FIRE)); }

    private static int[] states(Level level, int x0, int z0, int bottom, int top) {
        int[] out = new int[16 * 16 * (top - bottom)];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int n = 0;
        for (int y = bottom; y < top; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) out[n++] = Block.getId(level.getBlockState(p.set(x0 + x, y, z0 + z)));
        return out;
    }

    // ------------------------------------------------------------------ 重さ

    private static double tickMillis() { return MC.getSingleplayerServer().getAverageTickTimeNanos() / 1e6; }

    /** 6 秒動かし、サーバーの刻みと、描画のスレッドの中の処理の時間を見る。 */
    private static void weigh(McWorldScreen s, double idle) {
        stage(s);
        McWorld.LOG.info("[inner] 重さ 中のワールドの前: サーバーの刻み 平均 {} ms", text(idle));
        weighed(s, "立つ");
        doing(() -> s.script(new Body.Keys(true, false, false, false, true, false, true)));
        weighed(s, "走る");
        doing(() -> s.script(Body.Keys.NONE));
    }

    private static void weighed(Playing s, String what) {
        sleep(500);
        InnerWorld.Cost a = server(InnerWorld::cost);
        long n = on(() -> s.client().nanos()), f = on(() -> (long) MC.getFps()), t0 = System.nanoTime();
        sleep(6000);
        InnerWorld.Cost b = server(InnerWorld::cost);
        double sec = (System.nanoTime() - t0) / 1e9, ticks = b.ticks() - a.ticks();
        McWorld.LOG.info("[inner] 重さ {}: サーバーの刻み 平均 {} ms、うち中のワールド {} ms、刻みの合間の塊の仕事 {} ms/刻み。クライアントの中の処理 {} ms/秒（{} fps）。下り {} KB/秒、上り {} KB/秒", what, text(tickMillis()),
                text((b.nanos() - a.nanos()) / 1e6 / ticks), text((b.chunks() - a.chunks()) / 1e6 / ticks), text((on(() -> s.client().nanos()) - n) / 1e6 / sec), f, text((b.down() - a.down()) / 1024.0 / sec),
                text((b.up() - a.up()) / 1024.0 / sec));
    }

    /** 中のワールドだけの天気を替え、替わり切るのを待つ（{@code /weather} は外のワールドの天気を替える）。ワールドの種によらず降るように、台の周りを平原にする。 */
    private static boolean rain(McWorldScreen s, boolean on) {
        if (on) command(NAMED + "run fillbiome -16 " + (Y - 7) + " -16 15 " + (Y + 24) + " 15 minecraft:plains");
        server(() -> {
            InnerWorld.level().setWeatherParameters(on ? 0 : 6000, on ? 6000 : 0, on, false);
            return null;
        });
        return until(() -> on(() -> s.client().world().getRainLevel(1) > 0.95 == on && (!on || s.client().world().getBiome(s.client().player().blockPosition()).is(net.minecraft.world.level.biome.Biomes.PLAINS))), 15_000, "雨");
    }

    /** モブ 40 体（鎧つき）が見える所と、そこに雨が降るときの時間。 */
    private static void crowd(McWorldScreen s) {
        stage(s);
        sleep(1000);
        stage(s);
        String[] kinds = {"cow", "zombie", "skeleton", "sheep"};
        for (int i = 0; i < 40; i++) command(NAMED + "run summon " + kinds[i % 4] + " " + (i % 8 * 2 - 7) + " " + Y + " " + (5 + i / 8 * 2) + " {NoAI:1b,Silent:1b,Rotation:[180f,0f],ArmorItems:[{},{},{id:\"iron_chestplate\",count:1},{id:\"iron_helmet\",count:1}]}");
        settle(s, 45_000, "台の形");
        sleep(1500);
        McWorldCheck.Times t = new McWorldCheck.Times("モブ 40 体の前に立つ");
        McWorldCheck.phase(null, 3000, s, Body.Keys.NONE, 0);
        McWorldCheck.phase(t, 10_000, s, Body.Keys.NONE, 0);
        shot("inner-mobs");
        result(on(() -> s.view().things().counts()).startsWith("エンティティ 40"), "モブ 40 体を描く", on(() -> s.view().things().counts()));
        McWorld.LOG.info("[inner] 絵の読み戻し: {}", on(() -> s.view().things().pictures()));
        result(rain(s, true), "モブの所に雨が降る");
        McWorldCheck.Times wet = new McWorldCheck.Times("モブ 40 体の前に立つ・雨");
        McWorldCheck.phase(wet, 8000, s, Body.Keys.NONE, 0);
        shot("inner-mobs-rain");
        rain(s, false);
        command(NAMED + "run kill @e[type=!player]");
        McWorld.LOG.info("[inner] 時間（ms。描画のスレッド）\n{}{}", t.rows(), wet.rows());
    }

    /** 描画のスレッドの時間。段 1 の {@code perf} と同じ測り方で、地形を作りながら動く。 */
    private static void perf(McWorldScreen s) throws IOException {
        world(6000, false, Difficulty.NORMAL);
        as("gamemode creative @s");
        var from = on(() -> s.client().player().position());
        McWorldCheck.Times[] t = {new McWorldCheck.Times("立つ"), new McWorldCheck.Times("歩く・走る・見回す"), new McWorldCheck.Times("飛ぶ")};
        for (int round = 0; round <= 2; round++) { // 最初の 1 回は暖機
            boolean count = round > 0;
            as(String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f 0 10", from.x, from.y, from.z));
            settle(s, 45_000, "初めの場所の形");
            McWorldCheck.phase(count ? t[0] : null, 2000, s, Body.Keys.NONE, 0);
            McWorldCheck.phase(count ? t[1] : null, 6000, s, new Body.Keys(true, false, false, false, true, false, true), 0.25f);
            as("tp @s ~ ~25 ~ 0 15");
            sleep(300);
            doing(() -> {
                s.client().player().getAbilities().flying = true;
                s.client().player().onUpdateAbilities();
            });
            McWorldCheck.phase(count ? t[2] : null, 5000, s, new Body.Keys(true, false, false, false, false, false, true), 0.35f);
        }
        StringBuilder text = new StringBuilder("中のワールド・" + on(() -> MC.getWindow().getWidth() + "x" + MC.getWindow().getHeight()) + "・見える塊 " + on(() -> s.view().radius) + "（ms。描画のスレッド）\n");
        for (McWorldCheck.Times each : t) text.append(each.rows());
        Files.writeString(Path.of("mcworld", "perf-inner.txt"), text);
        McWorld.LOG.info("[inner] 時間 {}", text);
        doing(() -> s.script(Body.Keys.NONE));
        as("gamemode survival @s");
    }

    /** 遠くへ移ると、そこの塊が届き、元の塊は下りる。外のプレイヤーは動かない。 */
    private static void far(McWorldScreen s) {
        int before = server(() -> InnerWorld.level().getChunkSource().getLoadedChunksCount());
        as("gamemode spectator @s"); // 塊が届くまで落ちない
        long t0 = System.currentTimeMillis();
        as("tp @s 3000.5 " + Y + " 3000.5 0 30");
        until(() -> on(() -> s.client().player().getX() > 2900 && s.client().ready() && s.view().settled()), 120_000, "遠くの形");
        long t1 = System.currentTimeMillis();
        boolean less = until(() -> server(() -> !InnerWorld.level().hasChunk(0, 0)), 30_000, "元の塊が下りる");
        result(less, "3000 ブロック先へ移ると、塊が入れ替わる", (t1 - t0) + " ms", before + " → " + server(() -> InnerWorld.level().getChunkSource().getLoadedChunksCount()) + " 塊");
        frames(10);
        shot("inner-far");
        as("gamemode survival @s");
    }

    // ------------------------------------------------------------------ 専用サーバー

    static void join(String address) {
        doing(() -> ConnectScreen.startConnecting(new TitleScreen(), MC, ServerAddress.parseString(address), new ServerData(address, address, ServerData.Type.OTHER), false, null));
        if (!until(() -> on(() -> MC.level != null && MC.player != null && MC.screen == null), 60_000, "専用サーバー")) throw new IllegalStateException("つながらない: " + on(() -> String.valueOf(MC.screen)));
        frames(20);
    }

    /** 別に動かした専用サーバー（{@code gradlew runMcworldServer}）につなぎ、画面の側だけで歩く・掘る・拾う・置く・チェストを使う・話す・入り直す（{@code -Dmcworld.check=remote}）。 */
    static void remote(String address) {
        join(address);
        long t0 = System.currentTimeMillis();
        McWorldScreen s = open();
        McWorld.LOG.info("[inner] 専用サーバー: 開いてから全ての形が出るまで {} ms、場所 {}、見える塊 {}", System.currentTimeMillis() - t0, on(() -> s.client().player().position()), on(() -> s.view().radius));
        doing(() -> MC.getConnection().sendCommand(NAMED + "as @e[name=" + Tunnel.inner(outer).getName() + "] at @s align xz run tp @s ~0.5 ~1 ~0.5")); // ブロックの真ん中に立つ
        sleep(1500);
        until(() -> on(() -> s.client().player().onGround()), 5_000, "着地");
        BlockPos under = on(() -> s.client().player().getOnPos());
        // 砂や葉の上に出ることもあるので、いつも土が取れるようにする
        doing(() -> MC.getConnection().sendCommand(NAMED + "run setblock " + under.getX() + " " + under.getY() + " " + under.getZ() + " minecraft:grass_block"));
        until(() -> on(() -> s.client().world().getBlockState(under).is(Blocks.GRASS_BLOCK)), 5_000, "草ブロック");
        BlockState ground = on(() -> s.client().world().getBlockState(under));
        look(s, under, 0, 0.45, 0);
        doing(() -> s.script(new Body.Keys(false, false, false, false, false, false, false, true, false)));
        press(s, MC.options.keyAttack);
        boolean dug = until(() -> on(() -> s.client().world().getBlockState(under).isAir()), 10_000, "掘る");
        doing(() -> s.script(Body.Keys.NONE));
        // 上に生えていた草の種なども拾うので、土を選んで持つ
        boolean got = until(() -> on(() -> {
            var bag = s.client().player().getInventory();
            int slot = bag.findSlotMatchingItem(new net.minecraft.world.item.ItemStack(Blocks.DIRT));
            if (slot < 0 || slot > 8) return false;
            bag.selected = slot;
            return true;
        }), 5_000, "拾う");
        int had = on(() -> s.client().player().getInventory().countItem(Blocks.DIRT.asItem()));
        sleep(700); // 認められなければ、この間にサーバーが戻す
        result(dug && got && on(() -> s.client().world().getBlockState(under).isAir()), "専用サーバー: 足元を掘って拾う", ground.getBlock(), on(() -> s.client().player().getInventory().getSelected()));
        until(() -> on(() -> s.client().player().onGround()), 5_000, "着地");
        double floor = on(() -> s.client().player().getY());
        doing(() -> {
            s.client().player().setXRot(90);
            s.script(new Body.Keys(false, false, false, false, true, false, false, false, true)); // 跳びながら足元に置く
        });
        boolean put = until(() -> on(() -> s.client().player().getInventory().countItem(Blocks.DIRT.asItem())) < had, 5_000, "置く");
        doing(() -> s.script(Body.Keys.NONE));
        sleep(1000);
        until(() -> on(() -> s.client().player().onGround()), 5_000, "着地");
        double top = on(() -> s.client().player().getY());
        BlockState placed = on(() -> s.client().world().getBlockState(s.client().player().getOnPos()));
        result(put && placed.is(Blocks.DIRT) && top > floor + 0.9, "専用サーバー: 跳んで足元に置く", floor, top, placed.getBlock());
        double ran = 0;
        for (int turn = 0; turn < 4 && ran < 3; turn++) { // 壁なら、別の向きへ
            float yaw = turn * 90;
            var from = on(() -> s.client().player().position());
            doing(() -> {
                s.client().player().setYRot(yaw);
                s.client().player().setXRot(0);
                s.script(new Body.Keys(true, false, false, false, true, false, true));
            });
            sleep(2500);
            doing(() -> s.script(Body.Keys.NONE));
            sleep(800);
            ran = Math.max(ran, on(() -> s.client().player().position()).distanceTo(from));
        }
        result(ran > 3, "専用サーバー: 走って跳ぶ", ran);
        shot("inner-remote");
        DeskCheck.wire(s);
        GateCheck.wire(s);
        wire(s);
        var to = on(() -> s.client().player().position());
        doing(() -> MC.setScreen(null));
        sleep(4000);
        GateCheck.wireOutside();
        McWorldScreen again = open();
        result(on(() -> again.client().player().position()).distanceTo(to) < 0.1, "専用サーバー: 入り直すと続きから", on(() -> again.client().player().position()));
        doing(() -> MC.setScreen(null));
        sleep(3000);
        if (only("served")) ShelfCheck.served();
        if (System.getProperty("mcworld.join") == null) { // 試し用のサーバーは、ここで止める
            doing(() -> MC.getConnection().sendCommand("stop"));
            until(() -> on(() -> MC.level == null), 30_000, "サーバーが止まる");
        }
        McWorldCheck.leave();
        McWorld.LOG.info("[inner] 終わり: 否 {} 件", bad);
    }

    /** 専用サーバー越しに、中のネザーへ移って戻る。サーバーの中身は見られないので、画面の側だけで確かめる。 */
    private static void wire(McWorldScreen s) {
        var home = on(() -> s.client().player().position());
        String me = NAMED + "as @e[name=" + Tunnel.inner(outer).getName() + "] in ";
        doing(() -> MC.getConnection().sendCommand(me + "the_nether run tp @s 8.5 128 8.5")); // 天井の岩盤の上
        boolean there = until(() -> where(s) == Level.NETHER, 30_000, "ネザーへ移る") && settle(s, 60_000, "ネザーの形");
        shot("inner-remote-nether");
        result(there && on(() -> MC.level.dimension() == Level.OVERWORLD && s.client().world().getBlockState(new BlockPos(8, 127, 8)).is(Blocks.BEDROCK)), "専用サーバー: 中のネザーへ移る。外の人はそのまま", on(() -> s.client().player().position()));
        doing(() -> MC.getConnection().sendCommand(me + "overworld run tp @s " + String.format(Locale.ROOT, "%.3f %.3f %.3f", home.x, home.y, home.z)));
        boolean back = until(() -> where(s) == Level.OVERWORLD, 30_000, "戻る") && settle(s, 60_000, "戻った所の形");
        result(back && until(() -> on(() -> s.client().player().onGround()), 5_000, "着地") && on(() -> s.client().player().position()).distanceTo(home) < 0.1, "専用サーバー: 戻る", on(() -> s.client().player().position()));
    }

    // ------------------------------------------------------------------ 保存と漏れ

    private static void keep(McWorldScreen s) throws IOException {
        var level = on(() -> MC.level);
        var player = on(() -> MC.player);
        var at = on(() -> player.position());
        as("clear @s");
        as("give @s minecraft:emerald 7");
        as("tp @s 3000.5 " + (Y - 2) + " 3000.5 45 10");
        until(() -> server(() -> InnerWorld.level().hasChunk(187, 187)), 60_000, "遠くの塊");
        command(NAMED + "run setblock 3000 " + (Y - 3) + " 3000 minecraft:gold_block");
        world(13000, false, Difficulty.NORMAL);
        command("time set 1000"); // 外の命令は、中の時刻を変えない
        as("tp @s 3000.5 " + (Y - 2) + " 3000.5 45 10");
        sleep(500);
        BlockPos gold = new BlockPos(3000, Y - 3, 3000);
        String dropped = on(() -> InnerClient.dropped().toString());
        close();
        result(on(() -> MC.level == level && MC.player == player && player.position().equals(at) && MC.screen == null && MC.gameMode != null && MC.getCameraEntity() == player), "閉じると、外のワールドの元の所に戻る");
        McWorld.LOG.info("[inner] 見せられずに捨てた物 {}", dropped);
        List<WeakReference<Level>> gone = new ArrayList<>(VISITED);
        McWorldScreen again = open();
        gone.add(on(() -> new WeakReference<>(again.client().world())));
        List<WeakReference<Object>> parts = on(() -> java.util.stream.Stream.of(again.client(), again.view(), again.client().player(), again.client().player().connection, again.view().body, again.client().world().getChunkSource())
                .map(o -> new WeakReference<Object>(o)).toList());
        for (ResourceKey<Level> name : List.of(Level.OVERWORLD, Level.NETHER, Level.END)) gone.add(server(() -> new WeakReference<>(InnerWorld.level().owner().levels().get(name))));
        result(kept(again, gold), "開き直しても、場所・持ち物・ブロック・時刻が残る", on(() -> again.client().player().position()));
        close();

        until(() -> {
            System.gc();
            sleep(200);
            return gone.stream().allMatch(r -> r.get() == null);
        }, 10_000, "放した中のワールドの回収");
        result(gone.stream().allMatch(r -> r.get() == null), "閉じた中のワールドがメモリに残らない（クライアント・サーバー。3 つの次元）", gone.size(), gone.stream().map(WeakReference::get).filter(java.util.Objects::nonNull).map(l -> l.getClass().getSimpleName() + " " + l.dimension().location()).toList());
        McWorld.LOG.info("[inner] 残った物 {}", parts.stream().map(WeakReference::get).filter(java.util.Objects::nonNull).map(o -> o.getClass().getSimpleName()).toList());

        UUID inner = Tunnel.inner(outer).getId();
        McWorldCheck.leave();
        traces(inner);
        McWorldCheck.world(SAVE, WorldPresets.NORMAL);
        McWorldScreen third = open();
        result(kept(third, gold), "ワールドを出て入り直しても残る", on(() -> third.client().player().position()));
        doing(() -> MC.setScreen(null));
        McWorldCheck.leave(); // 中のワールドを閉じ終える前に、ワールドを出る
        McWorldCheck.world(SAVE, WorldPresets.NORMAL);
        McWorldScreen fourth = open();
        result(kept(fourth, gold), "閉じ切る前にワールドを出ても残る");
        McWorldCheck.leave(); // 開いたまま出る
        McWorldCheck.world(SAVE, WorldPresets.NORMAL);
        McWorldScreen fifth = open();
        result(kept(fifth, gold), "開いたままワールドを出ても残る");
        close();
    }

    private static boolean kept(McWorldScreen s, BlockPos gold) {
        sleep(500);
        String at = on(() -> {
            var p = s.client().player();
            return String.format(Locale.ROOT, "%.1f %.1f %.1f 向き %.1f、エメラルド %d、%s", p.getX(), p.getY(), p.getZ(), p.getYRot(), count(p.getInventory(), Items.EMERALD), s.client().world().getBlockState(gold).getBlock());
        });
        long time = server(() -> InnerWorld.level().getDayTime());
        boolean ok = at.equals("3000.5 198.0 3000.5 向き 45.0、エメラルド 7、Block{minecraft:gold_block}") && time >= 13000 && time < 15500; // 開き直して出そろうまで、最大 90 秒（1800 刻み）待つ
        if (!ok) McWorld.LOG.info("[inner] 残ったもの: {}、時刻 {}", at, time);
        return ok;
    }

    /** 外のワールドのフォルダーに、中のワールドの跡が無いか（{@code dimensions/mcworld} の中と、使った受け渡しチェストの中身を除く）。 */
    private static void traces(UUID inner) throws IOException {
        Path root = Path.of("saves", SAVE), own = root.resolve("dimensions").resolve("mcworld");
        Path gate = asked("gate") ? root.resolve("data").resolve("mcworld_gate.dat") : null;
        List<String> found = new ArrayList<>();
        try (Stream<Path> all = Files.walk(root)) {
            for (Path p : all.filter(Files::isRegularFile).filter(p -> !p.startsWith(own)).toList()) {
                String name = root.relativize(p).toString();
                if (p.equals(gate)) continue;
                if (name.contains(inner.toString()) || name.contains("mcworld")) found.add(name);
                if (name.endsWith(".dat") && text(p).contains("mcworld:")) found.add(name + " の中身");
            }
        }
        result(found.isEmpty(), "外の level.dat・playerdata・stats・advancements・data に跡が無い", found);
        Map<String, String> now = InnerTravelGameTest.files(root);
        result(now.equals(far), "外のネザーとエンドのファイルが、入る前と同じ", now.size(), InnerTravelGameTest.changed(far, now));
        long size = 0;
        try (Stream<Path> all = Files.walk(own)) {
            for (Path p : all.filter(Files::isRegularFile).toList()) size += Files.size(p);
        }
        McWorld.LOG.info("[inner] 中のワールドのフォルダーの大きさ {} KB", size / 1024);
    }

    private static String text(Path dat) {
        try {
            return NbtIo.readCompressed(dat, NbtAccounter.unlimitedHeap()).toString();
        } catch (IOException e) {
            return "";
        }
    }

    static void delete(@Nullable Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return;
        try (Stream<Path> all = Files.walk(folder)) {
            for (Path p : all.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
        }
    }
}
