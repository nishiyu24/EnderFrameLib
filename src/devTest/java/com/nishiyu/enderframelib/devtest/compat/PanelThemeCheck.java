package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.client.ConfigScreens;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.DevToolsConfig;
import com.nishiyu.enderframelib.resource.McResources;
import io.github.bulixengine.web.Element;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * F12 のパネルのテーマの実機の確認（{@code -Dcompat.check=looks}。EF15-3）。設定の画面で選ぶと、開いているパネルが替わることと、本物の Minecraft の書体で
 * 中身がはみ出さないことを見て、全てのテーマを撮る。色の濃さと、ほかの書体のはみ出しは、単体試験の {@code PanelThemeTest}。
 */
final class PanelThemeCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final DevToolsConfig CONFIG = DevToolsConfig.CURRENT;

    private PanelThemeCheck() {}

    static void run() {
        Path file = EnderConfigManager.getConfig(DevTools.MODID).filePath;
        byte[] kept = bytes(file);
        try {
            PanelCheck.shop();
            PanelCheck.f12();
            say(PanelCheck.opened(), "パネルが開く");
            String own = ground();
            say(own.equals("rgb(20, 24, 29)"), "選ぶまでは、今までの見た目（%s）", own);
            chosen(file);
            PanelCheck.closeAll();
            PanelCheck.shut();
            PanelCheck.shop();
            PanelCheck.f12();
            say(PanelCheck.opened(), "パネルを開き直す");
            all();
        } finally {
            CONFIG.panelTheme = DevToolsConfig.OWN;
            PanelCheck.shut();
            restore(file, kept);
        }
    }

    /** 設定の画面の欄を、本物の入力で選んで保存する。 */
    private static void chosen(Path file) {
        doing(() -> MC.setScreen(ConfigScreens.create(null, DevTools.MODID)));
        say(until(() -> on(() -> MC.screen instanceof EnderConfigScreen) && OnPage.at("select") != null, 10_000), "DevTools の設定の画面が開く");
        sleep(300);
        shot("looks-0-settings");
        OnPage.click(OnPage.at("select"));
        sleep(200);
        for (int i = 0; i < 3; i++) doing(() -> key(InputConstants.KEY_DOWN)); // devtools → dark → light → vanilla
        shot("looks-1-choosing");
        doing(() -> key(InputConstants.KEY_RETURN));
        sleep(200);
        OnPage.click(OnPage.at("[onclick=save_config]"));
        say(until(() -> CONFIG.panelTheme.equals("vanilla"), 3000), "保存すると、選んだテーマになる（%s）", CONFIG.panelTheme);
        say(new String(bytes(file)).contains("\"panelTheme\": \"vanilla\""), "設定ファイルに残る");
        say(until(() -> ground().equals("rgb(198, 198, 198)"), 3000), "開いているパネルが、すぐ替わる（%s）", ground());
    }

    private static void all() {
        for (String theme : McResources.THEMES) {
            CONFIG.panelTheme = theme;
            sleep(500);
            List<String> wide = new ArrayList<>();
            for (String tab : List.of("tools", "time", "elements")) {
                PanelCheck.button("tab:" + tab);
                PanelCheck.away();
                sleep(300);
                wide.addAll(wide(tab));
                if (!tab.equals("time")) shot("looks-" + theme + "-" + tab);
            }
            say(wide.isEmpty(), "テーマ %s で、ボタンも行もはみ出さない %s", theme, wide);
        }
    }

    private static List<String> wide(String tab) {
        return PanelCheck.read(p -> {
            List<String> out = new ArrayList<>();
            for (var each : p.dom().querySelectorAll(".mc-btn, .tabs button, .bar, .tabs, .which, .tools, .step, .pair")) {
                if (each instanceof Element at && at.getClientWidth() > 0 && at.getScrollWidth() > at.getClientWidth() + 1) out.add(tab + " " + at.getClassName() + " " + at.getTextContent().strip().split("\n")[0]);
            }
            return out;
        }, List.of(tab + " を読めない"));
    }

    private static String ground() { return PanelCheck.read(p -> p.dom().getDefaultView().getComputedStyle(p.dom().getBody()).getPropertyValue("background-color"), ""); }

    private static byte[] bytes(Path file) {
        try {
            return Files.exists(file) ? Files.readAllBytes(file) : new byte[0];
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void restore(Path file, byte[] kept) {
        try {
            if (kept.length == 0) Files.deleteIfExists(file);
            else Files.write(file, kept);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
