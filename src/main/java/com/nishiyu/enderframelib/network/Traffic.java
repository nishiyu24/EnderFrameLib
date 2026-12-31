package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * サーバーが送ったパケットの数と、接続へ書いた量（種類ごと。{@code /ef debug server}。EF0-2）。1 人で遊ぶワールドはパケットをバイトにせずに
 * 渡すので、数だけが増えて量は 0 のまま。
 */
public final class Traffic {
    /** 1 種類の合計。 */
    public record Sent(long packets, long bytes) {
        public Sent minus(Sent before) { return before == null ? this : new Sent(packets - before.packets, bytes - before.bytes); }
    }

    private static final class Counter {
        final LongAdder packets = new LongAdder(), bytes = new LongAdder();
    }

    private static final Map<String, Counter> COUNTERS = new ConcurrentHashMap<>();

    private Traffic() {}

    private static Counter of(CustomPacketPayload.Type<?> type) {
        return COUNTERS.computeIfAbsent(type.id().getPath(), id -> new Counter());
    }

    static void sent(CustomPacketPayload payload) { of(payload.type()).packets.increment(); }

    /** 書いた量を数える口（人数分だけ書くので、全員に送った量になる）。 */
    static <B extends FriendlyByteBuf, T extends CustomPacketPayload> StreamCodec<B, T> counted(CustomPacketPayload.Type<T> type, StreamCodec<? super B, T> codec) {
        return StreamCodec.of((buf, payload) -> {
            int from = buf.writerIndex();
            codec.encode(buf, payload);
            of(type).bytes.add(buf.writerIndex() - from);
        }, codec::decode);
    }

    /** 種類の名前 → サーバーが始まってからの合計（コピー）。 */
    public static Map<String, Sent> totals() {
        Map<String, Sent> out = new TreeMap<>();
        COUNTERS.forEach((id, c) -> out.put(id, new Sent(c.packets.sum(), c.bytes.sum())));
        return out;
    }

    /** 数え直す（サーバーが止まったとき）。 */
    public static void reset() { COUNTERS.clear(); }
}
