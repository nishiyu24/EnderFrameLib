package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.client.gui.InvisibleInputScreen;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.server.display.DisplayRodMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.client.GameNarrator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.NarratorStatus;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/**
 * 日本語にしたゲームでの、設定の画面・制御棒のメニュー・コマンドの返事と、ナレーターへ渡す文の実機の確認（{@code -Dcompat.check=speech}。EF5-6）。
 * ナレーターは、声を出さずに文を控えるものに差し替える。
 */
final class SpeechCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final List<String> HEARD = new CopyOnWriteArrayList<>();

    private SpeechCheck() {}

    static void run() {
        GameNarrator was = MC.getNarrator();
        doing(() -> InputCheck.field(Minecraft.class, "narrator", MC, new GameNarrator(MC) {
            @Override public void sayNow(String message) { if (!message.isEmpty()) HEARD.add(message); }
            @Override public void say(Component message) { sayNow(message.getString()); }
            @Override public void sayChat(Component message) {}
            @Override public void updateNarratorStatus(NarratorStatus status) {}
            @Override public boolean isActive() { return true; }
            @Override public void clear() {}
        }));
        language("ja_jp");
        try {
            doing(() -> MC.options.narrator().set(NarratorStatus.SYSTEM));
            settings();
            rod();
            replies();
            field();
        } finally {
            doing(() -> {
                MC.options.narrator().set(NarratorStatus.OFF);
                InputCheck.field(Minecraft.class, "narrator", MC, was);
            });
            language("en_us");
        }
    }

    private static void language(String code) {
        CompletableFuture<Void> loaded = on(() -> {
            MC.getLanguageManager().setSelected(code);
            return MC.reloadResourcePacks();
        });
        loaded.join();
        until(() -> MC.getOverlay() == null, 20_000);
    }

    private static boolean heard(String text) { return HEARD.stream().anyMatch(s -> s.contains(text)); }

    /** キーを押して、読み終えるまでの文。 */
    private static String press(int key) {
        HEARD.clear();
        doing(() -> key(key));
        until(() -> !HEARD.isEmpty(), 3000);
        sleep(400); // 2 度読まないこと
        return String.join(" ／ ", HEARD);
    }

    private static void settings() {
        HEARD.clear();
        doing(() -> MC.player.connection.sendCommand("ef settings"));
        say(until(() -> on(() -> MC.screen instanceof EnderConfigScreen) && heard("EnderFrameLib の設定"), 8000), "設定の画面を開くと、題を読む（%s）", HEARD);
        List<String> said = new ArrayList<>();
        for (int i = 0; i < 5; i++) said.add(press(GLFW.GLFW_KEY_TAB));
        said.forEach(s -> note("Tab: %s", s));
        say(said.getFirst().contains("設定を検索..."), "Tab で移った欄を読む（%s）", said.getFirst());
        say(said.stream().anyMatch(s -> s.contains("ページの拡大率 (%)スライダー：100") && s.contains("全画面で開くページの拡大率です。")), "つまみの名前・値・説明を読む");
        say(said.stream().distinct().count() == said.size() && said.stream().noneMatch(s -> s.isEmpty() || s.contains(" ／ ")), "移るたびに 1 度だけ読む");
        shot("speech-settings");
        String off = press(GLFW.GLFW_KEY_SPACE);
        say(off.equals("起動時にページを準備のチェックボックス：オフ"), "スペースキーで切り替わり、変わった所だけを読む（%s）", off);
        focus("field_worldSharpness");
        note("選ぶ欄: %s", HEARD);
        say(heard("細かさの選択肢：自動") && heard("スペースキーを押して一覧を開きます"), "選ぶ欄の名前と値を読む");
        press(GLFW.GLFW_KEY_SPACE);
        shot("speech-choice");
        doing(() -> key(GLFW.GLFW_KEY_ESCAPE));
        sleep(200);
        close();
    }

    /** 設定の画面の欄 {@code id} へフォーカスを移し、読み終えるまで待つ。 */
    private static void focus(String id) {
        HEARD.clear();
        doing(() -> {
            var s = ClientWebManager.getSession(((EnderConfigScreen) MC.screen).getWebSessionId());
            s.onLogic(() -> ((io.github.bulixengine.web.HTMLElement) s.element(id)).focus());
        });
        until(() -> !HEARD.isEmpty(), 3000);
        sleep(400);
    }

    private static void rod() {
        HEARD.clear();
        PagesCheck.server(DisplayRodMenu::openForAir);
        say(until(() -> on(() -> MC.screen instanceof UiScreen) && heard("ディスプレイ制御棒"), 8000), "制御棒のメニューを開くと、頁の題を読む（%s）", HEARD);
        say(!heard("ページ."), "題の届く前に、仮の名前を読まない");
        String first = press(GLFW.GLFW_KEY_TAB), second = press(GLFW.GLFW_KEY_TAB);
        say(first.startsWith("閉じるボタン") && second.startsWith("フローティング画面ボタン：オン"), "ボタンを読む（%s ／ %s）", first, second);
        shot("speech-rod");
        close();
    }

    private static void replies() {
        String none = PagesCheck.answer("ef hologram list", "ホログラム"), list = PagesCheck.answer("ef screen info 0 -60 0", "画面");
        say(none.contains("ホログラムはありません") && list.contains("0, -60, 0 に画面のブロックがありません"), "コマンドの返事が日本語で出る（%s ／ %s）", none, list);
    }

    /** 世界の画面の欄。 */
    private static void field() {
        command("kill @e[type=!player]", "clear @a", "tp @a 0.5 -60 5.0 0 0");
        InputCheck.place();
        say(InputCheck.watch(InputCheck.WALL), "入力の見本が映る");
        HEARD.clear();
        InputCheck.look(InputCheck.TEXT);
        InputCheck.click(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
        say(until(() -> on(() -> MC.screen instanceof InvisibleInputScreen) && heard("abc"), 4000), "世界の画面の欄を押すと、欄を読む（%s）", HEARD);
        HEARD.clear();
        doing(() -> {
            MC.screen.keyPressed(GLFW.GLFW_KEY_END, 0, 0);
            MC.screen.charTyped('d', 0);
        });
        say(until(() -> heard("abcd"), 3000), "書くと、書いた後の文を読む（%s）", HEARD);
        doing(() -> MC.options.narrator().set(NarratorStatus.OFF));
        frames(10);
        say(on(() -> ClientWebManager.getSession(InputCheck.WALL).frame().speech()) == null, "ナレーターを切ると、読む文を作らない");
        close();
        command("fill -3 -60 6 3 -57 9 air", "tp @a 0.5 -60 0.5 0 0");
    }

    private static void close() {
        doing(() -> MC.screen.onClose());
        until(() -> on(() -> MC.screen == null), 3000);
    }
}
