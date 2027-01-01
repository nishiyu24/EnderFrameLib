package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** {@code /ef hologram}（ワールドの中のホログラム）の木の組み立てと実装。{@link EnderFrameCommands} から分けた（M5-9b）。 */
public final class HologramCommands {

    private HologramCommands() {}

    // ==========================================
    // 3. hologram — ワールド内空間ホログラム操作
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildHologram() {
        return Commands.literal("hologram")
                // /ef hologram spawn <id> <pos> <ui_id> [<width_blocks> <height_blocks> [<orientation> [<interactive> [<px_w> <px_h>]]]]
                .then(Commands.literal("spawn")
                        .then(Commands.argument("id", IdArgument.id())
                                .suggests(EnderFrameCommands.SUGGEST_HOLOGRAMS)
                                .then(Commands.argument("pos", Vec3Argument.vec3())
                                        .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                                .suggests(EnderFrameCommands.SUGGEST_DATAPACK_UIS)
                                                .executes(ctx -> spawnHologramUi(
                                                        ctx.getSource(),
                                                        CommandArgs.str(ctx, "id"),
                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                        CommandArgs.uiId(ctx),
                                                        2.4f, 1.5f, "billboard", true,
                                                        EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT))
                                                .then(Commands.argument("width_blocks", FloatArgumentType.floatArg(0.1f, 32.0f))
                                                        .then(Commands.argument("height_blocks", FloatArgumentType.floatArg(0.1f, 32.0f))
                                                                .executes(ctx -> spawnHologramUi(
                                                                        ctx.getSource(),
                                                                        CommandArgs.str(ctx, "id"),
                                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                                        CommandArgs.uiId(ctx),
                                                                        FloatArgumentType.getFloat(ctx, "width_blocks"),
                                                                        FloatArgumentType.getFloat(ctx, "height_blocks"),
                                                                        "billboard", true,
                                                                        EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT))
                                                                .then(Commands.argument("orientation", StringArgumentType.word())
                                                                        .suggests(EnderFrameCommands.SUGGEST_ORIENTATION)
                                                                        .executes(ctx -> spawnHologramUi(
                                                                                ctx.getSource(),
                                                                                CommandArgs.str(ctx, "id"),
                                                                                Vec3Argument.getVec3(ctx, "pos"),
                                                                                CommandArgs.uiId(ctx),
                                                                                FloatArgumentType.getFloat(ctx, "width_blocks"),
                                                                                FloatArgumentType.getFloat(ctx, "height_blocks"),
                                                                                CommandArgs.str(ctx, "orientation"), true,
                                                                                EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT))
                                                                        .then(Commands.argument("interactive", BoolArgumentType.bool())
                                                                                .executes(ctx -> spawnHologramUi(
                                                                                        ctx.getSource(),
                                                                                        CommandArgs.str(ctx, "id"),
                                                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                                                        CommandArgs.uiId(ctx),
                                                                                        FloatArgumentType.getFloat(ctx, "width_blocks"),
                                                                                        FloatArgumentType.getFloat(ctx, "height_blocks"),
                                                                                        CommandArgs.str(ctx, "orientation"),
                                                                                        BoolArgumentType.getBool(ctx, "interactive"),
                                                                                        EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT))
                                                                                .then(Commands.argument("px_w", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_WIDTH))
                                                                                        .then(Commands.argument("px_h", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_HEIGHT))
                                                                                                .executes(ctx -> spawnHologramUi(
                                                                                                        ctx.getSource(),
                                                                                                        CommandArgs.str(ctx, "id"),
                                                                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                                                                        CommandArgs.uiId(ctx),
                                                                                                        FloatArgumentType.getFloat(ctx, "width_blocks"),
                                                                                                        FloatArgumentType.getFloat(ctx, "height_blocks"),
                                                                                                        CommandArgs.str(ctx, "orientation"),
                                                                                                        BoolArgumentType.getBool(ctx, "interactive"),
                                                                                                        CommandArgs.num(ctx, "px_w"),
                                                                                                        CommandArgs.num(ctx, "px_h")))))
                                                                        )
                                                                )
                                                        )
                                                )
                                        )
                                )
                        )
                )
                // /ef hologram bind <id> <pos> <session_id> [<width_blocks> <height_blocks> [<orientation> [<interactive>]]]
                .then(Commands.literal("bind")
                        .then(Commands.argument("id", IdArgument.id())
                                .suggests(EnderFrameCommands.SUGGEST_HOLOGRAMS)
                                .then(Commands.argument("pos", Vec3Argument.vec3())
                                        .then(Commands.argument("session_id", IdArgument.id())
                                                .suggests(EnderFrameCommands.SUGGEST_SESSIONS)
                                                .executes(ctx -> bindHologramSession(
                                                        ctx.getSource(),
                                                        CommandArgs.str(ctx, "id"),
                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                        CommandArgs.str(ctx, "session_id"),
                                                        2.4f, 1.5f, "billboard", true))
                                                .then(Commands.argument("width_blocks", FloatArgumentType.floatArg(0.1f, 32.0f))
                                                        .then(Commands.argument("height_blocks", FloatArgumentType.floatArg(0.1f, 32.0f))
                                                                .executes(ctx -> bindHologramSession(
                                                                        ctx.getSource(),
                                                                        CommandArgs.str(ctx, "id"),
                                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                                        CommandArgs.str(ctx, "session_id"),
                                                                        FloatArgumentType.getFloat(ctx, "width_blocks"),
                                                                        FloatArgumentType.getFloat(ctx, "height_blocks"),
                                                                        "billboard", true))
                                                                .then(Commands.argument("orientation", StringArgumentType.word())
                                                                        .suggests(EnderFrameCommands.SUGGEST_ORIENTATION)
                                                                        .executes(ctx -> bindHologramSession(
                                                                                ctx.getSource(),
                                                                                CommandArgs.str(ctx, "id"),
                                                                                Vec3Argument.getVec3(ctx, "pos"),
                                                                                CommandArgs.str(ctx, "session_id"),
                                                                                FloatArgumentType.getFloat(ctx, "width_blocks"),
                                                                                FloatArgumentType.getFloat(ctx, "height_blocks"),
                                                                                CommandArgs.str(ctx, "orientation"), true))
                                                                        .then(Commands.argument("interactive", BoolArgumentType.bool())
                                                                                .executes(ctx -> bindHologramSession(
                                                                                        ctx.getSource(),
                                                                                        CommandArgs.str(ctx, "id"),
                                                                                        Vec3Argument.getVec3(ctx, "pos"),
                                                                                        CommandArgs.str(ctx, "session_id"),
                                                                                        FloatArgumentType.getFloat(ctx, "width_blocks"),
                                                                                        FloatArgumentType.getFloat(ctx, "height_blocks"),
                                                                                        CommandArgs.str(ctx, "orientation"),
                                                                                        BoolArgumentType.getBool(ctx, "interactive"))))
                                                                )
                                                        )
                                                )
                                        )
                                )
                        )
                )
                // /ef hologram remove <id>
                .then(Commands.literal("remove")
                        .then(Commands.argument("id", IdArgument.id())
                                .suggests(EnderFrameCommands.SUGGEST_HOLOGRAMS)
                                .executes(ctx -> removeHologramCmd(ctx.getSource(), CommandArgs.str(ctx, "id")))
                        )
                )
                // /ef hologram clear
                .then(Commands.literal("clear")
                        .executes(ctx -> clearHologramsCmd(ctx.getSource()))
                )
                // /ef hologram list
                .then(Commands.literal("list")
                        .executes(ctx -> listHologramsCmd(ctx.getSource()))
                );
    }

    // ==========================================
    // 実装: ホログラム操作 & 同期
    // ==========================================

    static record OrientationSpec(boolean billboard, float yaw) {}

    static OrientationSpec parseOrientation(String raw) {
        if (raw == null || raw.isEmpty() || "billboard".equalsIgnoreCase(raw)) {
            return new OrientationSpec(true, 0.0f);
        }
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "south", "s" -> new OrientationSpec(false, 0.0f);
            case "west", "w" -> new OrientationSpec(false, 90.0f);
            case "north", "n" -> new OrientationSpec(false, 180.0f);
            case "east", "e" -> new OrientationSpec(false, 270.0f);
            default -> {
                try {
                    yield new OrientationSpec(false, Float.parseFloat(raw));
                } catch (NumberFormatException e) {
                    yield null;
                }
            }
        };
    }

    public static int spawnHologramUi(
            CommandSourceStack source,
            String id,
            Vec3 pos,
            ResourceLocation uiId,
            float widthBlocks,
            float heightBlocks,
            String orientationStr,
            boolean interactive,
            int pxW,
            int pxH
    ) {
        String sessionId = Holograms.ownSession(id);
        if (!UiIds.isValid(sessionId)) {
            return Replies.fail(source, "hologram.invalid", id);
        }
        OrientationSpec orient = parseOrientation(orientationStr);
        if (orient == null) {
            return Replies.fail(source, "hologram.orientation", orientationStr);
        }
        if (!CommandArgs.canLoad(source, sessionId, uiId)) return 0;
        Holograms.loadOwnPage(source.getServer(), id, uiId, pxW, pxH);
        return registerAndBroadcastHologram(source, id, pos, sessionId, widthBlocks, heightBlocks, orient, interactive);
    }

    public static int bindHologramSession(
            CommandSourceStack source,
            String id,
            Vec3 pos,
            String sessionId,
            float widthBlocks,
            float heightBlocks,
            String orientationStr,
            boolean interactive
    ) {
        OrientationSpec orient = parseOrientation(orientationStr);
        if (orient == null) {
            return Replies.fail(source, "hologram.orientation", orientationStr);
        }
        return registerAndBroadcastHologram(source, id, pos, sessionId, widthBlocks, heightBlocks, orient, interactive);
    }

    static int registerAndBroadcastHologram(
            CommandSourceStack source,
            String id,
            Vec3 pos,
            String sessionId,
            float widthBlocks,
            float heightBlocks,
            OrientationSpec orient,
            boolean interactive
    ) {
        Hologram page = Hologram.at(sessionId, pos, widthBlocks, heightBlocks).withYaw(orient.yaw());
        if (orient.billboard()) page = page.asBillboard();
        Holograms.spawn(source.getLevel(), id, interactive ? page.asInteractive() : page);

        Replies.done(source, "hologram.spawned", id, place(pos.x, pos.y, pos.z), sessionId);
        return 1;
    }

    public static int removeHologramCmd(CommandSourceStack source, String id) {
        if (!Holograms.remove(source.getServer(), id)) {
            return Replies.fail(source, "hologram.none", id);
        }
        Replies.done(source, "hologram.removed", id);
        return 1;
    }

    public static int clearHologramsCmd(CommandSourceStack source) {
        int count = Holograms.clear(source.getServer());
        Replies.done(source, "hologram.cleared", count);
        return count;
    }

    private static String place(double x, double y, double z) {
        return String.format(Locale.ROOT, "%.1f, %.1f, %.1f", x, y, z);
    }

    static int listHologramsCmd(CommandSourceStack source) {
        if (HologramRegistry.count() == 0) {
            Replies.tell(source, "hologram.empty");
            return 0;
        }
        MutableComponent list = Replies.text("hologram.list", HologramRegistry.count()).copy();
        for (ServerHologram h : HologramRegistry.all()) {
            Hologram page = h.page();
            Object where = page.dimension() != null ? page.dimension().location() : page.follows(); // 付いて動くものは、相手の UUID と、そこからの距離
            list.append("\n").append(Replies.text("hologram.list.row", h.id(), where, place(page.center().x, page.center().y, page.center().z), page.widthBlocks(), page.heightBlocks(), page.sessionId()));
        }
        source.sendSuccess(() -> list, false);
        return HologramRegistry.count();
    }
}
