package com.nishiyu.enderframelib.devtools.client;

import com.mojang.brigadier.tree.CommandNode;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.panel.PanelTools;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

/**
 * パネルのツールのボタン（EF13-12）。クライアントのツールは、コマンドと同じ中身を呼ぶ。ワールドに物を置く・渡すものは、サーバーがするので、コマンドを送る:
 * 権限も、値の確かめも、打ったときと同じ。
 */
final class PanelActions implements PanelTools {
    private static final String TEST = "test/";
    /** 置く画面の大きさの上限（ブロック。{@code /ef dev place} と同じ）。 */
    private static final int MOST_BLOCKS = 16;

    private final FrameProfile profile;
    private final PageTestCommand tests;
    private final AiCommand ai;
    private final ProblemWatch problems;
    private final ClientTools.DevKit devkit;
    private final Game game;
    private int wide = 3, high = 2;

    /** ボタンがゲームに頼むこと（試験は替える）。Minecraft のスレッド。 */
    interface Game {
        /** コマンドを、プレイヤーが打ったときと同じに送る。ワールドにいなければ、送らずに false。 */
        boolean send(String command);

        /** 見ているブロックの面（無ければ null）。 */
        @Nullable BlockHitResult looksAt();

        /** プレイヤーの向き。 */
        Direction facing();

        /** 今のサーバーで、この人が使えるコマンド（ワールドにいなければ null）。 */
        @Nullable CommandNode<?> commands();

        /** AI のツールの設定をコピーする。 */
        void copyAiSettings();

        void openDesktop();

        void openThemes();
    }

    /** 26.x は、ボタンを作るとき（MOD の起動の間）には Minecraft が無いので、頼まれるたびに引く。 */
    private static final class InGame implements Game {
        @Override
        public boolean send(String command) {
            var player = Minecraft.getInstance().player;
            if (player != null) player.connection.sendCommand(command);
            return player != null;
        }

        @Override
        public @Nullable BlockHitResult looksAt() {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit : null;
        }

        @Override public Direction facing() { return Minecraft.getInstance().player.getDirection(); }

        @Override
        public @Nullable CommandNode<?> commands() {
            var connection = Minecraft.getInstance().getConnection();
            return connection == null ? null : connection.getCommands().getRoot();
        }

        @Override public void copyAiSettings() { Minecraft.getInstance().keyboardHandler.setClipboard(AiCommand.settings()); }

        @Override public void openDesktop() { ClientTools.openDesktop(); }

        @Override public void openThemes() { ClientTools.openThemes(); }
    }

    PanelActions(FrameProfile profile, PageTestCommand tests, AiCommand ai, ProblemWatch problems, ClientTools.DevKit devkit) { this(profile, tests, ai, problems, devkit, new InGame()); }

    PanelActions(FrameProfile profile, PageTestCommand tests, AiCommand ai, ProblemWatch problems, ClientTools.DevKit devkit, Game game) {
        this.profile = profile;
        this.tests = tests;
        this.ai = ai;
        this.problems = problems;
        this.devkit = devkit;
        this.game = game;
    }

    @Override
    public void run(String name, Consumer<Component> say) {
        Answer to = say::accept;
        if (name.startsWith(TEST)) {
            tests.run(List.of(name.substring(TEST.length())), to);
            return;
        }
        switch (name) {
            case "profile.start" -> profile.start(to);
            case "profile.report" -> profile.report(to);
            case "profile.stop" -> profile.stop(to);
            case "profile.reset" -> profile.clear(to);
            case "devkit" -> devkit.export(to);
            case "themes" -> game.openThemes();
            case "desktop" -> game.openDesktop();
            case "problems" -> problems.list(say);
            case "problems.server" -> send("ef dev problems server", to);
            case "tests" -> tests.run(tests.names(), to);
            case "tests.accept" -> tests.accept(to);
            case "ai.off" -> ai.off(to);
            case "ai.pages" -> ai.on(false, Component.translatable("enderframelib_devtools.panel.ai.next"), to);
            case "ai.game" -> ai.on(true, Component.translatable("enderframelib_devtools.panel.ai.next"), to);
            case "ai.copy" -> {
                game.copyAiSettings();
                to.say(Component.translatable("enderframelib_devtools.panel.ai.copied"));
            }
            case "rod" -> send("give @s " + DevTools.MODID + ":display_rod", to);
            case "item" -> send("ef dev item", to);
            case "place" -> place(to);
            case "place.wider" -> wide = Math.min(MOST_BLOCKS, wide + 1);
            case "place.narrower" -> wide = Math.max(1, wide - 1);
            case "place.taller" -> high = Math.min(MOST_BLOCKS, high + 1);
            case "place.shorter" -> high = Math.max(1, high - 1);
            default -> DevTools.LOGGER.warn("there is no tool {}", name);
        }
    }

    /** 見ている面の手前に、こちらを向けて置く。 */
    private void place(Answer to) {
        BlockHitResult hit = game.looksAt();
        if (hit == null) {
            to.failed(Component.translatable("enderframelib_devtools.panel.place.look"));
            return;
        }
        BlockPos at = hit.getBlockPos().relative(hit.getDirection());
        Direction facing = hit.getDirection().getAxis().isHorizontal() ? hit.getDirection() : game.facing().getOpposite();
        send("ef dev place " + at.getX() + " " + at.getY() + " " + at.getZ() + " " + facing.getName() + " " + wide + " " + high, to);
    }

    private void send(String command, Answer to) {
        if (game.send(command)) to.say(Component.translatable("enderframelib_devtools.panel.sent", "/" + command));
    }

    @Override
    public Map<String, Object> state() {
        boolean open = ai.link().isOpen();
        return Map.ofEntries(Map.entry("measuring", profile.measuring()), Map.entry("not_measuring", !profile.measuring()),
                Map.entry("ai_off", !open), Map.entry("ai_pages", open && !ai.link().isPlaying()), Map.entry("ai_game", open && ai.link().isPlaying()),
                Map.entry("tests", tests.names().stream().map(name -> Map.of("name", name)).toList()), Map.entry("has_tests", !tests.names().isEmpty()),
                Map.entry("no_world", !serverHas("give") && !serverHas("ef", "dev", "item")), Map.entry("can_give", serverHas("give")), Map.entry("can_item", serverHas("ef", "dev", "item")),
                Map.entry("can_place", serverHas("ef", "dev", "place")), Map.entry("place_wide", wide), Map.entry("place_high", high));
    }

    /** 今のサーバーに、この人が使えるコマンドがあるか（サーバーは、使えるものだけを送ってくる）。 */
    private boolean serverHas(String... path) {
        CommandNode<?> at = game.commands();
        for (String each : path) at = at == null ? null : child(at, each);
        return at != null;
    }

    private static @Nullable CommandNode<?> child(CommandNode<?> of, String name) {
        CommandNode<?> found = of.getChild(name);
        return found != null || of.getRedirect() == null ? found : of.getRedirect().getChild(name);
    }
}
