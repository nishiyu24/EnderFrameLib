package com.nishiyu.enderframelib.devtools.client;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.pagetest.PageTests;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

/**
 * 頁の試験（{@link PageTests}）を動かす口（EF13-4）。
 *
 * <ul>
 *   <li>{@code /ef dev test [名前]}: 動かし、結果をチャットに出す。{@code accept} で、最後に撮った絵を認める。</li>
 *   <li>起動の引数 {@code -Denderframelib.tests.run=true}: 起動したら全て動かし、ゲームを閉じる。1 つでも落ちれば終了コードは 1 で、頁を作る人の
 *       {@code gradlew} も落ちる。{@code accept} なら、撮った絵を全て認める。</li>
 * </ul>
 * 試験を置くフォルダーは {@code -Denderframelib.tests=<フォルダー>}。書かなければ、ゲームのフォルダーの {@code enderframelib/tests}。
 */
final class PageTestCommand {
    private final PageTests tests;
    private final AtomicBoolean running = new AtomicBoolean();

    private PageTestCommand(PageTests tests) { this.tests = tests; }

    static PageTestCommand start(ClientEvents events) {
        Path ours = Loader.gameFolder().resolve("enderframelib");
        String folder = System.getProperty("enderframelib.tests", "");
        PageTestCommand command = new PageTestCommand(new PageTests(folder.isBlank() ? ours.resolve("tests") : Path.of(folder), ours.resolve("test-results")));
        String run = System.getProperty("enderframelib.tests.run", "false");
        if (!run.equals("false")) events.tickEndUntil(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getOverlay() != null || mc.screen == null) return false; // 資源を読み終えて、初めの画面が出るまで
            command.runAndExit(run.equals("accept"));
            return true;
        });
        return command;
    }

    ArgumentBuilder<CommandSourceStack, ?> command() {
        return literal("test").executes(run -> run(run.getSource(), tests.names()))
                .then(literal("accept").executes(run -> accept(run.getSource())))
                .then(argument("name", StringArgumentType.word()).suggests((context, builder) -> SharedSuggestionProvider.suggest(tests.names(), builder))
                        .executes(run -> run(run.getSource(), List.of(StringArgumentType.getString(run, "name")))));
    }

    private int run(CommandSourceStack source, List<String> names) {
        if (names.isEmpty()) {
            source.sendFailure(Component.translatable("commands.enderframelib_devtools.test.none", tests.tests().toAbsolutePath().toString()));
            return 0;
        }
        if (!tests.names().containsAll(names)) {
            source.sendFailure(Component.translatable("commands.enderframelib_devtools.test.unknown", String.join(", ", names)));
            return 0;
        }
        Consumer<Component> say = line -> ClientLogicThreads.toGame(() -> source.sendSuccess(() -> line, false));
        boolean started = inBackground(() -> {
            int bad = runAll(names, say);
            if (bad > 0) say.accept(Component.translatable("commands.enderframelib_devtools.test.look", tests.results().toAbsolutePath().toString(), "/ef dev test accept"));
        });
        if (!started) source.sendFailure(Component.translatable("commands.enderframelib_devtools.test.running"));
        return started ? 1 : 0;
    }

    private int accept(CommandSourceStack source) {
        if (running.get()) {
            source.sendFailure(Component.translatable("commands.enderframelib_devtools.test.running"));
            return 0;
        }
        try {
            int changed = tests.accept(tests.names());
            source.sendSuccess(() -> Component.translatable("commands.enderframelib_devtools.test.accepted", changed), false);
            return 1;
        } catch (IOException e) {
            source.sendFailure(Component.translatable("commands.enderframelib_devtools.test.failed", String.valueOf(e.getMessage())));
            return 0;
        }
    }

    /** 順に動かし、結果を 1 行ずつ出す。答えは、落ちた数。 */
    private int runAll(List<String> names, Consumer<Component> say) {
        int bad = 0;
        for (String name : names) {
            PageTests.Result result = tests.run(name);
            if (result.good()) continue;
            bad++;
            say.accept(Component.translatable("commands.enderframelib_devtools.test.bad", name).withStyle(ChatFormatting.RED));
            for (String wrong : result.wrong()) say.accept(Component.literal("  " + wrong));
        }
        say.accept(Component.translatable("commands.enderframelib_devtools.test.done", names.size() - bad, names.size()));
        return bad;
    }

    private void runAndExit(boolean accept) {
        inBackground(() -> {
            int code = 1;
            try {
                List<String> names = tests.names();
                Consumer<Component> log = line -> DevTools.LOGGER.info("[page tests] {}", line.getString());
                if (names.isEmpty()) DevTools.LOGGER.error("[page tests] no tests in {}", tests.tests().toAbsolutePath());
                else if (runAll(names, log) == 0) code = 0;
                if (accept && code != 0 && !names.isEmpty()) {
                    DevTools.LOGGER.info("[page tests] accepted {} new pictures in {}", tests.accept(names), tests.tests().toAbsolutePath());
                    if (runAll(names, log) == 0) code = 0; // 絵のほかにも、合わないことがあるかもしれない
                }
                if (code != 0) DevTools.LOGGER.error("[page tests] the pictures are in {}", tests.results().toAbsolutePath());
            } catch (IOException | RuntimeException e) {
                DevTools.LOGGER.error("[page tests] could not run", e);
            } finally {
                if (code != 0) Runtime.getRuntime().addShutdownHook(new Thread(() -> Runtime.getRuntime().halt(1))); // 普通に終わったゲームは、いつも 0 を返す
                Minecraft mc = Minecraft.getInstance();
                mc.execute(mc::stop); // 描画のスレッドで System.exit を呼ぶと、GL を片付けないまま落ちる
            }
        });
    }

    /** 裏のスレッドで動かす（頁を操作する側は、ゲームの答えを待つ）。もう動いていれば、動かさずに false。 */
    private boolean inBackground(Runnable task) {
        if (!running.compareAndSet(false, true)) return false;
        Thread thread = new Thread(() -> {
            try {
                task.run();
            } catch (RuntimeException e) {
                DevTools.LOGGER.error("page tests stopped", e);
            } finally {
                running.set(false);
            }
        }, "enderframe-page-tests");
        thread.setDaemon(true);
        thread.start();
        return true;
    }
}
