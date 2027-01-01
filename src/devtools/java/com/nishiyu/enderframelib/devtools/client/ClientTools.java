package com.nishiyu.enderframelib.devtools.client;

import static net.minecraft.commands.Commands.literal;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.client.ConfigScreens;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.PageTool;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.DevToolsConfig;
import com.nishiyu.enderframelib.devtools.client.desktop.LinuxDesktopScreen;
import com.nishiyu.enderframelib.devtools.devkit.WebDevKitExporter;
import com.nishiyu.enderframelib.devtools.panel.DevPanel;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.ClientRegistration;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** DevTools のクライアントの側の起動と、{@code /ef dev} のうちクライアントで動くもの（本体だけのサーバーでも使える）。 */
public final class ClientTools {
    private ClientTools() {}

    public static void init(ClientEvents events, ClientRegistration mod) {
        DisplaySurfaces.init();
        EnderConfigManager.register(DevTools.MODID, DevToolsConfig.class, DevToolsConfig.CURRENT);
        ConfigScreens.register(DevTools.MODID);
        FrameProfile profile = new FrameProfile();
        profile.listen(events);
        ProblemWatch problems = ProblemWatch.start(events);
        PageTestCommand tests = PageTestCommand.start(events);
        AiCommand ai = AiCommand.start(events);
        DevKit devkit = new DevKit(Loader.gameFolder());
        KeyMapping key = mod.key("key.enderframelib_devtools.panel", InputConstants.KEY_F12);
        if (PageTool.get() instanceof DevPanel panel) panel.start(events, key, problems, new PanelActions(profile, tests, ai, problems, devkit));
        events.aboveEverything(ai::connected, ai::sign); // パネルより手前
        EnderFrameClientAPI.get().addCommand(DevTools.MODID, "dev", (dev, context) -> dev
                .then(literal("desktop").executes(run -> openDesktop()))
                .then(literal("themes").executes(run -> openThemes()))
                .then(literal("devkit").executes(run -> devkit.export(Answer.to(run.getSource()))))
                .then(literal("problems").executes(run -> {
                    problems.list(line -> run.getSource().sendSuccess(() -> line, false));
                    return 1;
                }))
                .then(profile.command())
                .then(tests.command())
                .then(ai.command()));
    }

    static int openDesktop() {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new LinuxDesktopScreen())); // チャットの画面が閉じた後
        return 1;
    }

    static int openThemes() {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new ThemesScreen()));
        return 1;
    }

    /** ブラウザで試すためのファイル。 */
    record DevKit(Path folder) {
        int export(Answer to) {
            try {
                to.say(Component.translatable("commands.enderframelib_devtools.devkit.exported", WebDevKitExporter.exportDevKit(folder).toAbsolutePath().toString()));
                return 1;
            } catch (IOException e) {
                to.failed(Component.translatable("commands.enderframelib_devtools.devkit.failed", String.valueOf(e.getMessage())));
                return 0;
            }
        }
    }
}
