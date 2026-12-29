package com.nishiyu.enderframelib.gametest;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.RootCommandNode;
import io.netty.buffer.Unpooled;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.server.level.ServerLevel;

/** クライアントが、サーバーから届いたパケットで組むコマンドの木。 */
final class SentCommands {
    private SentCommands() {}

    static CommandDispatcher<SharedSuggestionProvider> of(ServerLevel level) {
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        @SuppressWarnings("unchecked")
        RootCommandNode<SharedSuggestionProvider> root = (RootCommandNode<SharedSuggestionProvider>) (RootCommandNode<?>) level.getServer().getCommands().getDispatcher().getRoot();
        ClientboundCommandsPacket.STREAM_CODEC.encode(wire, new ClientboundCommandsPacket(root));
        return new CommandDispatcher<>(ClientboundCommandsPacket.STREAM_CODEC.decode(wire).getRoot(CommandBuildContext.simple(level.registryAccess(), level.enabledFeatures())));
    }
}
