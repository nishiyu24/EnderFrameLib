package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import io.github.bulixengine.web.HTMLInputElement;
import net.minecraft.client.Minecraft;

/**
 * ページの欄に打つことの実機の確認（{@code -Dcompat.check=typing}。EF7-3）: 欄を選んだ間だけ Minecraft が文字を届けることと、確定した文字・変換の途中の
 * 文字。文字は Minecraft が受け取る口へ渡す。{@code compat.check=keys} なら、欄を選んで 20 秒待ち、本物のキーボードで打った結果を控える。
 */
final class TypingCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String FIELD = "#text";

    private TypingCheck() {}

    static void run() {
        if (!opened()) return;
        OnPage.click(OnPage.at("#box"));
        say(OnPage.read(s -> ((HTMLInputElement) s.dom().querySelector("#box")).isChecked(), false), "箱を押すと、印が付く");
        if (OsInput.COMPOSES) say(!on(OsInput::takesText), "欄を選ぶ前は、文字を頼まない");
        OnPage.click(OnPage.at(FIELD));
        say(until(() -> on(OsInput::takesText), 2000), "欄を選ぶと、Minecraft が文字を届ける");
        type("abcあ");
        if (OsInput.COMPOSES) {
            doing(() -> OsInput.compose("にほんご"));
            say(until(() -> "にほんご".equals(composition()), 2000), "変換の途中の文字が欄に出る（%s）", composition());
            shot("typing-composing");
            doing(() -> OsInput.compose(null));
        }
        type("日本語");
        say(until(() -> "abcあ日本語".equals(typed()), 2000), "確定した文字だけが残る（%s）", typed());
        shot("typing");
        String all = "abcdefghijklmnopqrstuvwxyz0123456789";
        OnPage.type(all);
        say(until(() -> ("abcあ日本語" + all).equals(typed()), 2000) && on(() -> MC.screen instanceof UiScreen), "どのキーを打っても、Minecraft のキーは効かない（「%s」、画面 %s）", typed(),
                MC.screen == null ? "無し" : MC.screen.getClass().getSimpleName());
        if (!(MC.screen instanceof UiScreen)) return;
        OnPage.click(OnPage.at("#swatches"));
        if (OsInput.COMPOSES) say(until(() -> !on(OsInput::takesText), 2000), "欄の外を押すと、文字を頼むのをやめる");
        close();
    }

    static void byHand() {
        if (!opened()) return;
        OnPage.click(OnPage.at(FIELD));
        for (int i = 0; i < 20; i++) {
            note("打って下さい: 欄は「%s」 変換の途中は「%s」", typed(), composition());
            sleep(1000);
        }
        shot("typing-keys");
        close();
    }

    private static boolean opened() {
        MC.execute(() -> MC.player.connection.sendCommand("ef open enderframelib:devtest_typing"));
        boolean open = until(() -> MC.screen instanceof UiScreen && OnPage.at(FIELD) != null, 10_000);
        say(open, "欄のあるページが開く");
        frames(20);
        return open;
    }

    private static void close() {
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> MC.screen == null, 3000), "Esc で閉じる");
    }

    private static void type(String text) {
        doing(() -> text.chars().forEach(c -> OsInput.typed((char) c)));
        frames(5);
    }

    private static String typed() { return OnPage.read(s -> ((HTMLInputElement) s.dom().querySelector(FIELD)).getValue(), "?"); }

    private static String composition() { return OnPage.read(s -> s.view().input().edit().map(e -> e.composition()).orElse(""), "?"); }
}
