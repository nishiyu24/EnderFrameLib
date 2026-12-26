package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.function.Consumer;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/**
 * 中のプレイヤーの、サーバーの側の受け手。届いた値の検査（動ける速さ・手の届く距離・持ち物）は、全て親の本物の処理がする。ここで足すのは、
 * 外の世界へ届く口（チャット・命令・観戦の移動・切断の後始末）を塞ぐことだけ。
 */
final class GuestLink extends ServerGamePacketListenerImpl {
    private final Consumer<String> gone;

    GuestLink(MinecraftServer server, Wire wire, ServerPlayer player, CommonListenerCookie cookie, Consumer<String> gone) {
        super(server, wire, player, cookie);
        this.gone = gone;
        wire.listener(this);
    }

    /** 親は、外の全員へ「退出しました」と知らせ、外のフォルダーへ保存する。 */
    @Override public void onDisconnect(DisconnectionDetails details) { gone.accept(details.reason().getString()); }

    @Override public void handleChat(ServerboundChatPacket packet) { }

    @Override public void handleChatCommand(ServerboundChatCommandPacket packet) { }

    @Override public void handleSignedChatCommand(ServerboundChatCommandSignedPacket packet) { }

    @Override public void handleTeleportToEntityPacket(ServerboundTeleportToEntityPacket packet) { }
}
