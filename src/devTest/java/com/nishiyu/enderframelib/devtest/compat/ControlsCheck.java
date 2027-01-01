package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.at;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.click;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.move;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.press;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.read;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.text;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.client.renderer.McContent;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.devtools.client.ThemesScreen;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.resource.McResources;
import io.github.bulixengine.web.HTMLElement;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;

/**
 * よく使う部品とテーマの実機の確認（{@code -Dcompat.check=controls}。EF15）: テーマを見比べるページで、窓・右クリックのメニュー・ツールチップ・色・ファイルの
 * 選択を、本物の入力の口から動かす。全てのテーマの絵も撮る（文字の色の差は、ThemeGalleryTest が見る。Minecraft の書体を使うテーマは、ここでだけ見える）。
 */
final class ControlsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int MENU_KEY = 348;
    /** ページの問題。ページを読み直すと空になるので、進むたびに集める。 */
    private static final Set<PageProblem> problems = new LinkedHashSet<>();

    private ControlsCheck() {}

    static void run() {
        doing(() -> MC.setScreen(new ThemesScreen()));
        try {
            if (!until(() -> at("#window") != null, 10_000)) {
                say(false, "テーマを見比べるページが開く");
                return;
            }
            window();
            menu();
            tooltip();
            color();
            collectProblems();
            file();
            themes();
            settings();
        } finally {
            doing(() -> MC.setScreen(null));
        }
    }

    private static void window() {
        double[] title = at("#window .mc-title");
        move(title);
        doing(() -> OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, true));
        frames(2);
        move(new double[] {title[0] - 60, title[1] - 40});
        double[] moved = at("#window .mc-title");
        say(Math.abs(moved[0] - title[0] + 60) < 2 && Math.abs(moved[1] - title[1] + 40) < 2, "題をつかんで、窓を動かせる（%.0f, %.0f → %.0f, %.0f）", title[0], title[1], moved[0], moved[1]);
        move(new double[] {2000, 2000});
        doing(() -> OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, false));
        frames(3);
        say(read(s -> {
            var r = s.element("window").getBoundingClientRect();
            return r.getX() + r.getWidth() <= s.width() + 1 && r.getY() + r.getHeight() <= s.height() + 1;
        }, false), "外まで引いても、ページからはみ出さない");
    }

    private static void menu() {
        double[] row = at("#row");
        click(row, InputConstants.MOUSE_BUTTON_RIGHT, false);
        say(until(() -> open("#menu"), 2000), "右クリックでメニューが開く");
        shot("controls-0-menu");
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> !open("#menu"), 2000) && stays(), "Esc はメニューだけを閉じる");
        focus("row");
        press(MENU_KEY, (char) 0);
        say(until(() -> open("#menu"), 2000), "メニューキーでも開く");
        press(InputConstants.KEY_RETURN, (char) 0);
        say(until(() -> !open("#menu"), 2000) && stays(), "Enter で項目を選ぶと閉じる");
    }

    private static void tooltip() {
        move(at("#tipped"));
        say(until(() -> open("#tip"), 3000), "乗せたまま待つと、ツールチップが出る（何も動いていないページでも）");
        shot("controls-1-tooltip");
        move(at("#all"));
        say(until(() -> !open("#tip"), 3000), "離れると消える");
    }

    private static void color() {
        click(at("#color"));
        say(until(() -> open(".mc-color-picker"), 2000), "色の欄を押すと、色を選ぶ窓が開く");
        frames(5);
        shot("controls-2-color");
        String before = color("#color");
        click(at(".mc-color-dyes button"));
        say(until(() -> !before.equals(color("#color")), 2000), "染料の色を選べる（%s → %s）", before, color("#color"));
        press(InputConstants.KEY_ESCAPE, (char) 0);
        say(until(() -> !open(".mc-color-picker"), 2000) && stays(), "Esc は色の窓だけを閉じる");
    }

    private static void file() {
        AtomicReference<ChosenFile> chosen = new AtomicReference<>();
        doing(() -> ((ThemesScreen) MC.screen).chooseFile(FileChoice.of("txt"), chosen::set));
        chooseOptions("controls-3-file");
        say(until(() -> chosen.get() != null, 3000) && chosen.get().name().equals("options.txt") && chosen.get().text().contains("lang:"), "選んだファイルの名前と中身が届く（%s）", chosen.get() == null ? null : chosen.get().name());
        say(stays() && until(() -> at("#window") != null, 3000), "前のページへ戻る");
    }

    /** 開いた選ぶ画面で、ゲームのフォルダーの {@code options.txt} を選ぶ。 */
    static void chooseOptions(String picture) {
        String game = Loader.gameFolder().toAbsolutePath().normalize().getFileName().toString();
        if (!until(() -> text("nav").contains(game), 10_000)) {
            say(false, "ファイルを選ぶ画面が開く（%s）", on(() -> MC.screen));
            return;
        }
        choose("nav button", game);
        say(until(() -> text("#entries").contains("options.txt"), 5000), "ゲームのフォルダーの中が出る");
        shot(picture);
        choose("[data-for=entries] button", "options.txt");
    }

    /** {@code selector} のうち、{@code text} で始まるボタンを、キーボードで押す。 */
    private static void choose(String selector, String text) {
        read(s -> {
            for (var each : s.dom().querySelectorAll(selector)) {
                if (!each.getTextContent().strip().startsWith(text)) continue;
                ((HTMLElement) each).focus();
                break;
            }
            return true;
        }, false);
        press(InputConstants.KEY_RETURN, (char) 0);
        frames(3);
    }

    /** この版ではまだ描けない物（26.x のアイテムの絵。EF7-3）は数えない。 */
    private static void collectProblems() {
        for (PageProblem each : read(s -> s.problems().list(), List.<PageProblem>of()))
            if (each.kind() != ProblemKind.IMAGE || McContent.undrawn("img", Map.of("src", each.subject())) == null) problems.add(each);
    }

    private static void themes() {
        for (String theme : McResources.THEMES) {
            say(until(() -> read(s -> s.stateStore().get("theme"), "").equals(theme), 3000), "テーマ %s", theme);
            sleep(250); // 色の移り変わりが終わるまで
            shot("theme-" + theme);
            collectProblems();
            click(at("[onclick=next]"));
        }
        say(problems.isEmpty(), "ページに問題が無い %s", problems);
    }

    /** 設定画面は、テーマの部品をそのまま使う。 */
    private static void settings() {
        doing(() -> MC.setScreen(new EnderConfigScreen(null, EnderFrameLib.MODID)));
        say(until(() -> at(".cfg-reset-btn") != null, 10_000), "設定画面が開く");
        sleep(250);
        shot("controls-4-settings");
    }

    private static boolean stays() { return on(() -> MC.screen instanceof ThemesScreen); }

    private static boolean open(String selector) { return read(s -> s.dom().querySelector(selector + ":popover-open") != null, false); }

    private static String color(String selector) { return read(s -> ((io.github.bulixengine.web.HTMLInputElement) s.dom().querySelector(selector)).getValue(), ""); }

    private static void focus(String id) {
        read(s -> {
            s.element(id).focus();
            return true;
        }, false);
        frames(2);
    }
}
