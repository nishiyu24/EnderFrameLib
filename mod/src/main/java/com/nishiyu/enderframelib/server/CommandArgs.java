package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Collection;

/** コマンドの引数の取り出しと、要素の部分更新の枝の組み立て（{@link EnderFrameCommands} と各サブコマンドが共有する）。M5-9b で分けた。 */
@org.jetbrains.annotations.ApiStatus.Internal
final class CommandArgs {

    private CommandArgs() {}

    // ==========================================
    // 引数取得のヘルパ
    // ==========================================

    static Collection<ServerPlayer> targets(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        return EntityArgument.getPlayers(ctx, "targets");
    }

    static ResourceLocation uiId(CommandContext<CommandSourceStack> ctx) {
        return ResourceLocationArgument.getId(ctx, "ui_id");
    }

    static String str(CommandContext<CommandSourceStack> ctx, String name) {
        return StringArgumentType.getString(ctx, name);
    }

    static int num(CommandContext<CommandSourceStack> ctx, String name) {
        return IntegerArgumentType.getInteger(ctx, name);
    }

    static WebSession sessionOf(CommandContext<CommandSourceStack> ctx) {
        String sessionId = str(ctx, "session_id");
        if (!WebSessionManager.isValidSessionId(sessionId)) {
            ctx.getSource().sendFailure(Component.literal("Invalid session id: " + sessionId));
            return null;
        }
        return sessionFor(sessionId);
    }

    /**
     * 書き換えのコマンド（{@code patch} ほか）が操作するセッション {@code sessionId}。あればそのまま（大きさを変えない。以前は既定の
     * 854×480 へ書き換え、置いた画面の文書を組み直していた。7H-7D）、無ければ既定の大きさで作る。
     */
    static WebSession sessionFor(String sessionId) {
        WebSession existing = WebSessionManager.findStandaloneSession(sessionId);
        if (existing != null) {
            existing.markAccessed();
            return existing;
        }
        return WebSessionManager.getOrCreateStandaloneSession(sessionId, EnderFrameCommands.DEFAULT_WIDTH, EnderFrameCommands.DEFAULT_HEIGHT);
    }

    static WebSession screenSessionOf(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
        BlockEntity be = ctx.getSource().getLevel().getBlockEntity(pos);
        if (!(be instanceof WebScreenBlockEntity screenBe)) {
            ctx.getSource().sendFailure(Component.literal("No WebScreenBlockEntity at " + pos.toShortString()));
            return null;
        }
        String sessionId = screenBe.getSessionId();
        if (!WebSessionManager.isValidSessionId(sessionId)) {
            ctx.getSource().sendFailure(Component.literal("Invalid screen session id: " + sessionId));
            return null;
        }
        int w = Math.max(EnderFrameCommands.MIN_SIZE, screenBe.getScreenWidth() * screenBe.getPixelsPerBlock());
        int h = Math.max(EnderFrameCommands.MIN_SIZE, screenBe.getScreenHeight() * screenBe.getPixelsPerBlock());
        return WebSessionManager.getOrCreateStandaloneSession(sessionId, w, h);
    }

    interface PatchAction { void apply(WebSession s, String elementId, String arg); }
    interface KeyedPatchAction { void apply(WebSession s, String elementId, String key, String arg); }

    static ArgumentBuilder<CommandSourceStack, ?> buildSingleArgPatch(String name, PatchAction action) {
        return Commands.literal(name)
                .then(Commands.argument("session_id", StringArgumentType.string())
                        .suggests(EnderFrameCommands.SUGGEST_SESSIONS)
                        .then(Commands.argument("element_id", StringArgumentType.word())
                                .suggests(EnderFrameCommands.SUGGEST_ELEMENTS)
                                .then(Commands.argument("arg", StringArgumentType.greedyString())
                                        .executes(ctx -> {
                                            WebSession session = sessionOf(ctx);
                                            if (session == null) return 0;
                                            action.apply(session, str(ctx, "element_id"), str(ctx, "arg"));
                                            return 1;
                                        })
                                )
                        )
                );
    }

    static ArgumentBuilder<CommandSourceStack, ?> buildKeyedPatch(String name, String keyArg, String valueArg, KeyedPatchAction action) {
        return buildKeyedPatch(name, keyArg, valueArg, null, action);
    }

    static ArgumentBuilder<CommandSourceStack, ?> buildKeyedPatch(
            String name, String keyArg, String valueArg,
            SuggestionProvider<CommandSourceStack> keySuggestions, KeyedPatchAction action) {
        var keyNode = Commands.argument(keyArg, StringArgumentType.word());
        if (keySuggestions != null) keyNode.suggests(keySuggestions);
        return Commands.literal(name)
                .then(Commands.argument("session_id", StringArgumentType.string())
                        .suggests(EnderFrameCommands.SUGGEST_SESSIONS)
                        .then(Commands.argument("element_id", StringArgumentType.word())
                                .suggests(EnderFrameCommands.SUGGEST_ELEMENTS)
                                .then(keyNode
                                        .then(Commands.argument(valueArg, StringArgumentType.greedyString())
                                                .executes(ctx -> {
                                                    WebSession session = sessionOf(ctx);
                                                    if (session == null) return 0;
                                                    action.apply(session, str(ctx, "element_id"), str(ctx, keyArg), str(ctx, valueArg));
                                                    return 1;
                                                })
                                        )
                                )
                        )
                );
    }
}
