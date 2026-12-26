package com.nishiyu.enderframelib.devtest.mcworld;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.DecoderException;
import java.util.function.Consumer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketListener;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.TickablePacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.GameProtocols;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 中のプレイヤーの接続の片側。Minecraft 自身のパケットを Minecraft 自身の形式でバイトの列にし、外側の本物の接続に載せる荷（{@link Tunnel}）として
 * 渡す。1 人遊びでもサーバーでも同じ道を通り、両側が同じ物を持ち合うことも無い。
 *
 * <p>送るのはどのスレッドからでもよい。受けるのは、その側の Minecraft のスレッドだけ。</p>
 */
final class Wire extends Connection {
    private static final Logger LOG = LoggerFactory.getLogger(McWorld.NAMESPACE);
    /** 1 つのパケットの大きさの上限（本物の接続の、圧縮を解いた後の上限と同じ）。 */
    private static final int LARGEST = 8 << 20;

    private final int piece;
    private final StreamCodec<ByteBuf, Packet<?>> writes, reads;
    private final ByteBuf out = Unpooled.buffer(4096), in = Unpooled.buffer(4096);
    private final ProtocolInfo<?> inbound;
    @Nullable
    private PacketListener listener;
    private long sentBytes, receivedBytes;

    /**
     * @param piece 1 つの荷の大きさの上限
     * @param outer 載せる本物の接続（MOD の荷の取り決めを引き継ぐ）
     */
    Wire(PacketFlow receiving, int piece, RegistryAccess registries, ConnectionType type, Connection outer) {
        super(receiving);
        this.piece = piece;
        var decorate = RegistryFriendlyByteBuf.decorator(registries, type);
        ProtocolInfo<?> toClient = GameProtocols.CLIENTBOUND_TEMPLATE.bind(decorate), toServer = GameProtocols.SERVERBOUND_TEMPLATE.bind(decorate);
        boolean server = receiving == PacketFlow.SERVERBOUND;
        inbound = server ? toServer : toClient;
        writes = codec(server ? toClient : toServer);
        reads = codec(inbound);
        new EmbeddedChannel(this); // 開いている・閉じたの状態と、NeoForge が接続に付ける値の置き場所
        ChannelAttributes.setConnectionType(this, type);
        var setup = ChannelAttributes.getPayloadSetup(outer);
        if (setup != null) ChannelAttributes.setPayloadSetup(this, setup);
        ChannelAttributes.getOrCreateAdHocChannels(this).addAll(ChannelAttributes.getOrCreateAdHocChannels(outer));
    }

    @SuppressWarnings("unchecked")
    private static StreamCodec<ByteBuf, Packet<?>> codec(ProtocolInfo<?> info) { return (StreamCodec<ByteBuf, Packet<?>>) (StreamCodec<ByteBuf, ?>) info.codec(); }

    // ------------------------------------------------------------------ 送る

    @Override
    public void send(Packet<?> packet, @Nullable PacketSendListener done, boolean flush) {
        if (!isConnected()) return;
        try {
            synchronized (out) {
                if (packet instanceof BundlePacket<?> b) for (Packet<?> p : b.subPackets()) write(p); // 荷は丸ごと届いてから処理するので、束の印は要らない
                else write(packet);
            }
        } catch (RuntimeException e) {
            LOG.error("中のパケット {} を書けない", packet.type(), e);
            disconnect(Component.literal("パケットを書けない: " + packet.type()));
            return;
        }
        if (done != null) done.onSuccess();
    }

    private void write(Packet<?> packet) {
        int at = out.writerIndex();
        out.writeInt(0);
        try {
            writes.encode(out, packet);
        } catch (RuntimeException e) {
            out.writerIndex(at);
            if (packet.isSkippable()) return;
            throw e;
        }
        out.setInt(at, out.writerIndex() - at - 4);
    }

    /** 溜めた分を、荷の大きさに切って渡す。 */
    void drain(Consumer<byte[]> to) {
        synchronized (out) {
            while (out.isReadable()) {
                byte[] b = new byte[Math.min(piece, out.readableBytes())];
                out.readBytes(b);
                sentBytes += b.length;
                to.accept(b);
            }
            out.clear();
        }
    }

    // ------------------------------------------------------------------ 受ける

    void receive(byte[] bytes) {
        if (!isConnected()) return;
        receivedBytes += bytes.length;
        in.discardReadBytes();
        in.writeBytes(bytes);
    }

    /** 届いて、まだ処理していない大きさ。 */
    int waiting() { return in.readableBytes(); }

    /**
     * 届いたパケットを、本物の受け手へ順に渡す。
     *
     * @param most  渡す数の上限
     * @param until この時刻（{@link System#nanoTime}）を過ぎたら、残りは次に回す
     * @return 渡した数
     */
    int deliver(int most, long until) {
        int n = 0;
        for (Packet<?> p; n < most && (p = next()) != null; ) {
            n++;
            pass(p, listener);
            if (System.nanoTime() > until) break;
        }
        return n;
    }

    /** 届いたパケットを 1 つ取り出す（揃っていなければ {@code null}）。 */
    @Nullable
    Packet<?> next() {
        if (!isConnected() || in.readableBytes() < 4) return null;
        int size = in.getInt(in.readerIndex());
        if (size < 0 || size > LARGEST) throw new DecoderException("パケットの大きさ " + size);
        if (in.readableBytes() < 4 + size) return null;
        in.skipBytes(4);
        ByteBuf one = in.readSlice(size);
        Packet<?> p = reads.decode(one);
        if (one.isReadable()) throw new DecoderException(p.type() + " の後ろに " + one.readableBytes() + " バイト余る");
        return p;
    }

    @SuppressWarnings("unchecked")
    private static <T extends PacketListener> void pass(Packet<T> packet, PacketListener to) {
        if (to == null || !to.shouldHandleMessage(packet)) return;
        try {
            packet.handle((T) to);
        } catch (RuntimeException e) {
            to.onPacketError(packet, e);
        }
    }

    // ------------------------------------------------------------------ 本物の接続の代わり

    /** 形式は初めから決まっているので、受け手だけを替える。 */
    @Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> info, T to) { listener = to; }

    void listener(PacketListener to) { listener = to; }

    @Override public void setupOutboundProtocol(ProtocolInfo<?> info) { }

    @Override public ProtocolInfo<?> getInboundProtocol() { return inbound; }

    @Nullable @Override public PacketListener getPacketListener() { return listener; }

    @Override public void flushChannel() { }

    @Override
    public void tick() {
        if (isConnected() && listener instanceof TickablePacketListener t) t.tick();
        super.tick();
    }

    long sentBytes() { return sentBytes; }

    long receivedBytes() { return receivedBytes; }
}
