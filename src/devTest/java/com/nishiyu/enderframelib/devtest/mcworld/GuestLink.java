package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundTeleportToEntityPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.util.StringUtil;

/**
 * 中のプレイヤーの、サーバーの側の受け手。届いた値の検査（動ける速さ・手の届く距離・持ち物）は、全て親の本物の処理がする。ここで足すのは、
 * 外のワールドへ届く口（チャット・命令・観戦の移動・MOD の荷・切断の後始末）を塞ぐことだけ。チャットは、中にいる人だけに届け直す。
 */
final class GuestLink extends ServerGamePacketListenerImpl {
    /** 続けて送れるチャットの数と、1 つ分が戻るまでの刻み。 */
    private static final int BURST = 5, REST = 20;

    private final Consumer<String> gone;
    private int said;
    private long saidAt;

    GuestLink(MinecraftServer server, Wire wire, ServerPlayer player, CommonListenerCookie cookie, Consumer<String> gone) {
        super(server, wire, player, cookie);
        this.gone = gone;
        wire.listener(this);
    }

    /** 親は、外の全員へ「退出しました」と知らせ、外のフォルダーへ保存する。 */
    @Override public void onDisconnect(DisconnectionDetails details) { gone.accept(details.reason().getString()); }

    /** 親は、署名と文字の検査を別のスレッドへ回し、終わったときの全員（外の人）へ送る。ここでは検査の後、中のワールドにいる人へすぐ送る。 */
    @Override
    public void handleChat(ServerboundChatPacket packet) {
        String text = packet.message().strip();
        if (text.isEmpty() || text.length() > SharedConstants.MAX_CHAT_LENGTH || !text.chars().allMatch(c -> StringUtil.isAllowedChatCharacter((char) c)) || !room(player.server.getTickCount())) return;
        Component line = Component.translatable("chat.type.text", player.getDisplayName(), text);
        for (ServerPlayer p : player.serverLevel().players()) p.sendSystemMessage(line);
    }

    /** チャットを 1 つ送ってよいか（送り過ぎは捨てる）。 */
    private boolean room(long tick) {
        long back = (tick - saidAt) / REST;
        if (back > 0) {
            said = (int) Math.max(0, said - back);
            saidAt = tick;
        }
        if (said >= BURST) return false;
        said++;
        return true;
    }

    private void refuse() { if (room(player.server.getTickCount())) player.sendSystemMessage(Component.literal("中のワールドでは、命令は使えません").withStyle(ChatFormatting.RED)); }

    /** 命令の多くは、外のワールドとサーバー全体に効く。 */
    @Override public void handleChatCommand(ServerboundChatCommandPacket packet) { refuse(); }

    @Override public void handleSignedChatCommand(ServerboundChatCommandSignedPacket packet) { refuse(); }

    @Override public void handleTeleportToEntityPacket(ServerboundTeleportToEntityPacket packet) { }

    @Override public void handleCustomPayload(ServerboundCustomPayloadPacket packet) { if (Tunnel.passes(packet.payload())) super.handleCustomPayload(packet); }
}
