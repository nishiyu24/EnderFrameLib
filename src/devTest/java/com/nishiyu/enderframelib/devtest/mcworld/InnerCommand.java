package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.TickTask;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * 中のワールドで命令を使う口: {@code /mcworld run <命令>}（権限 2 以上）。中の次元はサーバーの表に載っていないので、外の {@code /execute in} では届かない。
 * 使った人が中のワールドにいれば、中のその人として実行する。サーバー全体に効く命令（{@code /stop}・{@code /op}・{@code /save-all} など）は、権限を 2 に下げて断る。
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class InnerCommand {
    static final int LEVEL = 2;
    private static final String LINE = "command";

    private InnerCommand() {}

    @SubscribeEvent
    static void onRegister(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal(McWorld.NAMESPACE).requires(s -> s.hasPermission(LEVEL)).then(Commands.literal("run").then(
                Commands.argument(LINE, StringArgumentType.greedyString()).executes(c -> run(c.getSource(), StringArgumentType.getString(c, LINE))))));
    }

    private static int run(CommandSourceStack source, String line) {
        if (InnerWorld.level() == null || source.getPlayer() != null && InnerWorld.player(source.getPlayer().getUUID()) == null) {
            source.sendFailure(Component.literal("中のワールドに入っていません"));
            return 0;
        }
        // 命令の中で実行した命令は、外の命令が終わった後（中の処理を抜けた後）に回されるので、済んでから改めて始める
        var server = source.getServer();
        server.tell(new TickTask(server.getTickCount(), () -> InnerWorld.command(source, line)));
        return Command.SINGLE_SUCCESS;
    }
}
