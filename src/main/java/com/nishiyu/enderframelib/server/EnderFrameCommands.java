package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.devkit.WebDevKitExporter;
import com.nishiyu.enderframelib.network.ClearHudS2CPacket;
import com.nishiyu.enderframelib.network.OpenDesktopS2CPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public class EnderFrameCommands {

    static final int DEFAULT_WIDTH = 854;
    static final int DEFAULT_HEIGHT = 480;
    static final int SURFACE_DEFAULT_WIDTH = 512;
    static final int SURFACE_DEFAULT_HEIGHT = 384;
    static final int HUD_WIDTH = 1280;
    static final int HUD_HEIGHT = 720;
    static final int MIN_SIZE = 32;
    static final int MAX_WIDTH = 3840;
    static final int MAX_HEIGHT = 2160;

    /** {@code /ef screen place} が並べるブロック、{@code /ef item give} が渡すアイテム（本番ビルドでも登録される）。 */
    static final ResourceLocation SCREEN_BLOCK_ID = ContentIds.DISPLAY_BLOCK;
    static final ResourceLocation SCREEN_ITEM_ID = ContentIds.BLANK_ITEM;
    /** {@code /ef screen place}・{@code /ef item give} で UI を省いたときに映すサイト（本番にもある見本の頁）。 */
    static final ResourceLocation DEFAULT_SURFACE_UI =
            ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "showcase");

    /**
     * コマンド実行権限の判定: マルチ・シングル問わず管理者権限（OP レベル 2 以上）が必須。
     * ゲームモードは問わない（サバイバルの OP も実行可能）。
     */
    public static boolean canUseCommand(CommandSourceStack src) {
        return src.hasPermission(2);
    }

    // ==========================================
    // Suggestion Providers (Tab 補完)
    // ==========================================

    static final SuggestionProvider<CommandSourceStack> SUGGEST_DATAPACK_UIS = (ctx, builder) ->
            SharedSuggestionProvider.suggestResource(EnderFrameDataPackManager.getAvailableShortIds(), builder);

    /** HTML の頁の ID。 */
    static final SuggestionProvider<CommandSourceStack> SUGGEST_SESSIONS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(UIStateManager.pageIds(), builder);

    static final SuggestionProvider<CommandSourceStack> SUGGEST_HOLOGRAMS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(HologramRegistry.ids(), builder);

    static final SuggestionProvider<CommandSourceStack> SUGGEST_STATES = (ctx, builder) ->
            SharedSuggestionProvider.suggest(UIStateManager.stateIds(), builder);

    static final SuggestionProvider<CommandSourceStack> SUGGEST_CHANNELS = (ctx, builder) ->
            SharedSuggestionProvider.suggest(ServerPubSubManager.channelNames(), builder);

    static final SuggestionProvider<CommandSourceStack> SUGGEST_FACING = (ctx, builder) ->
            SharedSuggestionProvider.suggest(new String[]{"north", "south", "east", "west"}, builder);

    static final SuggestionProvider<CommandSourceStack> SUGGEST_ORIENTATION = (ctx, builder) ->
            SharedSuggestionProvider.suggest(new String[]{"billboard", "north", "south", "east", "west", "0", "90", "180", "270"}, builder);

    // ==========================================
    // コマンドツリー登録 (/enderframe および /ef)
    // ==========================================

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(buildRoot("enderframe"));
        dispatcher.register(buildRoot("ef"));
    }

    static LiteralArgumentBuilder<CommandSourceStack> buildRoot(String rootName) {
        return Commands.literal(rootName)
                .requires(EnderFrameCommands::canUseCommand)
                .then(buildDesktop())
                .then(buildOpen())
                .then(buildOpenInline())
                .then(buildHud())
                .then(ScreenCommands.buildScreen("screen"))
                .then(ScreenCommands.buildScreen("block"))
                .then(HologramCommands.buildHologram())
                .then(ItemCommands.buildItem())
                .then(buildSession())
                .then(StateCommands.buildState())
                .then(buildPublish())
                .then(buildDev())
                .then(DebugCommands.buildDebug())
                .then(Commands.literal("devkit")
                        .executes(ctx -> exportBrowserDevKit(ctx.getSource())));
    }

    static ArgumentBuilder<CommandSourceStack, ?> buildDev() {
        return Commands.literal("dev")
                .then(buildDesktop())
                .then(Commands.literal("devkit")
                        .executes(ctx -> exportBrowserDevKit(ctx.getSource())));
    }

    static ArgumentBuilder<CommandSourceStack, ?> buildDesktop() {
        return Commands.literal("desktop")
                .executes(ctx -> openDesktopScreen(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), "docs"))
                .then(Commands.argument("targets", EntityArgument.players())
                        .executes(ctx -> openDesktopScreen(ctx.getSource(), EntityArgument.getPlayers(ctx, "targets"), "docs")));
    }

    // ==========================================
    // 1. open / open_inline / hud
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildOpen() {
        return Commands.literal("open")
                // 省略形: /ef open <ui_id> (実行者自身に開く)
                .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                        .suggests(SUGGEST_DATAPACK_UIS)
                        .executes(ctx -> openDatapackUi(ctx.getSource(),
                                List.of(ctx.getSource().getPlayerOrException()), CommandArgs.uiId(ctx), "", 0, 0)))
                // フル形: /ef open <targets> <ui_id> ...
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                .suggests(SUGGEST_DATAPACK_UIS)
                                .executes(ctx -> openDatapackUi(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.uiId(ctx), "", 0, 0))
                                // サイズ先行: /ef open <targets> <ui_id> <width> <height> [<session_id>]
                                .then(Commands.argument("width", IntegerArgumentType.integer(0, MAX_WIDTH))
                                        .then(Commands.argument("height", IntegerArgumentType.integer(0, MAX_HEIGHT))
                                                .executes(ctx -> openDatapackUi(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.uiId(ctx),
                                                        "", CommandArgs.num(ctx, "width"), CommandArgs.num(ctx, "height")))
                                                .then(Commands.argument("session_id", StringArgumentType.word())
                                                        .executes(ctx -> openDatapackUi(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.uiId(ctx),
                                                                CommandArgs.str(ctx, "session_id"), CommandArgs.num(ctx, "width"), CommandArgs.num(ctx, "height"))))
                                        )
                                )
                                // 既存互換: /ef open <targets> <ui_id> <session_id> [<width> <height>]
                                .then(Commands.argument("session_id", StringArgumentType.word())
                                        .executes(ctx -> openDatapackUi(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.uiId(ctx), CommandArgs.str(ctx, "session_id"), 0, 0))
                                        .then(Commands.argument("width", IntegerArgumentType.integer(0, MAX_WIDTH))
                                                .then(Commands.argument("height", IntegerArgumentType.integer(0, MAX_HEIGHT))
                                                        .executes(ctx -> openDatapackUi(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.uiId(ctx),
                                                                CommandArgs.str(ctx, "session_id"), CommandArgs.num(ctx, "width"), CommandArgs.num(ctx, "height")))
                                                )
                                        )
                                )
                        )
                );
    }

    static ArgumentBuilder<CommandSourceStack, ?> buildOpenInline() {
        return Commands.literal("open_inline")
                .then(Commands.argument("targets", EntityArgument.players())
                        .then(Commands.argument("html", StringArgumentType.greedyString())
                                .executes(ctx -> openInlineUi(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.str(ctx, "html")))
                        )
                );
    }

    static ArgumentBuilder<CommandSourceStack, ?> buildHud() {
        return Commands.literal("hud")
                .then(Commands.literal("set")
                        // 省略形: /ef hud set <ui_id>
                        .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                .suggests(SUGGEST_DATAPACK_UIS)
                                .executes(ctx -> setPlayerHud(ctx.getSource(),
                                        List.of(ctx.getSource().getPlayerOrException()), CommandArgs.uiId(ctx), "")))
                        // フル形: /ef hud set <targets> <ui_id> [<session_id>]
                        .then(Commands.argument("targets", EntityArgument.players())
                                .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                        .suggests(SUGGEST_DATAPACK_UIS)
                                        .executes(ctx -> setPlayerHud(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.uiId(ctx), ""))
                                        .then(Commands.argument("session_id", StringArgumentType.word())
                                                .executes(ctx -> setPlayerHud(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.uiId(ctx), CommandArgs.str(ctx, "session_id"))))
                                )
                        )
                )
                .then(Commands.literal("clear")
                        .executes(ctx -> clearPlayerHud(ctx.getSource(), List.of(ctx.getSource().getPlayerOrException()), ""))
                        // /ef hud clear <targets> [<session_id>]（省くと、サーバーが出した HUD を全部）
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> clearPlayerHud(ctx.getSource(), CommandArgs.targets(ctx), ""))
                                .then(Commands.argument("session_id", StringArgumentType.word())
                                        .executes(ctx -> clearPlayerHud(ctx.getSource(), CommandArgs.targets(ctx), CommandArgs.str(ctx, "session_id"))))
                        )
                );
    }

    // ==========================================
    // 5. session — セッション管理
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildSession() {
        return Commands.literal("session")
                .then(Commands.literal("load")
                        .then(Commands.argument("session_id", StringArgumentType.string())
                                .suggests(SUGGEST_SESSIONS)
                                .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                        .suggests(SUGGEST_DATAPACK_UIS)
                                        .executes(ctx -> loadSessionFromDatapack(ctx.getSource(), CommandArgs.str(ctx, "session_id"), CommandArgs.uiId(ctx),
                                                DEFAULT_WIDTH, DEFAULT_HEIGHT))
                                        .then(Commands.argument("width", IntegerArgumentType.integer(MIN_SIZE, MAX_WIDTH))
                                                .then(Commands.argument("height", IntegerArgumentType.integer(MIN_SIZE, MAX_HEIGHT))
                                                        .executes(ctx -> loadSessionFromDatapack(ctx.getSource(), CommandArgs.str(ctx, "session_id"), CommandArgs.uiId(ctx),
                                                                CommandArgs.num(ctx, "width"), CommandArgs.num(ctx, "height")))
                                                )
                                        )
                                )
                        )
                )
                .then(Commands.literal("clear")
                        .then(Commands.argument("session_id", StringArgumentType.string())
                                .suggests(SUGGEST_SESSIONS)
                                .executes(ctx -> removeSessionCmd(ctx.getSource(), CommandArgs.str(ctx, "session_id")))
                        )
                )
                .then(Commands.literal("clear_all")
                        .executes(ctx -> clearAllSessionsCmd(ctx.getSource()))
                )
                .then(Commands.literal("list")
                        .executes(ctx -> listSessionsCmd(ctx.getSource()))
                )
                .then(Commands.literal("info")
                        .then(Commands.argument("session_id", StringArgumentType.string())
                                .suggests(SUGGEST_SESSIONS)
                                .executes(ctx -> infoSessionCmd(ctx.getSource(), CommandArgs.str(ctx, "session_id")))
                        )
                );
    }

    // ==========================================
    // 8. publish — Pub/Sub チャンネル配信
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildPublish() {
        return Commands.literal("publish")
                .then(Commands.argument("channel", StringArgumentType.word())
                        .suggests(SUGGEST_CHANNELS)
                        .then(Commands.argument("snbt", StringArgumentType.greedyString())
                                .executes(ctx -> publishChannelData(ctx.getSource(), CommandArgs.str(ctx, "channel"), CommandArgs.str(ctx, "snbt")))
                        )
                );
    }

    // ==========================================
    // 実装: セッション・画面・HUD・Pub/Sub・DevKit
    // ==========================================

    static int removeSessionCmd(CommandSourceStack source, String sessionId) {
        UIStateImpl state = UIStateManager.find(sessionId);
        if (state != null && !state.hasPage()) {
            source.sendFailure(Component.literal("'" + sessionId + "' is a template state. Use /ef state clear"));
            return 0;
        }
        if (state != null) state.close();
        SavedDisplays saved = SavedDisplays.of(source.getServer());
        if (saved != null) saved.removePage(sessionId);
        source.sendSuccess(() -> Component.literal("Cleared session: " + sessionId), true);
        return 1;
    }

    static int clearAllSessionsCmd(CommandSourceStack source) {
        Set<String> ids = UIStateManager.pageIds();
        ids.forEach(UIStateManager::close);
        SavedDisplays saved = SavedDisplays.of(source.getServer());
        if (saved != null) saved.removeAllPages();
        source.sendSuccess(() -> Component.literal("Cleared all " + ids.size() + " session(s)."), true);
        return ids.size();
    }

    static int listSessionsCmd(CommandSourceStack source) {
        Set<String> ids = UIStateManager.pageIds();
        if (ids.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No active sessions."), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal("§b[Active Sessions (" + ids.size() + ")]§r " + String.join(", ", new TreeSet<>(ids))), false);
        return ids.size();
    }

    static int infoSessionCmd(CommandSourceStack source, String sessionId) {
        UIStateImpl state = UIStateManager.find(sessionId);
        if (state == null || !state.hasPage()) {
            source.sendFailure(Component.literal("Session not found: " + sessionId));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                "§b[Session Info]§r id=" + sessionId + " size=" + state.describeSize()
                        + " viewers=" + state.viewers().size() + " data=" + state.snapshot()), false);
        return 1;
    }

    static int exportBrowserDevKit(CommandSourceStack source) {
        try {
            Path outDir = WebDevKitExporter.exportDevKit(FMLPaths.GAMEDIR.get());
            source.sendSuccess(() -> Component.literal("§a[EnderFrameLib] Exported Browser Preview DevKit to: §f" + outDir.toAbsolutePath()), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("Failed to export Browser DevKit: " + e.getMessage()));
            return 0;
        }
    }

    /** {@code ui} を {@code targets} に見せて、見せられた人数を返す。ID を省いた UI は、その人だけのもの（EF2-4）。 */
    private static int show(CommandSourceStack source, Collection<ServerPlayer> targets, Ui.Datapack ui, String unnamed, UiPlacement placement) {
        if (!ui.sessionId().isEmpty() && !CommandArgs.isValidId(source, ui.sessionId())) return -1;
        int shown = 0;
        try {
            for (ServerPlayer player : targets) if (UiOpener.showDatapack(player, ui, unnamed, placement) != null) shown++;
        } catch (IllegalStateException e) { // 同じ ID が、別の種類の UI のもの
            source.sendFailure(Component.literal(e.getMessage()));
            return -1;
        }
        return shown;
    }

    static int openDatapackUi(CommandSourceStack source, Collection<ServerPlayer> targets, ResourceLocation uiId, String customSessionId, int w, int h) {
        int shown = show(source, targets, new Ui.Datapack(uiId.toString(), w, h, customSessionId), null, UiPlacement.SCREEN);
        if (shown < 0) return 0;
        source.sendSuccess(() -> Component.literal("Opened Web UI '" + uiId + "' for " + shown + " player(s)."), false);
        return shown;
    }

    static int openInlineUi(CommandSourceStack source, Collection<ServerPlayer> targets, String html) {
        int opened = 0;
        for (ServerPlayer player : targets) if (UiOpener.show(player, Ui.html(html), UiPlacement.SCREEN) != null) opened++;
        return opened;
    }

    static int setPlayerHud(CommandSourceStack source, Collection<ServerPlayer> targets, ResourceLocation uiId, String customSessionId) {
        int shown = show(source, targets, new Ui.Datapack(uiId.toString(), HUD_WIDTH, HUD_HEIGHT, customSessionId), UiOpener.nameOf("hud_", uiId), UiPlacement.HUD);
        if (shown < 0) return 0;
        source.sendSuccess(() -> Component.literal("Set Web HUD '" + uiId + "' for " + shown + " player(s)."), true);
        return shown;
    }

    static int clearPlayerHud(CommandSourceStack source, Collection<ServerPlayer> targets, String sessionId) {
        for (ServerPlayer player : targets) {
            String own = UiIds.personal(sessionId, player); // ID を省いて出した HUD は、UI の名前（hud_<名前空間>_<名前>）で指せる
            ServerPacketSender.send(player, new ClearHudS2CPacket(!sessionId.isEmpty() && UIStateManager.find(own) != null ? own : sessionId));
        }
        source.sendSuccess(() -> Component.literal("Cleared Web HUD for " + targets.size() + " player(s)."), true);
        return targets.size();
    }

    static int loadSessionFromDatapack(CommandSourceStack source, String sessionId, ResourceLocation uiId, int w, int h) {
        if (!CommandArgs.isValidId(source, sessionId)) return 0;
        if (UiOpener.loadSavedUi(source.getServer(), sessionId, uiId, w, h) == null) {
            source.sendFailure(Component.literal("Datapack UI not found: " + uiId + " (Place at data/" + uiId.getNamespace() + "/enderframe_ui/" + uiId.getPath() + ".html)"));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Loaded UI '" + uiId + "' into session '" + sessionId + "'."), true);
        return 1;
    }

    static int publishChannelData(CommandSourceStack source, String channel, String snbt) {
        try {
            CompoundTag parsed = TagParser.parseTag(snbt);
            Object converted = convertNbtToObject(parsed);
            if (converted instanceof Map map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> castedMap = (Map<String, Object>) map;
                ServerPubSubManager.publish(channel, castedMap);
            }
            source.sendSuccess(() -> Component.literal("Published data to channel '" + channel + "'."), false);
            return 1;
        } catch (Exception e) {
            source.sendFailure(Component.literal("Invalid SNBT/JSON format: " + e.getMessage()));
            return 0;
        }
    }

    static Object convertNbtToObject(Tag t) {
        if (t instanceof NumericTag num) {
            if (t.getId() == Tag.TAG_DOUBLE) return num.getAsDouble();
            if (t.getId() == Tag.TAG_FLOAT) return num.getAsFloat();
            if (t.getId() == Tag.TAG_BYTE) {
                String str = t.getAsString();
                if ("true".equals(str) || "false".equals(str) || str.endsWith("b")) {
                    return num.getAsByte() != 0;
                }
            }
            if (t.getId() == Tag.TAG_INT || t.getId() == Tag.TAG_SHORT) return num.getAsInt();
            return num.getAsLong();
        } else if (t instanceof StringTag st) {
            return st.getAsString();
        } else if (t instanceof ListTag lt) {
            List<Object> list = new ArrayList<>();
            for (Tag child : lt) list.add(convertNbtToObject(child));
            return list;
        } else if (t instanceof CompoundTag ct) {
            Map<String, Object> map = new HashMap<>();
            for (String key : ct.getAllKeys()) map.put(key, convertNbtToObject(ct.get(key)));
            return map;
        }
        return t != null ? t.getAsString() : null;
    }

    static int openDesktopScreen(CommandSourceStack source, Collection<ServerPlayer> targets, String initialWindow) {
        for (ServerPlayer player : targets) {
            ServerPacketSender.send(player, new OpenDesktopS2CPacket(initialWindow != null ? initialWindow : ""));
        }
        source.sendSuccess(() -> Component.literal("Opened EnderFrame UI (" + (initialWindow != null ? initialWindow : "default") + ") for " + targets.size() + " player(s)."), false);
        return targets.size();
    }
}
