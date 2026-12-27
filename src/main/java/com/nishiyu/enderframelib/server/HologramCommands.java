package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.network.RemoveHologramS2CPacket;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/** {@code /ef hologram}（ワールドの中のホログラム）の木の組み立てと実装。{@link EnderFrameCommands} から分けた（M5-9b）。 */
@org.jetbrains.annotations.ApiStatus.Internal
public final class HologramCommands {

    private HologramCommands() {}

    // ==========================================
    // 3. hologram — ワールド内空間ホログラム操作
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildHologram() {
        return Commands.literal("hologram")
                // /ef hologram spawn <id> <pos> <ui_id> [<width_blocks> <height_blocks> [<orientation> [<interactive> [<px_w> <px_h>]]]]
                .then(Commands.literal("spawn")
                        .then(Commands.argument("id", StringArgumentType.word())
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
                        .then(Commands.argument("id", StringArgumentType.word())
                                .suggests(EnderFrameCommands.SUGGEST_HOLOGRAMS)
                                .then(Commands.argument("pos", Vec3Argument.vec3())
                                        .then(Commands.argument("session_id", StringArgumentType.string())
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
                        .then(Commands.argument("id", StringArgumentType.word())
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

    /** {@code /ef hologram spawn} が、そのホログラムのために作る頁の ID。 */
    private static String ownSession(String hologramId) {
        return "holo_" + hologramId.replaceAll("[^a-zA-Z0-9_\\-:.]", "_");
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
        String sessionId = ownSession(id);
        if (!UiIds.isValid(sessionId)) {
            source.sendFailure(Component.literal("Invalid hologram id: " + id));
            return 0;
        }
        if (UiOpener.loadSavedUi(source.getServer(), sessionId, uiId, pxW, pxH) == null) {
            source.sendFailure(Component.literal("Datapack UI not found: " + uiId));
            return 0;
        }
        return registerAndBroadcastHologram(source, id, pos, sessionId, widthBlocks, heightBlocks, orientationStr, interactive);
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
        if (!CommandArgs.isValidId(source, sessionId)) return 0;
        return registerAndBroadcastHologram(source, id, pos, sessionId, widthBlocks, heightBlocks, orientationStr, interactive);
    }

    static int registerAndBroadcastHologram(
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
            source.sendFailure(Component.literal("Invalid orientation '" + orientationStr + "'. Use billboard, north, south, east, west, or yaw angle."));
            return 0;
        }
        ServerLevel level = source.getLevel();
        ServerHologram holo = new ServerHologram(
                id,
                level.dimension().location(),
                sessionId,
                pos.x, pos.y, pos.z,
                widthBlocks, heightBlocks,
                orient.yaw(),
                orient.billboard(),
                32.0,
                interactive
        );
        registerAndBroadcast(level, holo);
        SavedDisplays saved = SavedDisplays.of(level.getServer());
        if (saved != null) saved.putHologram(holo); // 起動し直しても残る（EF2-8）

        source.sendSuccess(() -> Component.literal(
                "Spawned hologram '" + id + "' at (" + String.format(Locale.ROOT, "%.1f, %.1f, %.1f", pos.x, pos.y, pos.z)
                        + ") session=" + sessionId), true);
        return 1;
    }

    /**
     * ホログラムを登録し、同じディメンションのプレイヤーへ配信する（同じ ID は置き換える）。
     * 映す頁がサーバーに在れば、先に渡す。
     */
    public static void registerAndBroadcast(ServerLevel level, ServerHologram holo) {
        HologramRegistry.register(holo);
        for (ServerPlayer player : level.players()) {
            UiOpener.showContent(player, holo.sessionId());
            ServerPacketSender.send(player, holo.toPacket());
        }
    }

    /** 全プレイヤーにホログラムを消させる（{@code id} が空なら全部）。 */
    private static void sendToAll(MinecraftServer server, String id) {
        if (server == null) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) ServerPacketSender.send(player, new RemoveHologramS2CPacket(id));
    }

    /** ホログラムを登録簿から外し、全プレイヤーに消させる。無ければ null。 */
    public static ServerHologram removeAndBroadcast(MinecraftServer server, String id) {
        ServerHologram removed = HologramRegistry.remove(id);
        if (removed == null) return null;
        sendToAll(server, id);
        return removed;
    }

    public static int removeHologramCmd(CommandSourceStack source, String id) {
        // 制御棒で出した画面はワールドに保存されているので、保存からも外させる（外さないと再起動で戻る）
        HologramRegistry.notifyCommandRemoved(id);
        SavedDisplays saved = SavedDisplays.of(source.getServer());
        if (saved != null) {
            saved.removeHologram(id);
            saved.removePage(ownSession(id));
        }
        UIStateManager.close(ownSession(id));
        if (removeAndBroadcast(source.getServer(), id) == null) {
            source.sendFailure(Component.literal("Hologram not found: " + id));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Removed hologram: " + id), true);
        return 1;
    }

    public static int clearHologramsCmd(CommandSourceStack source) {
        HologramRegistry.notifyCommandCleared();
        SavedDisplays saved = SavedDisplays.of(source.getServer());
        if (saved != null) saved.removeAllHolograms();
        for (String id : HologramRegistry.ids()) {
            if (saved != null) saved.removePage(ownSession(id));
            UIStateManager.close(ownSession(id));
        }
        int count = HologramRegistry.clear();
        sendToAll(source.getServer(), "");
        source.sendSuccess(() -> Component.literal("Cleared " + count + " hologram(s)."), true);
        return count;
    }

    static int listHologramsCmd(CommandSourceStack source) {
        if (HologramRegistry.count() == 0) {
            source.sendSuccess(() -> Component.literal("No active holograms."), false);
            return 0;
        }
        StringBuilder sb = new StringBuilder("§b[Active Holograms (").append(HologramRegistry.count()).append(")]§r");
        for (ServerHologram h : HologramRegistry.all()) {
            sb.append("\n - ").append(h.id())
                    .append(" [").append(h.dimension()).append("] ")
                    .append(String.format(Locale.ROOT, "(%.1f, %.1f, %.1f)", h.x(), h.y(), h.z()))
                    .append(" size=").append(h.widthBlocks()).append("x").append(h.heightBlocks())
                    .append(" session=").append(h.sessionId());
        }
        String msg = sb.toString();
        source.sendSuccess(() -> Component.literal(msg), false);
        return HologramRegistry.count();
    }
}
