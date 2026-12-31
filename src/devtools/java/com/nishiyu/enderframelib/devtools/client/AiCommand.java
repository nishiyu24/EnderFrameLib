package com.nishiyu.enderframelib.devtools.client;

import static net.minecraft.commands.Commands.literal;

import com.google.gson.GsonBuilder;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.ai.AiLink;
import com.nishiyu.enderframelib.devtools.ai.AiSign;
import com.nishiyu.enderframelib.devtools.mcp.McpMain;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

/**
 * AI のツールとつなぐかを決める口（EF13-8）。初めは切ってあり、{@code /ef dev ai on} か、起動の引数 {@code -Denderframelib.ai=true} で、その起動の間だけ
 * つなげる。使わせるのはページのツールだけで、ゲームそのもののツール（EF13-14）は、{@code on game} か {@code -Denderframelib.ai=game} と書いたときだけ。
 * {@code /ef dev ai} は、今の様子と、AI のツールにコピーする設定を出す。つながっている間は、画面の上に印と、AI が今したことを出す。
 */
final class AiCommand {
    private final AiLink link;

    /** @param game ゲームのフォルダー */
    AiCommand(Path game) { link = new AiLink(game); }

    static AiCommand start(ClientEvents events) {
        AiCommand command = new AiCommand(Loader.gameFolder());
        String wanted = System.getProperty("enderframelib.ai", "");
        if (wanted.equals("true") || wanted.equals("game")) events.tickEndUntil(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getOverlay() != null) return false; // 資源を読み終えるまで
            try {
                command.link.open(wanted.equals("game"));
            } catch (IOException e) {
                DevTools.LOGGER.error("AI tools cannot connect", e);
            }
            return true;
        });
        events.exiting(command.link::exiting);
        return command;
    }

    ArgumentBuilder<CommandSourceStack, ?> command() {
        return literal("ai").executes(run -> show(Answer.to(run.getSource())))
                .then(literal("on").executes(run -> on(false, copy(), Answer.to(run.getSource()))).then(literal("game").executes(run -> on(true, copy(), Answer.to(run.getSource())))))
                .then(literal("off").executes(run -> off(Answer.to(run.getSource()))));
    }

    AiLink link() { return link; }

    int off(Answer to) {
        link.close();
        to.say(Component.translatable("commands.enderframelib_devtools.ai.off"));
        return 1;
    }

    /**
     * @param playing ゲームそのもののツールも使わせるか
     * @param setup   AI のツールにコピーする設定の、取り方
     */
    int on(boolean playing, Component setup, Answer to) {
        try {
            link.open(playing);
        } catch (IOException e) {
            to.failed(Component.translatable("commands.enderframelib_devtools.ai.failed", String.valueOf(e.getMessage())));
            return 0;
        }
        to.say(Component.translatable("commands.enderframelib_devtools.ai.on"));
        return setup(setup, to);
    }

    private int show(Answer to) {
        if (!link.isOpen()) {
            to.say(Component.translatable("commands.enderframelib_devtools.ai.is_off", "/ef dev ai on"));
            return 1;
        }
        to.say(Component.translatable("commands.enderframelib_devtools.ai.is_on", link.connected()));
        return setup(copy(), to);
    }

    private int setup(Component setup, Answer to) {
        to.say(link.isPlaying() ? Component.translatable("commands.enderframelib_devtools.ai.game") : Component.translatable("commands.enderframelib_devtools.ai.pages", "/ef dev ai on game"));
        to.say(setup);
        to.say(Component.translatable("commands.enderframelib_devtools.ai.only_here").withStyle(ChatFormatting.GRAY));
        return 1;
    }

    /** チャットに出す、押すと設定をコピーする行。 */
    private static Component copy() {
        String settings = settings();
        Component copy = Component.literal("[").append(Component.translatable("commands.enderframelib_devtools.ai.copy")).append("]")
                .withStyle(style -> style.withColor(ChatFormatting.GREEN).withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, settings)));
        return Component.translatable("commands.enderframelib_devtools.ai.setup", copy);
    }

    /** 多くの AI のツールが読む形の設定（この Java と、この DevTools と、このゲームのフォルダー）。 */
    static String settings() {
        List<Path> files = Loader.modFiles(DevTools.MODID);
        String all = files.stream().map(p -> p.toAbsolutePath().toString()).distinct().collect(Collectors.joining(File.pathSeparator));
        List<String> start = files.size() == 1 && Files.isRegularFile(files.getFirst()) ? List.of("-jar", all) : List.of("-cp", all, McpMain.class.getName());
        return settings(Path.of(System.getProperty("java.home"), "bin", File.separatorChar == '\\' ? "java.exe" : "java"), start, Loader.gameFolder());
    }

    static String settings(Path java, List<String> start, Path game) {
        List<String> args = new ArrayList<>(start);
        args.addAll(List.of("--game", game.toAbsolutePath().normalize().toString()));
        return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(Map.of("mcpServers", Map.of("enderframelib", new Server(java.toString(), args))));
    }

    private record Server(String command, List<String> args) {}

    /** AI のツールがつながっているか（つながっている間は、いつも {@link #sign} を出す）。 */
    boolean connected() { return link.connected() > 0; }

    /** つながっている間の印（画面の上の真ん中）。どの物よりも手前に描く。 */
    void sign(GuiGraphics graphics) {
        Font font = Minecraft.getInstance().font;
        String done = link.sign().now();
        AiSign.Place pressed = link.sign().pressed();
        Component text = Component.translatable("enderframelib_devtools.ai.sign").append(done.isEmpty() ? "" : ": " + done);
        int w = font.width(text), x = (graphics.guiWidth() - w) / 2;
        graphics.fill(x - 4, 0, x + w + 4, 12, 0xE0204A87);
        graphics.drawString(font, text, x, 2, 0xFFFFFFFF, false);
        if (pressed != null) graphics.renderOutline((int) pressed.x() - 5, (int) pressed.y() - 5, 10, 10, 0xFFFF8A1E);
    }
}
