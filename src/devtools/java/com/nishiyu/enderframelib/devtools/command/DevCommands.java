package com.nishiyu.enderframelib.devtools.command;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.display.DisplayContent;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.server.BlockScreens;
import com.nishiyu.enderframelib.server.CommandArgs;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import com.nishiyu.enderframelib.server.IdArgument;
import com.nishiyu.enderframelib.server.ScreenCommands;
import com.nishiyu.enderframelib.server.UiOpener;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * {@code /ef dev place}（ディスプレイブロックを並べてページを映す）・{@code /ef dev item}（ページを映した空アイテムを渡す）・{@code /ef dev problems server}。置いた画面の操作は、本体の
 * {@code /ef screen}・{@code /ef item} で行う。
 */
public final class DevCommands {
    /** ページを省いたときのサンプル。 */
    private static final ResourceLocation SAMPLE = ResourceLocation.fromNamespaceAndPath(DevTools.MODID, "showcase");

    /** 映すページ。大きさの 0 と空の ID は、任せる。 */
    private record Page(ResourceLocation ui, int width, int height, String id) {}

    private interface Shows {
        int run(CommandContext<CommandSourceStack> run, Page page) throws CommandSyntaxException;
    }

    private DevCommands() {}

    public static void add() {
        EnderFrameAPI.get().addCommand(DevTools.MODID, "dev", (dev, context) -> build(dev));
    }

    static void build(LiteralArgumentBuilder<CommandSourceStack> dev) {
        dev
                // /ef dev problems server （開いているページの、サーバーの側のエラー。server の無い方は、打った人のクライアントが答える）
                .then(literal("problems").then(literal("server").executes(run -> problems(run.getSource()))))
                // /ef dev place <pos> <facing> <blocks_w> <blocks_h> [<ui_id> [<px_w> <px_h> [<session_id>]]]
                .then(literal("place").then(argument("pos", BlockPosArgument.blockPos())
                        .then(argument("facing", StringArgumentType.word()).suggests(EnderFrameCommands.SUGGEST_FACING)
                                .then(argument("blocks_w", IntegerArgumentType.integer(1, 16))
                                        .then(withPage(argument("blocks_h", IntegerArgumentType.integer(1, 16)), DevCommands::place))))))
                // /ef dev item [<targets> [<ui_id> [<px_w> <px_h> [<session_id>]]]]
                .then(literal("item").executes(run -> give(run.getSource(), List.of(run.getSource().getPlayerOrException()), new Page(SAMPLE, 0, 0, "")))
                        .then(withPage(argument("targets", EntityArgument.players()), (run, page) -> give(run.getSource(), EntityArgument.getPlayers(run, "targets"), page))));
    }

    private static int problems(CommandSourceStack source) {
        Map<String, List<PageProblem>> found = new TreeMap<>();
        for (String id : UIStateManager.stateIds()) {
            UIStateImpl state = UIStateManager.find(id);
            if (state != null) found.put(id, state.problems().list());
        }
        ProblemLines.all(found).forEach(line -> source.sendSuccess(() -> line, false));
        return 1;
    }

    /** {@code at} と、その後ろの {@code [<ui_id> [<px_w> <px_h> [<session_id>]]]}。 */
    private static <T extends ArgumentBuilder<CommandSourceStack, T>> T withPage(T at, Shows shows) {
        return at.executes(run -> shows.run(run, new Page(SAMPLE, 0, 0, "")))
                .then(argument("ui_id", ResourceLocationArgument.id()).suggests(EnderFrameCommands.SUGGEST_DATAPACK_UIS)
                        .executes(run -> shows.run(run, new Page(ResourceLocationArgument.getId(run, "ui_id"), 0, 0, "")))
                        .then(argument("px_w", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_WIDTH))
                                .then(argument("px_h", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_HEIGHT))
                                        .executes(run -> shows.run(run, sized(run, "")))
                                        .then(argument("session_id", IdArgument.id())
                                                .executes(run -> shows.run(run, sized(run, StringArgumentType.getString(run, "session_id"))))))));
    }

    private static Page sized(CommandContext<CommandSourceStack> run, String id) {
        return new Page(ResourceLocationArgument.getId(run, "ui_id"), IntegerArgumentType.getInteger(run, "px_w"), IntegerArgumentType.getInteger(run, "px_h"), id);
    }

    private static int place(CommandContext<CommandSourceStack> run, Page page) throws CommandSyntaxException {
        CommandSourceStack source = run.getSource();
        BlockPos origin = BlockPosArgument.getLoadedBlockPos(run, "pos");
        String asked = StringArgumentType.getString(run, "facing");
        Direction facing = ScreenCommands.parseHorizontalFacing(asked);
        if (facing == null) {
            source.sendFailure(Component.translatable("commands.enderframelib.screen.facing", asked));
            return 0;
        }
        ServerLevel level = source.getLevel();
        if (!CommandArgs.canLoad(source, ScreenCommands.pageId(level, origin, page.id), page.ui)) return 0; // ワールドに触る前に
        int width = IntegerArgumentType.getInteger(run, "blocks_w"), height = IntegerArgumentType.getInteger(run, "blocks_h");
        EnderScreenBlockEntity master = BlockScreens.place(level, DisplayContent.DISPLAY_BLOCK, origin, facing, width, height);
        if (master != null && !ScreenCommands.showPage(source, master, page.ui, page.width, page.height, page.id)) return 0;
        source.sendSuccess(() -> Component.translatable("commands.enderframelib_devtools.screen.placed", width, height, origin.toShortString(), facing.getName(), page.ui.toString()), true);
        return 1;
    }

    private static int give(CommandSourceStack source, Collection<ServerPlayer> targets, Page page) {
        String id = page.id.isEmpty() ? UiOpener.nameOf("item_", page.ui) : page.id;
        if (!CommandArgs.canLoad(source, id, page.ui)) return 0;
        UiOpener.loadSavedUi(source.getServer(), id, page.ui, page.width > 0 ? page.width : EnderFrameCommands.SURFACE_DEFAULT_WIDTH,
                page.height > 0 ? page.height : EnderFrameCommands.SURFACE_DEFAULT_HEIGHT);
        for (ServerPlayer player : targets) {
            ItemStack stack = DisplayContent.BLANK_ITEM.createStack(id);
            stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.enderframelib_devtools.blank_item.named", page.ui.toString()));
            if (!player.getInventory().add(stack)) player.drop(stack, false);
            UiOpener.showContent(player, id);
        }
        source.sendSuccess(() -> Component.translatable("commands.enderframelib_devtools.item.given", page.ui.toString(), id, targets.size()), true);
        return targets.size();
    }
}
