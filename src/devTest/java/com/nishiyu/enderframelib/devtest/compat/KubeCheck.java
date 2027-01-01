package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.at;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.click;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.press;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.text;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.PageMenuScreen;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.loader.Loader;
import io.github.bulixengine.web.HTMLInputElement;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;

import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * KubeJS のサンプルのスクリプト（{@code src/devTest/kubejs}）が作るページの、実機の確認（{@code -PefKubejs -PefJvm=compat.check=kubejs}。EF12-2）: 店の画面で買い、
 * HUD を 2 つ出して片方だけ消し、コンテナを閉じて前の画面へ戻り、ワールドの画面とホログラムを見る。クライアントのスクリプトのページ（{@link #local}。EF12-4）も見る。
 */
final class KubeCheck {
    private static final Minecraft MC = Minecraft.getInstance();

    private KubeCheck() {}

    static void run() {
        command("clear @a", "gamemode survival @a", "item replace entity @a hotbar.0 with minecraft:coal 20");
        say(on(HudList::shown).size() == 1, "入ったときにスクリプトが出した HUD が、出たまま（%s）", on(HudList::shown));
        shot("kube-hello");
        command("ef hud clear @a");
        frames(10);
        shop();
        huds();
        box();
        world();
        local();
        command("clear @a", "tp @a 0.5 -60 0.5 0 0");
    }

    private static void shop() {
        kube("shop");
        if (!say2(until(() -> MC.screen instanceof UiScreen && "10".equals(text("#coins")), 10_000), "スクリプトのコマンドで店が開き、値が出る（%s）", text("#coins"))) return;
        frames(30);
        List<String> rows = names();
        say(rows.equals(List.of("Apple", "Bread")), "一覧の行が出る（%s）", rows);
        shot("kube-shop");
        click(at("[onclick='server:buy:minecraft:bread']"));
        say(until(() -> "5".equals(text("#coins")), 5000), "行のボタンで買える（%s、%s）", text("#coins"), text("#said"));
        shot("kube-bought");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
    }

    private static List<String> names() {
        return OnPage.read(s -> {
            List<String> out = new ArrayList<>();
            for (var row : s.dom().querySelectorAll(".row span")) out.add(row.getTextContent());
            return out;
        }, List.of());
    }

    private static void huds() {
        kube("hud");
        say(until(() -> on(HudList::shown).size() == 2, 5000), "HUD が 2 つ出る（%d）", on(HudList::shown).size());
        frames(40);
        shot("kube-hud");
        kube("nohud");
        say(until(() -> on(HudList::shown).size() == 1, 5000), "名前を指した HUD だけ消える（%d）", on(HudList::shown).size());
        command("ef hud clear @a");
        frames(10);
    }

    private static void box() {
        kube("box");
        if (!say2(until(() -> MC.screen instanceof PageMenuScreen && at("[data-slot='30']") != null, 10_000), "コンテナが開く（%s）", MC.screen)) return;
        frames(30);
        click(at("[data-slot='30']")); // 石炭（ホットバーの 0）
        until(() -> on(() -> MC.player.containerMenu.getCarried().getCount()) == 20, 2000);
        click(at("[data-slot='0']"));
        say(until(() -> "16".equals(text("#coal")), 3000) && on(() -> MC.player.containerMenu.getCarried().getCount()) == 4, "スクリプトの決めた数だけ入り、値が追う（%s）", text("#coal"));
        click(at("[data-slot='30']"));
        click(at("#make"));
        say(until(() -> on(() -> MC.player.containerMenu.getSlot(2).getItem().getCount()) == 3, 3000), "ページのボタンで、スクリプトがアイテムを作る");
        shot("kube-box");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> MC.screen instanceof UiScreen && "10".equals(text("#coins")), 5000), "閉じると、onClose の開いた店が残る（%s）", MC.screen);
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> MC.screen == null, 3000) && until(() -> on(() -> MC.player.getInventory().countItem(net.minecraft.world.item.Items.COAL)) == 20, 2000), "箱のアイテムが手元へ戻る");
    }

    private static void world() {
        command("tp @a 0.5 -60 0.5 180 14"); // 「次へ」のボタンを見下ろす
        sleep(500);
        kube("world");
        say(until(() -> "1".equals(shown("kubetest:round")), 10_000), "ワールドの画面に、スクリプトの値が出る（%s）", shown("kubetest:round"));
        frames(60);
        sleep(1000);
        doing(() -> CompatCheck.showHud(false));
        frames(3);
        shot("kube-world");
        doing(() -> CompatCheck.showHud(true));
        doing(() -> KeyMapping.click(MC.options.keyUse.getKey()));
        say(until(() -> "2".equals(shown("kubetest:round")), 5000), "ワールドの画面のボタンを右クリックすると、スクリプトの受け手が値を進める（%s）", shown("kubetest:round"));
        kube("noworld");
        sleep(1000);
        say(on(() -> MC.level.getBlockState(new BlockPos(-1, -60, -4)).isAir()), "スクリプトで、画面のブロックを片付ける");
        frames(10);
        shot("kube-world-gone");
        board();
    }

    /** 配るサンプル（examples/kubejs。EF11-4）のワールドの画面。サンプルのスクリプトが登録したブロックでできている（EF12-5）。 */
    private static void board() {
        MC.execute(() -> MC.player.connection.sendCommand("quarry board"));
        BlockPos corner = new BlockPos(-1, -60, -4);
        say(until(() -> on(() -> BuiltInRegistries.BLOCK.getKey(MC.level.getBlockState(corner).getBlock()).toString()).equals("quarry:screen"), 5000), "サンプルのスクリプトが登録したブロックで、画面ができる（%s）",
                on(() -> MC.level.getBlockState(corner).getBlock()));
        String name = on(() -> MC.player.getGameProfile().getName());
        say(until(() -> onBoard().contains(name), 10_000), "サンプルの画面に、自分の名前の行が出る（%s）", onBoard());
        frames(60);
        doing(() -> CompatCheck.showHud(false));
        frames(3);
        shot("kube-board");
        doing(() -> CompatCheck.showHud(true));
        command("fill -1 -60 -4 1 -59 -4 minecraft:air");
        frames(10);
    }

    private static String onBoard() {
        SessionContext page = on(() -> ClientWebManager.getSession("quarry_board"));
        return page == null ? "" : page.answer(() -> page.dom().getBody().getTextContent().replaceAll("\\s+", " ").strip(), () -> "");
    }

    /** ワールドに映しているページ {@code id} の、回の数字。 */
    private static String shown(String id) {
        SessionContext page = on(() -> ClientWebManager.getSession(id));
        return page == null ? "" : page.answer(() -> Optional.ofNullable(page.element("round")).map(e -> e.getTextContent()).orElse(""), () -> "");
    }

    /** クライアントのスクリプトのページ: キーで開く画面と、手元だけの HUD。サーバーには、KubeJS も EnderFrameLib も無くてよい。 */
    static void local() {
        doing(() -> MC.setScreen(null));
        key('J', 0x24);
        if (!say2(until(() -> MC.screen instanceof UiScreen && at("#add") != null, 10_000), "キーで、クライアントのスクリプトの画面が開く（%s）", MC.screen)) return;
        frames(20);
        click(at("#add")); // 何も打っていない
        click(at("#text"));
        OnPage.type("iron");
        click(at("#add"));
        say(until(() -> notes().equals(List.of("iron")), 5000), "打った字が、スクリプトの受け手を通って一覧に出る（%s）", notes());
        say(until(() -> "".equals(OnPage.read(s -> ((HTMLInputElement) s.element("text")).getValue(), "?")), 3000), "スクリプトが、欄を空に戻す");
        click(at("#text"));
        OnPage.type("coal");
        click(at("#add"));
        say(until(() -> notes().equals(List.of("iron", "coal")), 5000), "2 つ目も続けて入る（%s）", notes());
        shot("kube-journal");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> MC.screen == null, 3000), "Esc で閉じる");
        key('J', 0x24);
        say(until(() -> notes().equals(List.of("iron", "coal")), 5000), "開き直すと、スクリプトの持つ値が出る（%s）", notes());
        click(at("[onclick^='remove']"));
        say(until(() -> notes().equals(List.of("coal")), 5000), "行のボタンで消せる（%s）", notes());
        imports();
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
        say(until(() -> log().contains("journal closed after 3 actions, 2 notes") && log().contains("journal closed after 4 actions, 1 notes"), 3000), "閉じた出来事と操作の出来事が、スクリプトに届く");

        List<String> before = on(HudList::shown);
        key('H', 0x23);
        say(until(() -> depth().equals("Y " + (int) Math.floor(MC.player.getY())), 5000), "手元だけの HUD が出て、スクリプトが値を入れ続ける（%s）", depth());
        frames(20);
        shot("kube-depth");
        key('H', 0x23);
        say(until(() -> on(HudList::shown).equals(before), 3000), "もう 1 度押すと消える（%s）", on(HudList::shown));

        key('N', 0x31);
        if (say2(until(() -> MC.screen instanceof UiScreen && at("#go") != null, 5000), "HTML を直に渡した画面が開く")) click(at("#go"));
        for (String told : List.of("checks.js#8: The page 'screen/html' has no onclick=\"gone\". Its actions are: go", "checks.js#9: Error in page.on('go')",
                "checks.js#10: Error in 'KeyBindEvents.pressed': there is no page 'kubetest:jurnal' in the client", "There are: kubetest:depth, kubetest:journal, kubetest:notes")) {
            say(until(() -> log().contains(told), 3000), "書き間違いが、行つきで出る: %s", told);
        }
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
    }

    /** スクリプトの page.chooseFile（EF15-1）。足した行は、後の確認のために消す。 */
    private static void imports() {
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> MC.screen == null, 3000);
        say(until(() -> log().contains("journal closed after 4 actions, 1 notes"), 3000), "閉じた出来事が届く");
        key('J', 0x24);
        until(() -> at("#import") != null, 5000);
        click(at("#import"));
        ControlsCheck.chooseOptions("kube-file");
        say(until(() -> notes().stream().anyMatch(note -> note.startsWith("lang:")), 5000), "選んだファイルの行が、スクリプトを通って一覧に出る（%d 行）", notes().size());
    }

    private static List<String> notes() {
        return OnPage.read(s -> {
            List<String> out = new ArrayList<>();
            for (var note : s.dom().querySelectorAll("p span")) out.add(note.getTextContent());
            return out;
        }, List.of());
    }

    private static String depth() {
        SessionContext page = on(() -> HudList.shown().stream().filter(id -> id.contains("/depth/")).findFirst().map(ClientWebManager::getSession)).orElse(null);
        return page == null ? "" : page.answer(() -> Optional.ofNullable(page.element("y")).map(e -> e.getTextContent()).orElse(""), () -> "");
    }

    /** クライアントのスクリプトの記録。 */
    private static String log() {
        try {
            return Files.readString(Loader.gameFolder().resolve("logs/kubejs/client.log"));
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * 本物のキーを押して離す。KubeJS は、押しているかを GLFW に聞くので、OS の窓へ送る（窓が前に無くてもよい。Windows だけ）。GLFW の無い版でも
     * 組めるように、名前で呼ぶ。
     */
    private static void key(char letter, int scanCode) {
        for (boolean down : new boolean[] {true, false}) {
            doing(() -> {
                try {
                    long context = (long) Class.forName("org.lwjgl.glfw.GLFW").getMethod("glfwGetCurrentContext").invoke(null);
                    long window = (long) Class.forName("org.lwjgl.glfw.GLFWNativeWin32").getMethod("glfwGetWin32Window", long.class).invoke(null, context);
                    Method post = Arrays.stream(Class.forName("org.lwjgl.system.windows.User32").getMethods()).filter(m -> m.getName().equals("PostMessage")).findFirst().orElseThrow();
                    List<Object> message = new ArrayList<>(List.of(window, down ? 0x100 : 0x101, (long) letter, 1L | (long) scanCode << 16 | (down ? 0 : 0xC0000000L)));
                    if (post.getParameterCount() > message.size()) message.add(0, null); // LWJGL 3.4 は、失敗の番号の置き場所も受ける
                    post.invoke(null, message.toArray());
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            });
            sleep(200);
        }
    }

    private static void kube(String name) { MC.execute(() -> MC.player.connection.sendCommand("kubetest " + name)); }

    private static boolean say2(boolean good, String what, Object... args) {
        say(good, what, args);
        return good;
    }
}
