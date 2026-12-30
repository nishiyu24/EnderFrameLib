package com.nishiyu.enderframelib.devtools.client;

import static net.minecraft.commands.Commands.literal;

import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.client.desktop.LinuxDesktopScreen;
import com.nishiyu.enderframelib.devtools.devkit.WebDevKitExporter;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import java.io.IOException;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

/** DevTools のクライアントの側の起動と、{@code /ef dev} のうちクライアントで動くもの（本体だけのサーバーでも使える）。 */
public final class ClientTools {
    private ClientTools() {}

    public static void init(ClientEvents events) {
        DisplaySurfaces.init();
        FrameProfile profile = new FrameProfile();
        profile.listen(events);
        ProblemWatch problems = ProblemWatch.start(events);
        PageTestCommand tests = PageTestCommand.start(events);
        AiCommand ai = AiCommand.start(events);
        EnderFrameClientAPI.get().addCommand(DevTools.MODID, "dev", (dev, context) -> dev
                .then(literal("desktop").executes(run -> openDesktop()))
                .then(literal("devkit").executes(run -> exportDevKit(run.getSource())))
                .then(literal("problems").executes(run -> {
                    problems.list(line -> run.getSource().sendSuccess(() -> line, false));
                    return 1;
                }))
                .then(profile.command())
                .then(tests.command())
                .then(ai.command()));
    }

    private static int openDesktop() {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new LinuxDesktopScreen())); // チャットの画面が閉じた後
        return 1;
    }

    private static int exportDevKit(CommandSourceStack source) {
        try {
            String to = WebDevKitExporter.exportDevKit(Loader.gameFolder()).toAbsolutePath().toString();
            source.sendSuccess(() -> Component.translatable("commands.enderframelib_devtools.devkit.exported", to), false);
            return 1;
        } catch (IOException e) {
            source.sendFailure(Component.translatable("commands.enderframelib_devtools.devkit.failed", String.valueOf(e.getMessage())));
            return 0;
        }
    }
}
