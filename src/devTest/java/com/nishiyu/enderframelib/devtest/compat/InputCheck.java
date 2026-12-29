package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.InvisibleInputScreen;
import io.github.bulixengine.web.HTMLInputElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * 世界に置いた画面への入力の実機の確認（{@code -Dcompat.check=input}。EF5-1）: 押下・ホイール・キーを、Minecraft が窓から受け取る口へ渡し、
 * 画面だけに届くこと、しゃがめばブロックに届くことを見る。
 */
final class InputCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    static final String WALL = "input_wall";
    private static final String PAGE = "enderframelib:devtest_input", FLOATING = "holo_input_floating";
    private static final int LEFT = GLFW.GLFW_MOUSE_BUTTON_LEFT, RIGHT = GLFW.GLFW_MOUSE_BUTTON_RIGHT;
    /** 頁の点（CSS px）: ボタン・文字の欄・一覧・何も無い所。 */
    static final int[] BUTTON = {64, 64}, TEXT = {64, 192}, LIST = {192, 128}, PLAIN = {320, 128};
    private static final AtomicInteger clicks = new AtomicInteger();

    private InputCheck() {}

    static void run() {
        command("kill @e[type=!player]", "clear @a", "tp @a 0.5 -60 5.0 0 0", "item replace entity @a weapon.mainhand with minecraft:stone 64");
        doing(() -> {
            MC.player.getInventory().selected = 0;
            field(MouseHandler.class, "mouseGrabbed", MC.mouseHandler, true); // 窓が前に無くても、押し続けて掘れるように
        });
        place();
        say(watch(WALL), "入力の見本が映る");

        clicked();
        draggedOff();
        sweptOn();
        wheeled();
        rebound();
        typed();
        rod();
        mined();
        sneaking();
        mobInFront();
        command("ef hologram remove input_floating", "fill -3 -60 6 3 -57 9 air", "kill @e[type=!player]", "clear @a", "tp @a 0.5 -60 0.5 0 0");
    }

    static void place() {
        command("fill -3 -60 6 3 -57 9 air", "ef screen place 1 -60 8 north 3 2 " + PAGE + " 384 256 " + WALL,
                "setblock 2 -59 8 minecraft:dirt", "setblock 2 -60 8 minecraft:dirt"); // ボタンの左隣
    }

    /** 頁が映るまで待ち、ボタンの click を数え始める。 */
    static boolean watch(String id) {
        boolean shown = until(() -> on(() -> session(id) != null && session(id).stats().repaints() > 0), 10_000);
        if (!shown) return false;
        clicks.set(0);
        doing(() -> session(id).onLogic(() -> session(id).element("press").addEventListener("click", e -> clicks.incrementAndGet())));
        sleep(300);
        return true;
    }

    // ------------------------------------------------------------------ 台本

    /** 左でも右でも、押したのは頁のボタンだけ。画面もブロックも変わらない。 */
    private static void clicked() {
        look(BUTTON);
        click(LEFT);
        say(clicks.get() == 1 && screens() == 6, "左クリックは頁のボタンを 1 回押し、画面のブロックは壊れない（%d 回、残り %d 個）", clicks.get(), screens());
        restore();
        look(BUTTON);
        clicks.set(0);
        click(RIGHT);
        say(clicks.get() == 1 && inFront() == 0, "石を持った右クリックも頁のボタンを 1 回押し、石を置かない（%d 回、置いた石 %d 個）", clicks.get(), inFront());
        restore();
        clicks.set(0);
        look(BUTTON);
        for (int i = 0; i < 5; i++) { // 1 tick より短い間隔
            doing(() -> { mouse(LEFT, true); mouse(LEFT, false); });
            sleep(30);
        }
        sleep(300);
        say(clicks.get() == 5, "速く 5 回押すと 5 回届く（%d 回）", clicks.get());
        restore();
    }

    /** 画面で押したまま隣のブロックへ照準を動かしても掘らず、外で離せばボタンも押したことにならない。 */
    private static void draggedOff() {
        look(BUTTON);
        clicks.set(0);
        doing(() -> mouse(LEFT, true));
        sleep(200);
        look(new int[] {-64, 64});
        sleep(400);
        boolean stays = !on(() -> MC.level.getBlockState(new BlockPos(2, -59, 8)).isAir());
        doing(() -> mouse(LEFT, false));
        sleep(200);
        say(stays && screens() == 6 && clicks.get() == 0, "押したまま画面の外へ動かすと、隣の土も掘らず、ボタンも押されない（土 %s、%d 回）", stays ? "あり" : "なし", clicks.get());
        restore();
        look(BUTTON);
        clicks.set(0);
        click(LEFT);
        say(clicks.get() == 1, "その後の 1 回の押下も、1 回だけ届く（%d 回）", clicks.get());
        restore();
    }

    /** 隣の土を掘って、押したまま画面の上へ来ても、画面は壊れず、ボタンも押されない。 */
    private static void sweptOn() {
        clicks.set(0);
        look(new int[] {-64, 64});
        doing(() -> mouse(LEFT, true));
        sleep(200);
        boolean dug = on(() -> MC.level.getBlockState(new BlockPos(2, -59, 8)).isAir());
        look(BUTTON);
        sleep(600); // クリエイティブは 5 tick ごとに 1 個壊す
        doing(() -> mouse(LEFT, false));
        say(dug && screens() == 6 && clicks.get() == 0, "掘りながら画面の上へ来ても、画面は壊れず、ボタンも押されない（土 %s、残り %d 個、%d 回）", dug ? "掘れた" : "あり", screens(), clicks.get());
        restore();
    }

    /** 一覧の上のホイールは一覧へ（端に着いた後も）。何も無い所ではホットバーが切り替わる。 */
    private static void wheeled() {
        doing(() -> MC.player.getInventory().selected = 0);
        look(LIST);
        wheel(-1, 3);
        double top = scrollTop();
        say(top > 0 && slot() == 0, "一覧の上でホイールを回すと一覧が動き、ホットバーは動かない（%.0f px、%d 番）", top, slot());
        wheel(-1, 12);
        double end = scrollTop();
        wheel(-1, 2);
        say(end == 360 && slot() == 0, "一覧の端に着いた後も、ホットバーは動かない（%.0f px、%d 番）", end, slot());
        look(PLAIN);
        wheel(-1, 2);
        say(slot() == 2 && scrollTop() == end, "スクロールするものの無い所では、ホットバーが切り替わる（%d 番）", slot());
        doing(() -> MC.player.getInventory().selected = 0);
    }

    /** 攻撃をキーボードの R に割り当て直しても押せる。押し続けたときのキーの繰り返しは数えない。 */
    private static void rebound() {
        look(BUTTON);
        clicks.set(0);
        InputConstants.Key was = MC.options.keyAttack.getKey();
        bind(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_R));
        try {
            doing(() -> key(GLFW.GLFW_PRESS));
            for (int i = 0; i < 10; i++) {
                sleep(40);
                doing(() -> key(GLFW.GLFW_REPEAT));
            }
            doing(() -> key(GLFW.GLFW_RELEASE));
            sleep(300);
            say(clicks.get() == 1 && screens() == 6, "攻撃を R に割り当てて押し続けると、1 回だけ届く（%d 回、残り %d 個）", clicks.get(), screens());
        } finally {
            bind(was);
        }
        restore();
    }

    private static void bind(InputConstants.Key to) {
        doing(() -> {
            MC.options.keyAttack.setKey(to);
            KeyMapping.resetMapping();
        });
    }

    private static void key(int action) {
        MC.keyboardHandler.keyPress(MC.getWindow().getWindow(), GLFW.GLFW_KEY_R, GLFW.glfwGetKeyScancode(GLFW.GLFW_KEY_R), action, 0);
    }

    /** 文字の欄を右クリックすると書ける。書き終えた後の照準の動きは、選択にならない。 */
    private static void typed() {
        look(TEXT);
        click(RIGHT);
        boolean opened = until(() -> on(() -> MC.screen instanceof InvisibleInputScreen), 2000);
        if (opened) {
            doing(() -> {
                MC.screen.keyPressed(GLFW.GLFW_KEY_END, 0, 0);
                MC.screen.charTyped('d', 0);
            });
            sleep(200);
            doing(() -> { // 欄の上でカーソルを動かす。押していないので何も選ばない
                double y = MC.getWindow().getGuiScaledHeight() / 2.0, x = MC.getWindow().getGuiScaledWidth() / 2.0;
                MC.screen.mouseMoved(x - 20, y);
                MC.screen.mouseMoved(x + 20, y);
            });
            sleep(200);
        }
        int[] selection = read(s -> {
            HTMLInputElement in = (HTMLInputElement) s.element("text");
            return new int[] {in.getSelectionStart(), in.getSelectionEnd()};
        });
        String value = read(s -> ((HTMLInputElement) s.element("text")).getValue());
        if (opened) doing(() -> MC.screen.onClose());
        sleep(200);
        say(opened && "abcd".equals(value) && selection[0] == selection[1] && inFront() == 0, "文字の欄を右クリックすると書け、動かしただけでは選ばない（%s、選択 %d〜%d、置いた石 %d 個）",
                value, selection[0], selection[1], inFront());
        restore();
    }

    /** 制御棒: 頁の映っている画面では頁を押し、しゃがめばサイトを選ぶ画面が開く。 */
    private static void rod() {
        command("item replace entity @a weapon.mainhand with enderframelib:display_rod");
        look(BUTTON);
        clicks.set(0);
        click(RIGHT);
        boolean stays = on(() -> MC.screen == null);
        doing(() -> MC.options.keyShift.setDown(true));
        sleep(300);
        look(BUTTON);
        click(RIGHT);
        boolean opened = until(() -> on(() -> MC.screen != null), 3000);
        doing(() -> MC.setScreen(null)); // キーも離れる
        say(stays && opened && clicks.get() == 1, "制御棒の右クリックは頁を押し、しゃがめば設定が開く（%d 回、設定 %s）", clicks.get(), opened ? "開いた" : "開かない");
        command("item replace entity @a weapon.mainhand with minecraft:stone 64");
        doing(() -> field(MouseHandler.class, "mouseGrabbed", MC.mouseHandler, true));
        sleep(300);
    }

    /** サバイバルで押し続けても画面は掘れず、しゃがんで同じだけ押し続ければ掘れる。 */
    private static void mined() {
        command("gamemode survival @a", "item replace entity @a weapon.mainhand with minecraft:diamond_pickaxe");
        sleep(300);
        look(BUTTON);
        clicks.set(0);
        int stands = held();
        doing(() -> MC.options.keyShift.setDown(true));
        sleep(300);
        look(BUTTON);
        int sneaks = held();
        doing(() -> MC.options.keyShift.setDown(false));
        say(stands == 6 && clicks.get() == 1 && sneaks == 5, "サバイバルで押し続けても掘れず、しゃがんで同じだけ押せば掘れる（残り %d 個・%d 回、しゃがんで残り %d 個）", stands, clicks.get(), sneaks);
        command("gamemode creative @a", "kill @e[type=item]", "item replace entity @a weapon.mainhand with minecraft:stone 64");
        restore();
    }

    /** 左を 3 秒押し続けた後に残っている画面のブロックの数。 */
    private static int held() {
        doing(() -> mouse(LEFT, true));
        sleep(3000);
        doing(() -> mouse(LEFT, false));
        return count(8, p -> MC.level.getBlockEntity(p) instanceof WebScreenBlockEntity);
    }

    /** しゃがめば、普通に置けて壊せる。頁には届かない。 */
    private static void sneaking() {
        look(BUTTON);
        clicks.set(0);
        doing(() -> MC.options.keyShift.setDown(true));
        sleep(300);
        look(BUTTON); // 目の高さが下がる
        click(RIGHT);
        int placed = inFront();
        command("fill -3 -60 7 3 -57 7 air");
        sleep(300);
        look(BUTTON);
        click(LEFT);
        int left = count(8, p -> MC.level.getBlockEntity(p) instanceof WebScreenBlockEntity); // 1 つ壊れると、残りは映すのをやめる
        doing(() -> MC.options.keyShift.setDown(false));
        say(placed == 1 && left == 5 && clicks.get() == 0, "しゃがむと石を置け、画面を壊せて、頁は押されない（石 %d 個、残り %d 個、%d 回）", placed, left, clicks.get());
        command("fill -3 -60 6 3 -57 9 air");
        sleep(500);
    }

    /** ホログラムの手前に居る動物を叩くと、動物に当たる。 */
    private static void mobInFront() {
        command("ef hologram spawn input_floating 0.5 -58.4 8.0 " + PAGE + " 3 2 north true 384 256");
        if (!watch(FLOATING)) {
            say(false, "ホログラムが映らない");
            return;
        }
        aim(new Vec3(0.5 + 1.0, -58.4 + 0.5, 8.0));
        click(LEFT);
        say(clicks.get() == 1, "ホログラムのボタンを押せる（%d 回）", clicks.get());
        clicks.set(0);
        command("summon minecraft:pig 0.9 -58.9 6.5 {NoAI:1b,NoGravity:1b}");
        frames(20);
        aim(new Vec3(0.9, -58.5, 6.5));
        click(LEFT);
        float health = on(() -> MC.level.getEntitiesOfClass(Pig.class, MC.player.getBoundingBox().inflate(8)).stream().findFirst().map(p -> p.getHealth()).orElse(0f));
        say(health < 10 && clicks.get() == 0, "手前の豚を叩くと豚に当たり、後ろのホログラムには届かない（残り体力 %.0f、%d 回）", health, clicks.get());
    }

    // ------------------------------------------------------------------ 道具

    private static SessionContext session(String id) { return ClientWebManager.getSession(id); }

    private static <T> T read(Function<SessionContext, T> logic) {
        Object[] out = new Object[1];
        until(() -> on(() -> (out[0] = session(WALL).answer(() -> logic.apply(session(WALL)), () -> null)) != null), 3000);
        @SuppressWarnings("unchecked") T value = (T) out[0];
        return value;
    }

    private static double scrollTop() {
        sleep(700); // 減速して動き終わるまで
        return read(s -> s.element("list").getScrollTop());
    }

    private static int slot() { return on(() -> MC.player.getInventory().selected); }

    /** 残っている画面のブロックの数。 */
    private static int screens() { return count(8, p -> MC.level.getBlockEntity(p) instanceof WebScreenBlockEntity s && s.isActive()); }

    /** 画面の手前に置かれたブロックの数。 */
    private static int inFront() { return count(7, p -> !MC.level.getBlockState(p).isAir()); }

    private static int count(int z, java.util.function.Predicate<BlockPos> what) {
        sleep(300);
        return on(() -> (int) BlockPos.betweenClosedStream(-3, -60, z, 3, -58, z).filter(what).count());
    }

    /** 壊れていたら置き直す（前の項目の失敗を、次へ持ち越さない）。 */
    private static void restore() {
        if (inFront() == 0 && screens() == 6 && on(() -> MC.screen == null && !MC.level.getBlockState(new BlockPos(2, -59, 8)).isAir())) return;
        doing(() -> MC.setScreen(null));
        command("fill -3 -60 6 3 -57 9 air");
        sleep(500);
        place();
        watch(WALL);
        doing(() -> field(MouseHandler.class, "mouseGrabbed", MC.mouseHandler, true));
    }

    /** 壁の頁の点 {@code px} へ照準を合わせる（左上の角が x=2・y=-58、手前の面が z=8）。 */
    static void look(int[] px) { aim(new Vec3(2 - px[0] / 128.0, -58 - px[1] / 128.0, 8)); }

    private static void aim(Vec3 at) {
        doing(() -> {
            Vec3 d = at.subtract(MC.player.getEyePosition());
            float yaw = (float) Math.toDegrees(Mth.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
            MC.player.setYRot(yaw);
            MC.player.yRotO = yaw;
            MC.player.setXRot(pitch);
            MC.player.xRotO = pitch;
        });
        frames(3);
        sleep(150);
    }

    /** 人の 1 回の押下（約 100 ms）。 */
    static void click(int button) {
        doing(() -> mouse(button, true));
        sleep(100);
        doing(() -> mouse(button, false));
        sleep(300);
    }

    static void mouse(int button, boolean down) {
        call("onPress", new Class<?>[] {long.class, int.class, int.class, int.class}, MC.getWindow().getWindow(), button, down ? 1 : 0, 0);
    }

    private static void wheel(double notches, int times) {
        for (int i = 0; i < times; i++) {
            doing(() -> call("onScroll", new Class<?>[] {long.class, double.class, double.class}, MC.getWindow().getWindow(), 0.0, notches));
            sleep(40);
        }
        sleep(100);
    }

    private static void call(String name, Class<?>[] types, Object... args) { call(MouseHandler.class, MC.mouseHandler, name, types, args); }

    static void call(Class<?> of, Object target, String name, Class<?>[] types, Object... args) {
        try {
            Method m = of.getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static void field(Class<?> of, String name, Object target, Object value) {
        try {
            Field f = of.getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
