package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.devkit.WebDevKitExporter;
import com.nishiyu.enderframelib.network.WebSyncS2CPacket;
import com.nishiyu.enderframelib.network.ServerPacketSender;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@org.jetbrains.annotations.ApiStatus.Internal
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

    static final SuggestionProvider<CommandSourceStack> SUGGEST_PATCH_MODES = (ctx, builder) ->
            SharedSuggestionProvider.suggest(new String[]{"add", "remove", "toggle"}, builder);

    static final SuggestionProvider<CommandSourceStack> SUGGEST_SESSIONS = (ctx, builder) -> {
        Set<String> all = new LinkedHashSet<>(WebSessionManager.standaloneSessionIds());
        all.addAll(UIStateManager.stateIds());
        return SharedSuggestionProvider.suggest(all, builder);
    };

    static final SuggestionProvider<CommandSourceStack> SUGGEST_ELEMENTS = (ctx, builder) -> {
        try {
            String sessionId = StringArgumentType.getString(ctx, "session_id");
            WebSession session = WebSessionManager.findStandaloneSession(sessionId);
            if (session != null && session.getDocument() != null) {
                Set<String> ids = new LinkedHashSet<>();
                collectElementIds(session.getDocument(), ids);
                return SharedSuggestionProvider.suggest(ids, builder);
            }
        } catch (Exception ignored) {
        }
        return builder.buildFuture();
    };

    static final SuggestionProvider<CommandSourceStack> SUGGEST_SCREEN_ELEMENTS = (ctx, builder) -> {
        try {
            BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
            BlockEntity be = ctx.getSource().getLevel().getBlockEntity(pos);
            if (be instanceof WebScreenBlockEntity screenBe) {
                WebSession session = WebSessionManager.findStandaloneSession(screenBe.getSessionId());
                if (session != null && session.getDocument() != null) {
                    Set<String> ids = new LinkedHashSet<>();
                    collectElementIds(session.getDocument(), ids);
                    return SharedSuggestionProvider.suggest(ids, builder);
                }
            }
        } catch (Exception ignored) {
        }
        return builder.buildFuture();
    };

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

    /** 文書 {@code doc} の id を持つ要素の id（文書順。公開の DOM）。 */
    static void collectElementIds(io.github.bulixengine.web.@org.jetbrains.annotations.Nullable Document doc, Set<String> out) {
        if (doc == null) return;
        io.github.bulixengine.web.NodeList found = doc.querySelectorAll("[id]");
        for (int i = 0, n = found.getLength(); i < n; i++) {
            if (found.item(i) instanceof io.github.bulixengine.web.Element el && !el.getId().isEmpty()) out.add(el.getId());
        }
    }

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
                .then(buildPatch())
                .then(StateCommands.buildState())
                .then(buildPublish())
                .then(buildDev())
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
    // 6. patch — サーバー権威 DOM の部分更新
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildPatch() {
        return Commands.literal("patch")
                .then(CommandArgs.buildSingleArgPatch("text", (s, el, arg) -> s.patchText(el, arg)))
                .then(CommandArgs.buildSingleArgPatch("html", (s, el, arg) -> s.patchInnerHtml(el, arg)))
                .then(CommandArgs.buildKeyedPatch("style", "property", "value",
                        (s, el, key, arg) -> s.patchStyle(el, key, arg)))
                .then(CommandArgs.buildKeyedPatch("attr", "attr_name", "attr_value",
                        (s, el, key, arg) -> s.patchAttribute(el, key, arg, false)))
                .then(CommandArgs.buildKeyedPatch("class", "mode", "class_name", SUGGEST_PATCH_MODES,
                        (s, el, mode, className) -> s.patchClass(el, className, mode)));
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
        WebSessionManager.removeStandaloneSession(sessionId);
        SavedDisplays saved = SavedDisplays.of(source.getServer());
        if (saved != null) saved.removePage(sessionId);
        source.sendSuccess(() -> Component.literal("Cleared session: " + sessionId), true);
        return 1;
    }

    static int clearAllSessionsCmd(CommandSourceStack source) {
        int count = WebSessionManager.standaloneSessionCount();
        WebSessionManager.clearStandaloneSessions();
        SavedDisplays saved = SavedDisplays.of(source.getServer());
        if (saved != null) saved.removeAllPages();
        source.sendSuccess(() -> Component.literal("Cleared all " + count + " standalone session(s)."), true);
        return count;
    }

    static int listSessionsCmd(CommandSourceStack source) {
        Set<String> ids = WebSessionManager.standaloneSessionIds();
        if (ids.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No standalone sessions."), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal("§b[Active Sessions (" + ids.size() + ")]§r " + String.join(", ", ids)), false);
        return ids.size();
    }

    static int infoSessionCmd(CommandSourceStack source, String sessionId) {
        WebSession session = WebSessionManager.findStandaloneSession(sessionId);
        if (session == null) {
            source.sendFailure(Component.literal("Session not found: " + sessionId));
            return 0;
        }
        Set<String> elementIds = new LinkedHashSet<>();
        collectElementIds(session.getDocument(), elementIds);
        source.sendSuccess(() -> Component.literal(
                "§b[Session Info]§r id=" + session.getSessionId()
                        + " size=" + session.getWidth() + "x" + session.getHeight()
                        + " elements=" + (elementIds.isEmpty() ? "(none)" : String.join(", ", elementIds))), false);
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

    public static String resolveServerHtml(ResourceLocation uiId) {
        String html = EnderFrameDataPackManager.getHtml(uiId);
        if ((html == null || html.isEmpty())) {
            html = com.nishiyu.enderframelib.resource.McResourceText.read(uiId.toString());
        }
        return (html != null && !html.isEmpty()) ? html : null;
    }

    /**
     * UI {@code uiId} の頁を読み込んだセッション。UI が無ければ null。見る人がいない間は文書を手放し、見る人が来たら UI から読み直す。
     */
    static @org.jetbrains.annotations.Nullable WebSession loadUi(String sessionId, ResourceLocation uiId, int w, int h) {
        if (resolveServerHtml(uiId) == null) return null;
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(sessionId, w, h);
        session.loadFrom(() -> resolveServerHtml(uiId));
        return session;
    }

    /** {@link #loadUi} に加えて、サーバーを起動し直しても同じ ID で見られるように、ワールドに覚える（アイテム・ホログラムなど、ID だけが世界に残るもの）。 */
    static @org.jetbrains.annotations.Nullable WebSession loadSavedUi(MinecraftServer server, String sessionId, ResourceLocation uiId, int w, int h) {
        WebSession session = loadUi(sessionId, uiId, w, h);
        SavedDisplays saved = session != null ? SavedDisplays.of(server) : null;
        if (saved != null) saved.putPage(sessionId, new SavedDisplays.Page(uiId, w, h));
        return session;
    }

    static int openDatapackUi(CommandSourceStack source, Collection<ServerPlayer> targets, ResourceLocation uiId, String customSessionId, int w, int h) {
        String sessionId = (customSessionId == null || customSessionId.isEmpty())
                ? ("dp_ui_" + uiId.getNamespace() + "_" + uiId.getPath().replace('/', '_'))
                : customSessionId;

        if (!WebSessionManager.isValidSessionId(sessionId)) {
            source.sendFailure(Component.literal("Invalid session id: " + sessionId));
            return 0;
        }

        boolean onServer = loadUi(sessionId, uiId, w > 0 ? w : DEFAULT_WIDTH, h > 0 ? h : DEFAULT_HEIGHT) != null;

        CompoundTag payload = new CompoundTag();
        payload.putString("Title", uiId.toString());
        payload.putInt("Width", w);
        payload.putInt("Height", h);
        payload.putString("ResourceLocation", uiId.toString());

        int opened = 0;
        for (ServerPlayer player : targets) {
            if (onServer && !WebSessionManager.forceSyncToPlayer(player, sessionId)) continue; // 見せられない（大きすぎる・断られた）
            ServerPacketSender.send(player, new WebSyncS2CPacket(sessionId, "open_screen", payload));
            opened++;
        }
        int shown = opened;
        source.sendSuccess(() -> Component.literal("Opened Web UI '" + uiId + "' for " + shown + " player(s)."), false);
        return shown;
    }

    static int openInlineUi(CommandSourceStack source, Collection<ServerPlayer> targets, String html) {
        String sessionId = "inline_ui_" + Math.abs(html.hashCode());
        WebSession session = WebSessionManager.getOrCreateStandaloneSession(sessionId, DEFAULT_WIDTH, DEFAULT_HEIGHT);
        session.loadHtml(html);

        CompoundTag payload = new CompoundTag();
        payload.putString("Title", "EnderFrame UI");
        payload.putInt("Width", 0);
        payload.putInt("Height", 0);

        int opened = 0;
        for (ServerPlayer player : targets) {
            if (!WebSessionManager.forceSyncToPlayer(player, sessionId)) continue;
            ServerPacketSender.send(player, new WebSyncS2CPacket(sessionId, "open_screen", payload));
            opened++;
        }
        return opened;
    }

    static int setPlayerHud(CommandSourceStack source, Collection<ServerPlayer> targets, ResourceLocation uiId, String customSessionId) {
        String sessionId = (customSessionId == null || customSessionId.isEmpty())
                ? ("hud_" + uiId.getNamespace() + "_" + uiId.getPath().replace('/', '_'))
                : customSessionId;

        if (!WebSessionManager.isValidSessionId(sessionId)) {
            source.sendFailure(Component.literal("Invalid session id: " + sessionId));
            return 0;
        }

        boolean onServer = loadUi(sessionId, uiId, HUD_WIDTH, HUD_HEIGHT) != null;

        CompoundTag payload = new CompoundTag();
        payload.putString("ResourceLocation", uiId.toString());

        int opened = 0;
        for (ServerPlayer player : targets) {
            if (onServer && !WebSessionManager.forceSyncToPlayer(player, sessionId)) continue; // 見せられない（大きすぎる・断られた）
            ServerPacketSender.send(player, new WebSyncS2CPacket(sessionId, "set_hud", payload));
            opened++;
        }
        int shown = opened;
        source.sendSuccess(() -> Component.literal("Set Web HUD '" + uiId + "' for " + shown + " player(s)."), true);
        return shown;
    }

    static int clearPlayerHud(CommandSourceStack source, Collection<ServerPlayer> targets, String sessionId) {
        CompoundTag payload = new CompoundTag();
        for (ServerPlayer player : targets) {
            ServerPacketSender.send(player, new WebSyncS2CPacket(sessionId, "clear_hud", payload));
        }
        source.sendSuccess(() -> Component.literal("Cleared Web HUD for " + targets.size() + " player(s)."), true);
        return targets.size();
    }

    static int loadSessionFromDatapack(CommandSourceStack source, String sessionId, ResourceLocation uiId, int w, int h) {
        if (!WebSessionManager.isValidSessionId(sessionId)) {
            source.sendFailure(Component.literal("Invalid session id: " + sessionId));
            return 0;
        }
        if (loadSavedUi(source.getServer(), sessionId, uiId, w, h) == null) {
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
        CompoundTag payload = new CompoundTag();
        if (initialWindow != null && !initialWindow.isEmpty()) {
            payload.putString("InitialWindow", initialWindow);
        }
        for (ServerPlayer player : targets) {
            ServerPacketSender.send(player, new WebSyncS2CPacket("", "open_desktop", payload));
        }
        source.sendSuccess(() -> Component.literal("Opened EnderFrame UI (" + (initialWindow != null ? initialWindow : "default") + ") for " + targets.size() + " player(s)."), false);
        return targets.size();
    }
}
