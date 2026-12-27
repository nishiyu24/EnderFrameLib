package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/** 1 つの {@link UIStateImpl} が送ったパケットの控え（単体試験の仮のプレイヤーには接続が無い）。 */
public final class SentPackets {

    private record Sent(ServerPlayer player, CustomPacketPayload packet) {}

    private final List<Sent> sent = new ArrayList<>();

    private SentPackets() {}

    public static SentPackets of(UIStateImpl state) {
        SentPackets log = new SentPackets();
        state.setPacketSender((player, packet) -> log.sent.add(new Sent(player, packet)));
        return log;
    }

    public List<CustomPacketPayload> to(ServerPlayer player) {
        return sent.stream().filter(s -> s.player == player).map(Sent::packet).toList();
    }

    public List<OpenUiS2CPacket> pagesTo(ServerPlayer player) {
        return to(player).stream().filter(OpenUiS2CPacket.class::isInstance).map(OpenUiS2CPacket.class::cast).toList();
    }

    public List<StateDeltaS2CPacket> deltasTo(ServerPlayer player) {
        return to(player).stream().filter(StateDeltaS2CPacket.class::isInstance).map(StateDeltaS2CPacket.class::cast).toList();
    }

    public int count() {
        return sent.size();
    }

    public void clear() {
        sent.clear();
    }
}
