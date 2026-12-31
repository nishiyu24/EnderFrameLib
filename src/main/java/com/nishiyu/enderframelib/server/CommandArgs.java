package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;

/** コマンドの引数の取り出し（{@link EnderFrameCommands} と各サブコマンドが共有する）。M5-9b で分けた。 */
public final class CommandArgs {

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

    /**
     * データパックの UI {@code uiId} を、{@code id} のページに読み込めるか。読み込めなければ、理由を知らせて false。ワールドや状態に触る前に呼ぶ
     * （できないと言いながら、ブロックや別の画面を替えたままにしない。EF6-2）。{@code id} が空なら、置く場所から決まる ID なので UI だけを見る。
     */
    public static boolean canLoad(CommandSourceStack source, String id, ResourceLocation uiId) {
        if (UiOpener.serverPage(uiId) == null) {
            Replies.noUi(source, uiId);
        } else if (id.isEmpty()) {
            return true;
        } else if (!UiIds.isValid(id)) { // 長い UI の名前から作った ID
            Replies.fail(source, "ui.invalid_id", id);
        } else if (UIStateManager.find(id) != null && !UIStateManager.find(id).hasPage()) {
            Replies.fail(source, "ui.conflict", id);
        } else {
            return true;
        }
        return false;
    }
}
