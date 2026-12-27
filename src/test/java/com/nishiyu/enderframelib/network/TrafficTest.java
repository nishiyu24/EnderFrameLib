package com.nishiyu.enderframelib.network;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.netty.buffer.Unpooled;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 送った数と量の数え方（EF0-2）。 */
class TrafficTest {
    @BeforeEach
    @AfterEach
    void clean() { Traffic.reset(); }

    @Test
    @DisplayName("量は接続へ書いた分だけ増え、包んでも中身は変わらない")
    void bytesAreCountedWhenWritten() {
        StateDeltaS2CPacket packet = StateDeltaS2CPacket.closed(7, "block:1,2,3");
        FriendlyByteBuf plain = new FriendlyByteBuf(Unpooled.buffer()), counted = new FriendlyByteBuf(Unpooled.buffer());
        try {
            StateDeltaS2CPacket.STREAM_CODEC.encode(plain, packet);
            counted.writeInt(1); // ほかの中身の後ろに書いても、このパケットの分だけを数える
            var codec = Traffic.counted(StateDeltaS2CPacket.TYPE, StateDeltaS2CPacket.STREAM_CODEC);
            codec.encode(counted, packet);
            codec.encode(counted, packet);
            Traffic.sent(packet);
            assertEquals(Map.of("state_delta", new Traffic.Sent(1, 2L * plain.readableBytes())), Traffic.totals());
            counted.readInt();
            assertEquals(plain, new FriendlyByteBuf(counted.readBytes(plain.readableBytes())));
        } finally {
            plain.release();
            counted.release();
        }
    }
}
