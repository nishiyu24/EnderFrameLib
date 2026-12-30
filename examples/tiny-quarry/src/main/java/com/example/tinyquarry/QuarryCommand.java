package com.example.tinyquarry;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** {@code /ef tinyquarry reset <pos>}: a command below the one of EnderFrameLib. Only operators can use it, like {@code /ef} itself. */
final class QuarryCommand {
    private QuarryCommand() {}

    static void add() {
        EnderFrameAPI.get().addCommand(TinyQuarry.ID, "tinyquarry", (command, context) -> command
                .then(Commands.literal("reset")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(run -> reset(run.getSource(), BlockPosArgument.getLoadedBlockPos(run, "pos"))))));
    }

    private static int reset(CommandSourceStack source, BlockPos pos) {
        if (!(source.getLevel().getBlockEntity(pos) instanceof QuarryBlockEntity quarry)) {
            source.sendFailure(Component.translatable("tinyquarry.command.none"));
            return 0;
        }
        quarry.reset();
        source.sendSuccess(() -> Component.translatable("tinyquarry.command.reset"), true);
        return 1;
    }
}
