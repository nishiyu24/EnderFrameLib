package com.nishiyu.enderframelib.devtest.mcworld;

import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.Y;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.result;
import static com.nishiyu.enderframelib.devtest.mcworld.InnerCheck.server;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.command;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.doing;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.on;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.shot;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.sleep;
import static com.nishiyu.enderframelib.devtest.mcworld.McWorldCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** モニターを手で 1 つずつ置く重さと、置くだけでは中のワールドが始まらないこと、表のどこを押すと始まるか（{@code mcworld.only=place}）。 */
final class PlaceCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int LEFT = GLFW.GLFW_MOUSE_BUTTON_LEFT, RIGHT = GLFW.GLFW_MOUSE_BUTTON_RIGHT;
    /** 置いたときの、一番長いフレームの上限（ms）。 */
    private static final double MOST = 25;

    private PlaceCheck() {}

    /** {@code (x, z)} に立って、{@code to} を見る。 */
    static void look(double x, double z, Vec3 to) {
        double dx = to.x - x, dy = to.y - (Y + 1.62), dz = to.z - z;
        command(String.format(Locale.ROOT, "tp @a %.3f %d %.3f %.3f %.3f", x, Y, z, Math.toDegrees(Math.atan2(-dx, dz)), -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)))));
        sleep(400);
    }

    /** {@code act} の後の、一番長いフレーム（ms）。 */
    private static double longest(Runnable act) {
        McWorldCheck.Times t = new McWorldCheck.Times("");
        McWorldCheck.measuring = t;
        doing(act);
        sleep(1200);
        McWorldCheck.measuring = null;
        return t.longest();
    }

    private static void use() { KeyMapping.click(MC.options.keyUse.getKey()); }

    private static void hold(int slot) { doing(() -> MC.player.getInventory().selected = slot); }

    private static void sneak(boolean on) {
        doing(() -> MC.options.keyShift.setDown(on));
        sleep(300);
    }

    private static boolean is(BlockPos at, Block block) { return server(() -> MC.getSingleplayerServer().overworld().getBlockState(at).is(block)); }

    private static boolean idle() { return on(() -> MC.screen == null && MonitorView.now() == null && McWorldScreen.pages() == 0) && server(() -> InnerWorld.level() == null); }

    static void run() {
        command("difficulty peaceful", "time set 6000", "weather clear", "gamemode spectator @a", MonitorCheck.HOME);
        sleep(1000);
        command("fill -12 " + (Y - 1) + " -24 12 " + (Y - 1) + " 12 minecraft:smooth_stone", "fill -12 " + Y + " -24 12 " + (Y + 6) + " 12 minecraft:air", "gamemode creative @a", MonitorCheck.HOME, "clear @a",
                "give @a mcworld:monitor 64", "give @a minecraft:glass 64");
        McWorldCheck.settled();
        place();
        press();

        hold(0);
        look(-6.5, 1.5, new Vec3(-6.5, Y, 4.5));
        doing(() -> KeyMapping.set(MC.options.keyUse.getKey(), true));
        doing(PlaceCheck::use);
        sleep(700);
        doing(() -> KeyMapping.set(MC.options.keyUse.getKey(), false));
        sleep(500);
        result(is(new BlockPos(-7, Y, 4), Monitor.block) && idle(), "長く押して置いても、中のワールドは始まらない");
    }

    /** 比べる相手のガラスを 2 つ置いてから、4×2 のモニターを、下の段から 1 つずつ手で置く。 */
    private static void place() {
        double calm = longest(() -> { }), glass = 0;
        hold(1);
        for (int i = 0; i < 2; i++) {
            look(5.5 + i, 1.5, new Vec3(5.5 + i, Y, 4.5));
            glass = Math.max(glass, longest(PlaceCheck::use));
        }
        hold(0);
        List<String> each = new ArrayList<>();
        double worst = 0;
        boolean all = true;
        for (int i = 0; i < 8; i++) {
            int x = 1 - i % 4, y = i / 4;
            look(x + 0.5, 1.5, new Vec3(x + 0.5, Y + y, 4.5));
            double ms = longest(PlaceCheck::use);
            worst = Math.max(worst, ms);
            each.add(String.format(Locale.ROOT, "%.1f", ms));
            all &= is(new BlockPos(x, Y + y, 4), Monitor.block);
        }
        look(0, 0.5, new Vec3(0, Y + 1, 4));
        shot("place-done");
        result(all && on(() -> Monitor.at(MC.level, MonitorCheck.MAIN) instanceof Monitor m && m.getScreenWidth() == 4 && m.getScreenHeight() == 2) && idle(), "手で置いて 1 枚にしても、ページも中のワールドもできない");
        result(worst < MOST, "置いても重くならない（一番長いフレームが " + MOST + " ms より短い）", each, String.format(Locale.ROOT, "何もしない %.1f、ガラス %.1f", calm, glass));
    }

    /** 「使う」と「掘る」をキーに割り当てた人も、始めて、消せる（モニターは壊れない）。 */
    private static void keyboard() {
        look(0, 1.0, new Vec3(-1.2, Y + 1.5, 4));
        key(MC.options.keyUse, GLFW.GLFW_KEY_KP_1);
        MonitorView v = on(MonitorView::now);
        boolean began = v != null && until(() -> on(() -> v.client() != null && v.client().player() != null && v.view() != null), 60_000, "中のワールドに入る");
        doing(() -> MC.setScreen(null));
        boolean still = v != null && until(() -> on(v::still), 15_000, "止まる");
        double u = 1.0 / on(() -> Monitor.at(MC.level, MonitorCheck.MAIN).face().pageUnits());
        look(0, 1.0, new Vec3(-2 + 56 * u, Y + 22 * u, 4));
        key(MC.options.keyAttack, GLFW.GLFW_KEY_KP_2);
        boolean off = on(() -> MonitorView.now() == null);
        sleep(500);
        result(began && still && off && is(MonitorCheck.MAIN, Monitor.block), "キーに割り当てた「使う」と「掘る」でも、始めて消せる", began, still, off);
        until(PlaceCheck::idle, 60_000, "閉じる");
    }

    /** {@code mapping} を一時的に {@code code} のキーにして、本物のキーの催しで押して放す。 */
    private static void key(KeyMapping mapping, int code) {
        long window = MC.getWindow().getWindow();
        doing(() -> {
            InputConstants.Key was = mapping.getKey();
            mapping.setKey(InputConstants.Type.KEYSYM.getOrCreate(code));
            KeyMapping.resetMapping();
            MC.keyboardHandler.keyPress(window, code, 0, GLFW.GLFW_PRESS, 0);
            MC.keyboardHandler.keyPress(window, code, 0, GLFW.GLFW_RELEASE, 0);
            mapping.setKey(was);
            KeyMapping.resetMapping();
        });
    }

    /** 表の隅: 「掘る」と、しゃがんでの「使う」では始まらず、「使う」で始まる。外の目は動かない。やめた後の景色も、どこを押しても遊べる。 */
    private static void press() {
        Vec3 corner = new Vec3(1.7, Y + 1.85, 4);
        look(0, 1.0, corner);
        result(!MonitorCheck.button(LEFT) && idle(), "「掘る」は、外の操作のまま（モニターを壊せる）");
        sneak(true);
        boolean mine = MonitorCheck.button(RIGHT);
        hold(1);
        sleep(200);
        doing(PlaceCheck::use);
        sleep(500);
        sneak(false);
        result(!mine && idle() && is(new BlockPos(1, Y + 1, 3), Blocks.GLASS), "しゃがんで「使う」と、表に向けてブロックを置ける");
        command("setblock 1 " + (Y + 1) + " 3 minecraft:air");
        hold(0);
        look(0, 1.0, corner);
        float[] was = on(() -> new float[] {MC.player.getYRot(), MC.player.getXRot()});
        MonitorView v = MonitorCheck.enter();
        float[] eye = on(() -> new float[] {MC.gameRenderer.getMainCamera().getYRot(), MC.gameRenderer.getMainCamera().getXRot()});
        result(Math.abs(eye[0] - was[0]) < 0.01 && Math.abs(eye[1] - was[1]) < 0.01, "表の隅を「使う」と始まり、見ている向きは変わらない", eye[0] - was[0], eye[1] - was[1]);
        shot("place-play");
        doing(() -> MC.setScreen(null));
        until(() -> on(v::still), 15_000, "止まる");
        look(0, 1.0, new Vec3(-1.2, Y + 1.5, 4));
        result(!MonitorCheck.button(LEFT) && on(() -> MonitorView.now() == v), "残った景色を「掘る」のも、外の操作のまま");
        MonitorView next = MonitorCheck.enter();
        result(next != v, "残った景色のどこを「使う」でも、また遊べる");
        doing(next::close);
        until(PlaceCheck::idle, 60_000, "閉じる");
        keyboard();
    }
}
