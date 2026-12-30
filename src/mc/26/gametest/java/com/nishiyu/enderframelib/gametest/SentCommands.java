package com.nishiyu.enderframelib.gametest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/** クライアントが、サーバーから届いたパケットで組むコマンドの木。26 は、節の書き方と組み方を渡す。 */
final class SentCommands {
    private SentCommands() {}

    static CommandDispatcher<SharedSuggestionProvider> of(ServerLevel level) {
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        ClientboundCommandsPacket.STREAM_CODEC.encode(wire, new ClientboundCommandsPacket(level.getServer().getCommands().getDispatcher().getRoot(), new Written()));
        return new CommandDispatcher<>(ClientboundCommandsPacket.STREAM_CODEC.decode(wire)
                .getRoot(CommandBuildContext.simple(level.registryAccess(), level.enabledFeatures()), new Built()));
    }

    private static final class Written implements ClientboundCommandsPacket.NodeInspector<CommandSourceStack> {
        @Override public @Nullable Identifier suggestionId(ArgumentCommandNode<CommandSourceStack, ?> node) { return null; }
        @Override public boolean isExecutable(CommandNode<CommandSourceStack> node) { return node.getCommand() != null; }
        @Override public boolean isRestricted(CommandNode<CommandSourceStack> node) { return false; }
    }

    private static final class Built implements ClientboundCommandsPacket.NodeBuilder<SharedSuggestionProvider> {
        @Override public ArgumentBuilder<SharedSuggestionProvider, ?> createLiteral(String id) { return LiteralArgumentBuilder.literal(id); }

        @Override
        public ArgumentBuilder<SharedSuggestionProvider, ?> createArgument(String id, ArgumentType<?> type, @Nullable Identifier suggestions) {
            return RequiredArgumentBuilder.argument(id, type);
        }

        @Override
        public ArgumentBuilder<SharedSuggestionProvider, ?> configure(ArgumentBuilder<SharedSuggestionProvider, ?> node, boolean executable, boolean restricted) {
            return executable ? node.executes(typed -> 0) : node;
        }
    }
}
