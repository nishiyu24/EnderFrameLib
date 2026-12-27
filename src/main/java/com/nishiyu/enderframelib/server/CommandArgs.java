package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;

/** コマンドの引数の取り出し（{@link EnderFrameCommands} と各サブコマンドが共有する）。M5-9b で分けた。 */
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

    /** ID の形を確かめる。違えば知らせて false。 */
    static boolean isValidId(CommandSourceStack source, String id) {
        if (UiIds.isValid(id)) return true;
        source.sendFailure(Component.literal("Invalid session id: " + id));
        return false;
    }
}
