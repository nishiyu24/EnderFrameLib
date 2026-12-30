package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Locale;

/** {@code /ef screen}（ブロックに貼った画面）の木の組み立てと実装。{@link EnderFrameCommands} から分けた（M5-9b）。 */
public final class ScreenCommands {

    private ScreenCommands() {}

    // ==========================================
    // 2. screen (または block) — ブロックスクリーン操作
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildScreen(String literalName) {
        return Commands.literal(literalName)
                // /ef screen place <pos> <facing> <blocks_w> <blocks_h> [<ui_id> [<px_w> <px_h> [<session_id>]]]
                .then(Commands.literal("place")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("facing", StringArgumentType.word())
                                        .suggests(EnderFrameCommands.SUGGEST_FACING)
                                        .then(Commands.argument("blocks_w", IntegerArgumentType.integer(1, 16))
                                                .then(Commands.argument("blocks_h", IntegerArgumentType.integer(1, 16))
                                                        .executes(ctx -> placeBlockScreen(
                                                                ctx.getSource(),
                                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                                CommandArgs.str(ctx, "facing"),
                                                                CommandArgs.num(ctx, "blocks_w"),
                                                                CommandArgs.num(ctx, "blocks_h"),
                                                                EnderFrameCommands.DEFAULT_SURFACE_UI,
                                                                0, 0, ""))
                                                        .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                                                .suggests(EnderFrameCommands.SUGGEST_DATAPACK_UIS)
                                                                .executes(ctx -> placeBlockScreen(
                                                                        ctx.getSource(),
                                                                        BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                                        CommandArgs.str(ctx, "facing"),
                                                                        CommandArgs.num(ctx, "blocks_w"),
                                                                        CommandArgs.num(ctx, "blocks_h"),
                                                                        CommandArgs.uiId(ctx),
                                                                        0, 0, ""))
                                                                .then(Commands.argument("px_w", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_WIDTH))
                                                                        .then(Commands.argument("px_h", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_HEIGHT))
                                                                                .executes(ctx -> placeBlockScreen(
                                                                                        ctx.getSource(),
                                                                                        BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                                                        CommandArgs.str(ctx, "facing"),
                                                                                        CommandArgs.num(ctx, "blocks_w"),
                                                                                        CommandArgs.num(ctx, "blocks_h"),
                                                                                        CommandArgs.uiId(ctx),
                                                                                        CommandArgs.num(ctx, "px_w"),
                                                                                        CommandArgs.num(ctx, "px_h"),
                                                                                        ""))
                                                                                .then(Commands.argument("session_id", IdArgument.id())
                                                                                        .executes(ctx -> placeBlockScreen(
                                                                                                ctx.getSource(),
                                                                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                                                                CommandArgs.str(ctx, "facing"),
                                                                                                CommandArgs.num(ctx, "blocks_w"),
                                                                                                CommandArgs.num(ctx, "blocks_h"),
                                                                                                CommandArgs.uiId(ctx),
                                                                                                CommandArgs.num(ctx, "px_w"),
                                                                                                CommandArgs.num(ctx, "px_h"),
                                                                                                CommandArgs.str(ctx, "session_id"))))
                                                                        )
                                                                )
                                                        )
                                                )
                                        )
                                )
                        )
                )
                // /ef screen load <pos> <ui_id> [<px_w> <px_h> [<session_id>]]
                .then(Commands.literal("load")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                        .suggests(EnderFrameCommands.SUGGEST_DATAPACK_UIS)
                                        .executes(ctx -> loadBlockScreenUi(
                                                ctx.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                CommandArgs.uiId(ctx), 0, 0, ""))
                                        .then(Commands.argument("px_w", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_WIDTH))
                                                .then(Commands.argument("px_h", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_HEIGHT))
                                                        .executes(ctx -> loadBlockScreenUi(
                                                                ctx.getSource(),
                                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                                CommandArgs.uiId(ctx), CommandArgs.num(ctx, "px_w"), CommandArgs.num(ctx, "px_h"), ""))
                                                        .then(Commands.argument("session_id", IdArgument.id())
                                                                .executes(ctx -> loadBlockScreenUi(
                                                                        ctx.getSource(),
                                                                        BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                                        CommandArgs.uiId(ctx), CommandArgs.num(ctx, "px_w"), CommandArgs.num(ctx, "px_h"), CommandArgs.str(ctx, "session_id"))))
                                                )
                                        )
                                )
                        )
                )
                // /ef screen draw <pos> [<facing>]
                .then(Commands.literal("draw")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> drawBlockScreen(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), ""))
                                .then(Commands.argument("facing", StringArgumentType.word())
                                        .suggests(EnderFrameCommands.SUGGEST_FACING)
                                        .executes(ctx -> drawBlockScreen(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), CommandArgs.str(ctx, "facing"))))
                        )
                )
                // /ef screen template <pos> <template_id>
                .then(Commands.literal("template")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("template_id", ResourceLocationArgument.id())
                                        .suggests(EnderFrameCommands.SUGGEST_DATAPACK_UIS)
                                        .executes(ctx -> setBlockScreenTemplate(
                                                ctx.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                ResourceLocationArgument.getId(ctx, "template_id").toString())))
                        )
                )
                // /ef screen info <pos>
                .then(Commands.literal("info")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> infoBlockScreen(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos")))
                        )
                )
                // /ef screen clear <pos> [<destroy_blocks>]
                .then(Commands.literal("clear")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> clearBlockScreen(ctx.getSource(), BlockPosArgument.getLoadedBlockPos(ctx, "pos"), false))
                                .then(Commands.argument("destroy_blocks", BoolArgumentType.bool())
                                        .executes(ctx -> clearBlockScreen(
                                                ctx.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                BoolArgumentType.getBool(ctx, "destroy_blocks"))))
                        )
                );
    }

    // ==========================================
    // 実装: ブロックスクリーン操作
    // ==========================================

    static Direction parseHorizontalFacing(String raw) {
        if (raw == null) return null;
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "north", "n" -> Direction.NORTH;
            case "south", "s" -> Direction.SOUTH;
            case "east", "e" -> Direction.EAST;
            case "west", "w" -> Direction.WEST;
            default -> null;
        };
    }

    static int placeBlockScreen(
            CommandSourceStack source,
            BlockPos origin,
            String facingStr,
            int blocksW,
            int blocksH,
            ResourceLocation uiId,
            int pxW,
            int pxH,
            String customSessionId
    ) {
        Direction facing = parseHorizontalFacing(facingStr);
        if (facing == null) {
            return Replies.fail(source, "screen.facing", facingStr);
        }
        ServerLevel level = source.getLevel();
        if (!CommandArgs.canLoad(source, pageId(level, origin, customSessionId), uiId)) return 0;
        EnderScreenBlockEntity master = BlockScreens.place(level, BuiltInRegistries.BLOCK.get(EnderFrameCommands.SCREEN_BLOCK_ID), origin, facing, blocksW, blocksH);
        if (master != null && !showPage(source, master, uiId, pxW, pxH, customSessionId)) return 0;
        Replies.done(source, "screen.placed", blocksW, blocksH, origin.toShortString(), facing.getName(), uiId);
        return 1;
    }

    static int loadBlockScreenUi(
            CommandSourceStack source,
            BlockPos pos,
            ResourceLocation uiId,
            int pxW,
            int pxH,
            String customSessionId
    ) {
        ServerLevel level = source.getLevel();
        BlockEntity rawBe = level.getBlockEntity(pos);
        if (!(rawBe instanceof EnderScreenBlockEntity screenBe)) {
            return Replies.fail(source, "screen.none", pos.toShortString());
        }
        if (!CommandArgs.canLoad(source, pageId(level, pos, customSessionId), uiId)) return 0;
        if (!screenBe.isActive()) {
            EnderScreenBlockEntity.draw(level, pos);
        }
        BlockPos masterPos = screenBe.getScreenMasterPos() != null ? screenBe.getScreenMasterPos() : pos;
        if (!(level.getBlockEntity(masterPos) instanceof EnderScreenBlockEntity master)) {
            return Replies.fail(source, "screen.no_master", masterPos.toShortString());
        }
        if (!showPage(source, master, uiId, pxW, pxH, customSessionId)) return 0;

        Replies.done(source, "screen.loaded", uiId, masterPos.toShortString(), master.getSessionId(), master.getUiWidth(), master.getUiHeight());
        return 1;
    }

    /** {@code pos} の画面に映す頁の ID。省けば、今の画面に付けてある ID。それも無ければ空（置く場所から決まる）。 */
    private static String pageId(ServerLevel level, BlockPos pos, String customSessionId) {
        if (!customSessionId.isEmpty() || !(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity be)
                || !(level.getBlockEntity(be.getScreenMasterPos()) instanceof EnderScreenBlockEntity master) || master.getCustomSessionId() == null) return customSessionId;
        return master.getCustomSessionId();
    }

    /** {@link BlockScreens#show}。映せなければ、理由を知らせて false。 */
    private static boolean showPage(CommandSourceStack source, EnderScreenBlockEntity master, ResourceLocation uiId, int pxW, int pxH, String customSessionId) {
        if (BlockScreens.show(master, uiId, pxW, pxH, customSessionId)) return true;
        Replies.fail(source, "ui.conflict", master.getSessionId());
        return false;
    }

    static int drawBlockScreen(CommandSourceStack source, BlockPos pos, String facingStr) {
        ServerLevel level = source.getLevel();
        if (!(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity screenBe)) {
            return Replies.fail(source, "screen.none", pos.toShortString());
        }
        if (facingStr != null && !facingStr.isEmpty()) {
            Direction facing = parseHorizontalFacing(facingStr);
            if (facing == null) {
                return Replies.fail(source, "screen.facing", facingStr);
            }
            screenBe.setFacing(facing);
        }
        EnderScreenBlockEntity.draw(level, pos);
        BlockPos masterPos = screenBe.getScreenMasterPos() != null ? screenBe.getScreenMasterPos() : pos;
        if (level.getBlockEntity(masterPos) instanceof EnderScreenBlockEntity master && master.getDatapackUiId() != null) {
            BlockScreens.ensurePage(master);
        }
        Replies.done(source, "screen.formed", masterPos.toShortString(), screenBe.getScreenWidth(), screenBe.getScreenHeight(), screenBe.getSessionId());
        return 1;
    }

    static int setBlockScreenTemplate(CommandSourceStack source, BlockPos pos, String templateId) {
        ServerLevel level = source.getLevel();
        if (!(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity screenBe)) {
            return Replies.fail(source, "screen.none", pos.toShortString());
        }
        if (!screenBe.isActive()) {
            EnderScreenBlockEntity.draw(level, pos);
        }
        BlockPos masterPos = screenBe.getScreenMasterPos() != null ? screenBe.getScreenMasterPos() : pos;
        if (!(level.getBlockEntity(masterPos) instanceof EnderScreenBlockEntity master)) {
            return Replies.fail(source, "screen.no_master", masterPos.toShortString());
        }
        master.setCustomTemplateId(templateId);
        Replies.done(source, "screen.template_set", templateId, masterPos.toShortString());
        return 1;
    }

    static int infoBlockScreen(CommandSourceStack source, BlockPos pos) {
        ServerLevel level = source.getLevel();
        BlockEntity rawBe = level.getBlockEntity(pos);
        if (!(rawBe instanceof WebScreenBlockEntity screenBe)) {
            return Replies.fail(source, "screen.none", pos.toShortString());
        }
        MutableComponent info = Replies.text("screen.info", pos.toShortString(), screenBe.isActive(), screenBe.isMaster(), screenBe.getFacing().getName(),
                screenBe.getScreenWidth(), screenBe.getScreenHeight(), screenBe.getSessionId()).copy();
        if (screenBe.getTemplateId() != null) info.append(Replies.text("screen.info.template", screenBe.getTemplateId()));
        if (rawBe instanceof EnderScreenBlockEntity enderBe) {
            if (enderBe.getScreenMasterPos() != null) info.append(Replies.text("screen.info.master", enderBe.getScreenMasterPos().toShortString()));
            if (enderBe.getDatapackUiId() != null) info.append(Replies.text("screen.info.ui", enderBe.getDatapackUiId()));
        }
        source.sendSuccess(() -> info, false);
        return 1;
    }

    static int clearBlockScreen(CommandSourceStack source, BlockPos pos, boolean destroyBlocks) {
        ServerLevel level = source.getLevel();
        BlockPos masterPos = BlockScreens.clear(level, pos, destroyBlocks);
        if (masterPos == null) {
            return Replies.fail(source, "screen.none", pos.toShortString());
        }
        Replies.done(source, destroyBlocks ? "screen.removed" : "screen.cleared", masterPos.toShortString());
        return 1;
    }
}
