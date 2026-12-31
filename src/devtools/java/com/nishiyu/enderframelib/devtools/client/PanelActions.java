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
    private int wide = 3, high = 2;

    PanelActions(FrameProfile profile, PageTestCommand tests, AiCommand ai, ProblemWatch problems, ClientTools.DevKit devkit) {
        this.profile = profile;
        this.tests = tests;
        this.ai = ai;
        this.problems = problems;
        this.devkit = devkit;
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
            case "desktop" -> ClientTools.openDesktop();
            case "problems" -> problems.list(say);
            case "problems.server" -> send("ef dev problems server", to);
            case "tests" -> tests.run(tests.names(), to);
            case "tests.accept" -> tests.accept(to);
            case "ai.off" -> ai.off(to);
            case "ai.pages" -> ai.on(false, Component.translatable("enderframelib_devtools.panel.ai.next"), to);
            case "ai.game" -> ai.on(true, Component.translatable("enderframelib_devtools.panel.ai.next"), to);
            case "ai.copy" -> {
                Minecraft.getInstance().keyboardHandler.setClipboard(AiCommand.settings());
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            to.failed(Component.translatable("enderframelib_devtools.panel.place.look"));
            return;
        }
        BlockPos at = hit.getBlockPos().relative(hit.getDirection());
        Direction facing = hit.getDirection().getAxis().isHorizontal() ? hit.getDirection() : mc.player.getDirection().getOpposite();
        send("ef dev place " + at.getX() + " " + at.getY() + " " + at.getZ() + " " + facing.getName() + " " + wide + " " + high, to);
    }

    private static void send(String command, Answer to) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        mc.player.connection.sendCommand(command);
        to.say(Component.translatable("enderframelib_devtools.panel.sent", "/" + command));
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
    private static boolean serverHas(String... path) {
        var connection = Minecraft.getInstance().getConnection();
        CommandNode<?> at = connection == null ? null : connection.getCommands().getRoot();
        for (String each : path) at = at == null ? null : child(at, each);
        return at != null;
    }

    private static @Nullable CommandNode<?> child(CommandNode<?> of, String name) {
        CommandNode<?> found = of.getChild(name);
        return found != null || of.getRedirect() == null ? found : of.getRedirect().getChild(name);
    }
}
