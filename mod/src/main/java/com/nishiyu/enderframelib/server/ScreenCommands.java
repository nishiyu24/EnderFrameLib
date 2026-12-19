package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;
import java.util.Set;

/** {@code /ef screen}（ブロックに貼った画面）の木の組み立てと実装。{@link EnderFrameCommands} から分けた（M5-9b）。 */
@org.jetbrains.annotations.ApiStatus.Internal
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
                                                                                .then(Commands.argument("session_id", StringArgumentType.word())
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
                                                        .then(Commands.argument("session_id", StringArgumentType.word())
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
                // /ef screen patch <pos> text|html|style|attr|class ...
                .then(Commands.literal("patch")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(buildScreenSingleArgPatch("text", (s, el, arg) -> s.patchText(el, arg)))
                                .then(buildScreenSingleArgPatch("html", (s, el, arg) -> s.patchInnerHtml(el, arg)))
                                .then(buildScreenKeyedPatch("style", "property", "value", null,
                                        (s, el, key, arg) -> s.patchStyle(el, key, arg)))
                                .then(buildScreenKeyedPatch("attr", "attr_name", "attr_value", null,
                                        (s, el, key, arg) -> s.patchAttribute(el, key, arg, false)))
                                .then(buildScreenKeyedPatch("class", "mode", "class_name", EnderFrameCommands.SUGGEST_PATCH_MODES,
                                        (s, el, mode, className) -> s.patchClass(el, className, mode)))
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

    static ArgumentBuilder<CommandSourceStack, ?> buildScreenSingleArgPatch(String name, CommandArgs.PatchAction action) {
        return Commands.literal(name)
                .then(Commands.argument("element_id", StringArgumentType.word())
                        .suggests(EnderFrameCommands.SUGGEST_SCREEN_ELEMENTS)
                        .then(Commands.argument("arg", StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    WebSession session = CommandArgs.screenSessionOf(ctx);
                                    if (session == null) return 0;
                                    action.apply(session, CommandArgs.str(ctx, "element_id"), CommandArgs.str(ctx, "arg"));
                                    return 1;
                                })
                        )
                );
    }

    static ArgumentBuilder<CommandSourceStack, ?> buildScreenKeyedPatch(
            String name, String keyArg, String valueArg,
            SuggestionProvider<CommandSourceStack> keySuggestions, CommandArgs.KeyedPatchAction action) {
        var keyNode = Commands.argument(keyArg, StringArgumentType.word());
        if (keySuggestions != null) keyNode.suggests(keySuggestions);
        return Commands.literal(name)
                .then(Commands.argument("element_id", StringArgumentType.word())
                        .suggests(EnderFrameCommands.SUGGEST_SCREEN_ELEMENTS)
                        .then(keyNode
                                .then(Commands.argument(valueArg, StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            WebSession session = CommandArgs.screenSessionOf(ctx);
                                            if (session == null) return 0;
                                            action.apply(session, CommandArgs.str(ctx, "element_id"), CommandArgs.str(ctx, keyArg), CommandArgs.str(ctx, valueArg));
                                            return 1;
                                        })
                                )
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
            source.sendFailure(Component.literal("Invalid facing '" + facingStr + "'. Use north, south, east, or west."));
            return 0;
        }
        if (!BuiltInRegistries.BLOCK.containsKey(EnderFrameCommands.SCREEN_BLOCK_ID)) {
            source.sendFailure(Component.literal("Screen block is not registered: " + EnderFrameCommands.SCREEN_BLOCK_ID));
            return 0;
        }
        Block screenBlock = BuiltInRegistries.BLOCK.get(EnderFrameCommands.SCREEN_BLOCK_ID);
        ServerLevel level = source.getLevel();
        Direction right = facing.getCounterClockWise();
        BlockState state = screenBlock.defaultBlockState();

        for (int dy = 0; dy < blocksH; dy++) {
            for (int dx = 0; dx < blocksW; dx++) {
                BlockPos p = origin.relative(right, dx).above(dy);
                level.setBlock(p, state, 3);
                if (level.getBlockEntity(p) instanceof EnderScreenBlockEntity be) {
                    be.setFacing(facing);
                }
            }
        }

        EnderScreenBlockEntity.draw(level, origin);

        if (level.getBlockEntity(origin) instanceof EnderScreenBlockEntity be) {
            BlockPos masterPos = be.getScreenMasterPos() != null ? be.getScreenMasterPos() : origin;
            if (level.getBlockEntity(masterPos) instanceof EnderScreenBlockEntity master) {
                if (customSessionId != null && !customSessionId.isEmpty()) {
                    if (!WebSessionManager.isValidSessionId(customSessionId)) {
                        source.sendFailure(Component.literal("Invalid session id: " + customSessionId));
                        return 0;
                    }
                    master.setCustomSessionId(customSessionId);
                }
                int resolvedW = pxW > 0 ? pxW : Math.max(EnderFrameCommands.MIN_SIZE, master.getScreenWidth() * master.getPixelsPerBlock());
                int resolvedH = pxH > 0 ? pxH : Math.max(EnderFrameCommands.MIN_SIZE, master.getScreenHeight() * master.getPixelsPerBlock());
                master.setDatapackUi(uiId.toString(), resolvedW, resolvedH);
                reloadBlockScreenSession(master);
            }
        }

        source.sendSuccess(() -> Component.literal(
                "Placed " + blocksW + "x" + blocksH + " block screen at " + origin.toShortString()
                        + " (facing=" + facing.getName() + ", ui=" + uiId + ")"), true);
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
            source.sendFailure(Component.literal("No EnderScreenBlockEntity at " + pos.toShortString()));
            return 0;
        }
        if (!screenBe.isActive()) {
            EnderScreenBlockEntity.draw(level, pos);
        }
        BlockPos masterPos = screenBe.getScreenMasterPos() != null ? screenBe.getScreenMasterPos() : pos;
        if (!(level.getBlockEntity(masterPos) instanceof EnderScreenBlockEntity master)) {
            source.sendFailure(Component.literal("Master screen block not found at " + masterPos.toShortString()));
            return 0;
        }
        if (customSessionId != null && !customSessionId.isEmpty()) {
            if (!WebSessionManager.isValidSessionId(customSessionId)) {
                source.sendFailure(Component.literal("Invalid session id: " + customSessionId));
                return 0;
            }
            master.setCustomSessionId(customSessionId);
        }
        int resolvedW = pxW > 0 ? pxW : Math.max(EnderFrameCommands.MIN_SIZE, master.getScreenWidth() * master.getPixelsPerBlock());
        int resolvedH = pxH > 0 ? pxH : Math.max(EnderFrameCommands.MIN_SIZE, master.getScreenHeight() * master.getPixelsPerBlock());
        master.setCustomTemplateId(null);
        master.setDatapackUi(uiId.toString(), resolvedW, resolvedH);

        if (!reloadBlockScreenSession(master)) {
            source.sendFailure(Component.literal("Datapack UI not found: " + uiId));
            return 0;
        }

        source.sendSuccess(() -> Component.literal(
                "Loaded UI '" + uiId + "' onto block screen at " + masterPos.toShortString()
                        + " (session=" + master.getSessionId() + ", " + resolvedW + "x" + resolvedH + "px)"), true);
        return 1;
    }

    /**
     * ブロックスクリーン（master）のセッションが無い（または空の）ときだけ、{@code datapackUiId} の HTML を読み込む。
     * 既にあれば大きさだけ合わせる。チャンクがプレイヤーに送られたとき・画面の形が変わったときに呼ばれる。
     *
     * <p>以前はここで毎回 HTML を読み直していた。そのためプレイヤーがチャンクに入るたびにページが初期状態へ戻り、
     * 見ている全員へ文書全体が送り直されて、クライアントが組み直しで重くなっていた。</p>
     */
    public static boolean ensureBlockScreenSessionLoaded(EnderScreenBlockEntity be) {
        return loadBlockScreenSession(be, false);
    }

    /** {@code datapackUiId} の HTML を今読み込む（サイトを割り当て直したとき・コマンドで読み込むとき）。 */
    public static boolean reloadBlockScreenSession(EnderScreenBlockEntity be) {
        return loadBlockScreenSession(be, true);
    }

    private static boolean loadBlockScreenSession(EnderScreenBlockEntity be, boolean force) {
        if (be == null || !be.isMaster()) return false;
        String uiIdStr = be.getDatapackUiId();
        if (uiIdStr == null || uiIdStr.isEmpty()) return false;
        ResourceLocation uiId = ResourceLocation.tryParse(uiIdStr);
        if (uiId == null) return false;

        String sessionId = be.getSessionId();
        if (!WebSessionManager.isValidSessionId(sessionId)) return false;

        int w = be.getUiWidth() > 0 ? be.getUiWidth() : Math.max(EnderFrameCommands.MIN_SIZE, be.getScreenWidth() * be.getPixelsPerBlock());
        int h = be.getUiHeight() > 0 ? be.getUiHeight() : Math.max(EnderFrameCommands.MIN_SIZE, be.getScreenHeight() * be.getPixelsPerBlock());

        WebSession existing = WebSessionManager.findStandaloneSession(sessionId);
        boolean loaded = existing != null && existing.loadedDocument() != null && existing.loadedDocument().root != null;
        if (loaded && !force) {
            existing.updateSize(w, h);
            existing.markAccessed();
            return true;
        }

        String html = EnderFrameCommands.resolveServerHtml(uiId);
        if (html == null) return false;
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(sessionId, w, h);
        session.loadHtml(html);
        return true;
    }

    static int drawBlockScreen(CommandSourceStack source, BlockPos pos, String facingStr) {
        ServerLevel level = source.getLevel();
        if (!(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity screenBe)) {
            source.sendFailure(Component.literal("No EnderScreenBlockEntity at " + pos.toShortString()));
            return 0;
        }
        if (facingStr != null && !facingStr.isEmpty()) {
            Direction facing = parseHorizontalFacing(facingStr);
            if (facing == null) {
                source.sendFailure(Component.literal("Invalid facing '" + facingStr + "'. Use north, south, east, or west."));
                return 0;
            }
            screenBe.setFacing(facing);
        }
        EnderScreenBlockEntity.draw(level, pos);
        BlockPos masterPos = screenBe.getScreenMasterPos() != null ? screenBe.getScreenMasterPos() : pos;
        if (level.getBlockEntity(masterPos) instanceof EnderScreenBlockEntity master && master.getDatapackUiId() != null) {
            ensureBlockScreenSessionLoaded(master);
        }
        source.sendSuccess(() -> Component.literal("Formed block screen at " + masterPos.toShortString()
                + " (" + screenBe.getScreenWidth() + "x" + screenBe.getScreenHeight() + " blocks, session=" + screenBe.getSessionId() + ")"), true);
        return 1;
    }

    static int setBlockScreenTemplate(CommandSourceStack source, BlockPos pos, String templateId) {
        ServerLevel level = source.getLevel();
        if (!(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity screenBe)) {
            source.sendFailure(Component.literal("No EnderScreenBlockEntity at " + pos.toShortString()));
            return 0;
        }
        if (!screenBe.isActive()) {
            EnderScreenBlockEntity.draw(level, pos);
        }
        BlockPos masterPos = screenBe.getScreenMasterPos() != null ? screenBe.getScreenMasterPos() : pos;
        if (!(level.getBlockEntity(masterPos) instanceof EnderScreenBlockEntity master)) {
            source.sendFailure(Component.literal("Master screen block not found at " + masterPos.toShortString()));
            return 0;
        }
        master.setCustomTemplateId(templateId);
        SurfaceViewers.show(master);
        source.sendSuccess(() -> Component.literal("Set template '" + templateId + "' on block screen at " + masterPos.toShortString()), true);
        return 1;
    }

    static int infoBlockScreen(CommandSourceStack source, BlockPos pos) {
        ServerLevel level = source.getLevel();
        BlockEntity rawBe = level.getBlockEntity(pos);
        if (!(rawBe instanceof WebScreenBlockEntity screenBe)) {
            source.sendFailure(Component.literal("No WebScreenBlockEntity at " + pos.toShortString()));
            return 0;
        }
        StringBuilder sb = new StringBuilder("§b[Screen Info]§r pos=").append(pos.toShortString())
                .append(" active=").append(screenBe.isActive())
                .append(" master=").append(screenBe.isMaster())
                .append(" facing=").append(screenBe.getFacing().getName())
                .append(" size=").append(screenBe.getScreenWidth()).append("x").append(screenBe.getScreenHeight())
                .append(" session=").append(screenBe.getSessionId());
        if (screenBe.getTemplateId() != null) {
            sb.append(" template=").append(screenBe.getTemplateId());
        }
        if (rawBe instanceof EnderScreenBlockEntity enderBe) {
            if (enderBe.getScreenMasterPos() != null) {
                sb.append(" masterPos=").append(enderBe.getScreenMasterPos().toShortString());
            }
            if (enderBe.getDatapackUiId() != null) {
                sb.append(" ui=").append(enderBe.getDatapackUiId());
            }
        }
        String msg = sb.toString();
        source.sendSuccess(() -> Component.literal(msg), false);
        return 1;
    }

    static int clearBlockScreen(CommandSourceStack source, BlockPos pos, boolean destroyBlocks) {
        ServerLevel level = source.getLevel();
        if (!(level.getBlockEntity(pos) instanceof EnderScreenBlockEntity screenBe)) {
            source.sendFailure(Component.literal("No EnderScreenBlockEntity at " + pos.toShortString()));
            return 0;
        }
        BlockPos masterPos = screenBe.getScreenMasterPos() != null ? screenBe.getScreenMasterPos() : pos;
        Direction facing = screenBe.getFacing();
        Direction right = facing.getCounterClockWise();
        int w = screenBe.getScreenWidth();
        int h = screenBe.getScreenHeight();
        boolean wasActive = screenBe.isActive();

        screenBe.clearScreen();

        if (destroyBlocks) {
            if (wasActive) {
                for (int dy = 0; dy < h; dy++) {
                    for (int dx = 0; dx < w; dx++) {
                        BlockPos p = masterPos.relative(right, dx).above(dy);
                        if (level.getBlockEntity(p) instanceof EnderScreenBlockEntity) {
                            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                }
            } else {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }

        source.sendSuccess(() -> Component.literal("Cleared block screen at " + masterPos.toShortString()
                + (destroyBlocks ? " (blocks removed)" : "")), true);
        return 1;
    }
}
