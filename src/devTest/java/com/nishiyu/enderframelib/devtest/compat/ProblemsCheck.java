package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientWebManager;
import io.github.bulixengine.web.HTMLElement;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * わざと壊した頁の間違いが、ログを開かずに全て分かるか（{@code -Dcompat.check=problems}。EF13-2）。頁は {@code devtest_broken.html}。
 */
final class ProblemsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String ID = "problems:broken", PAGE = "enderframelib:enderframe_ui/devtest_broken.";
    /** チャットに出るはずのもの（書いてある所と、間違い）。 */
    private static final List<List<String>> WANTED = List.of(List.of(PAGE + "html:7", "colour: white"), List.of(PAGE + "html:11", "font-size: 20xp"), List.of(PAGE + "css:2", "h1:hovr"),
            List.of(PAGE + "css:3", "@meda (min-width: 1px)"), List.of(PAGE + "html:5", "devtest_gone.css"), List.of(PAGE + "html:12", "devtest_gone.png"),
            List.of("ProblemsCheck.java:", "nothing to buy"), List.of("ProblemsCheck.java:", "nothing to sell"));

    private ProblemsCheck() {}

    static void run() {
        doing(() -> MC.gui.getChat().clearMessages(false));
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.template("enderframelib:devtest_broken").instance(ID)).onAction("sell", (who, data) -> { throw new IllegalStateException("nothing to sell"); }));
        if (!until(() -> ClientWebManager.getSession(ID) != null && on(() -> MC.screen != null), 10_000)) {
            say(false, "壊した頁が開かない");
            return;
        }
        ClientWebManager.getSession(ID).post(() -> {
            ClientWebManager.getSession(ID).element("buy").addEventListener("click", e -> { throw new IllegalStateException("nothing to buy"); });
            for (String button : List.of("buy", "sell")) ((HTMLElement) ClientWebManager.getSession(ID).element(button)).click();
        });
        say(until(() -> PagesCheck.chat().contains(ID), 10_000), "間違いがあると、チャットに知らせが出る");
        frames(60);
        shot("problems-closed");
        doing(() -> key(InputConstants.KEY_F12));
        frames(10);
        shot("problems-f12");
        doing(() -> key(InputConstants.KEY_F12));
        List<String> lines = List.of(PagesCheck.answer("ef dev problems", ID).split(" / "));
        frames(10);
        for (List<String> wanted : WANTED) say(lines.stream().anyMatch(line -> wanted.stream().allMatch(line::contains)), "/ef dev problems に出る: %s", wanted);
        doing(() -> key(InputConstants.KEY_ESCAPE));
        until(() -> on(() -> MC.screen == null), 3000);
        OnPage.press(InputConstants.KEY_T, (char) 0); // チャットを開く
        frames(20);
        shot("problems-list");
        doing(() -> MC.setScreen(null));
        ClientWebManager.clearSession(ID);
    }
}
