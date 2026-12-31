package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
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
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.resource.McResourceText;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModList;

/**
 * ページの {@code <script>}（{@code compat.check=script}。EF12-3）。Rhino がある起動（{@code -PefKubejs}）では、手元のページで動き、サーバーが送った同じページでは
 * 動かないこと、止まらないスクリプトでゲームが止まらないこと、値が残ることを見る。Rhino の無い起動では、ページだけが出ることを見る。
 */
final class ScriptCheck {
    private static final String PAGE = "enderframelib:devtest_script", FILE = "enderframelib:enderframe_ui/devtest_script.html";
    private static final Minecraft MC = Minecraft.getInstance();

    private ScriptCheck() {}

    static void run() {
        boolean rhino = ModList.get().isLoaded("rhino");
        note("Rhino %s", rhino ? "あり" : "なし");
        open();
        if (!rhino) {
            frames(20);
            say("script did not run".equals(text("#title")) && at("#add") != null, "Rhino が無ければ、スクリプトは動かず、ページは出る（%s）", text("#title"));
            shot("script-none");
            close();
            return;
        }
        say(until(() -> "JavaScript in a page".equals(text("#title")), 5000), "手元のページのスクリプトが動く（%s）", text("#title"));
        int opened = number("#opened");
        for (int i = 0; i < 3; i++) {
            click(at("#add"));
            sleep(100);
        }
        say(until(() -> "3".equals(text("#count")) && "item 1item 2item 3".equals(text("#list").replaceAll("\\s+(?=item)", "")), 3000), "押すたびに数え、一覧が増える（%s、%s）", text("#count"), text("#list"));
        int tick = number("#tick");
        say(until(() -> number("#tick") > tick + 3, 3000), "タイマーが動く（%d → %d）", tick, number("#tick"));
        say("true".equals(text("#json")), "JSON にしたものが、読み戻せる（%s）", text("#json"));
        shot("script-page");
        hang();
        close();
        open();
        say(until(() -> number("#opened") == opened + 1, 5000), "閉じて開くと、残した値が続く（%d → %d）", opened, number("#opened"));
        close();
        Path kept = Loader.gameFolder().resolve("enderframelib/page-storage/enderframelib.json");
        say(until(() -> Files.exists(kept) && read(kept).contains("\"opened\": \"" + (opened + 1) + "\""), 8000), "残した値は、ゲームのフォルダーに書かれる（%s）", read(kept));
        fromServer();
        notes();
    }

    /** 利用者ガイド（docs/page-scripts.html）のサンプルそのもの。KubeJS のフォルダーに置いたページでも動く。 */
    private static void notes() {
        for (int round = 1; round <= 2; round++) {
            PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.template("kubetest:notes").instance("devtest:notes")));
            if (!until(() -> at("#add") != null && at("#text") != null, 10_000)) {
                say(false, "KubeJS のフォルダーのページが開く");
                return;
            }
            if (round == 1) {
                click(at("#text"));
                OnPage.type("iron");
                click(at("#add"));
            }
            say(until(() -> "iron".equals(text("#list")), 3000), round == 1 ? "ガイドのサンプル: 書いたものが一覧に出る（%s）" : "ガイドのサンプル: 開き直しても残る（%s）", text("#list"));
            shot("script-notes-" + round);
            if (round == 1) close();
        }
        click(at("#list li"));
        say(until(() -> text("#list").isEmpty(), 3000), "ガイドのサンプル: 押すと消える（%s）", text("#list"));
        close();
    }

    /** 1 回の呼び出しは 200 ms で止まり、その間もゲームは描き続ける。 */
    private static void hang() {
        long before = CompatCheck.frameCount();
        double[] hang = at("#hang");
        CompatCheck.longestGap.set(0);
        click(hang);
        sleep(150);
        long during = CompatCheck.frameCount() - before, gap = CompatCheck.longestGap.get() / 1_000_000;
        say(during > 5 && gap < 150, "止まらないスクリプトの間も、ゲームは描き続ける（%d フレーム、最も長い間 %d ms）", during, gap);
        int tick = number("#tick");
        say(until(() -> number("#tick") > tick + 2, 3000), "止めた後も、ページは動く（%d → %d）", tick, number("#tick"));
        click(at("#add"));
        say(until(() -> "4".equals(text("#count")), 3000), "止めた後も、押せる（%s）", text("#count"));
    }

    /** 同じ HTML でも、サーバーが送れば動かない。 */
    private static void fromServer() {
        String html = McResourceText.find(null, FILE).text();
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.html(html).session("devtest_script_server")));
        until(() -> MC.screen instanceof UiScreen && at("#add") != null, 5000);
        sleep(500);
        click(at("#add"));
        sleep(500);
        say("script did not run".equals(text("#title")) && "0".equals(text("#count")) && "0".equals(text("#tick")), "サーバーが送った同じページでは動かない（%s、%s）", text("#title"), text("#count"));
        shot("script-server");
        close();
    }

    private static void open() {
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.template(PAGE).instance("devtest:script")));
        until(() -> at("#add") != null, 10_000);
    }

    private static void close() {
        press(InputConstants.KEY_ESCAPE, (char) 0);
        until(() -> on(() -> MC.screen == null), 3000);
    }

    private static int number(String selector) {
        String text = text(selector);
        return text.matches("[0-9]+") ? Integer.parseInt(text) : -1;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (java.io.IOException e) {
            return "";
        }
    }
}
