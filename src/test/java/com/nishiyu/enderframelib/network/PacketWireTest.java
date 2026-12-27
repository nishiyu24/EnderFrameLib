package com.nishiyu.enderframelib.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ServerTrees;
import com.nishiyu.enderframelib.server.WebSession;
import com.nishiyu.enderframelib.server.WebSessionManager;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 全てのパケットを実際のバイト列に通す（EF1-3）。シングルプレイは直列化を通らないので、大きい頁がマルチプレイでだけ切断になることに
 * 気づけなかった。
 */
class PacketWireTest {

    static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T packet) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            codec.encode(buf, packet);
            T decoded = codec.decode(buf);
            assertEquals(0, buf.readableBytes(), "読み残しが無いこと");
            return decoded;
        } finally {
            buf.release();
        }
    }

    private static CompoundTag page(String html) {
        WebSession session = new WebSession("wire", s -> {});
        session.loadHtml(html);
        return WebSessionManager.packDom(session);
    }

    private static void survives(CompoundTag tree) {
        WebSyncS2CPacket back = roundTrip(WebSyncS2CPacket.STREAM_CODEC, new WebSyncS2CPacket("wire", "dom_sync", tree));
        assertEquals("dom_sync", back.action());
        assertEquals(tree, back.data());
    }

    @Test
    @DisplayName("70 KB の CSS を持つ頁が往復する")
    void aLargeStylesheetSurvives() {
        CompoundTag tag = page("<p>x</p>");
        String css = ".あ{color:red}".repeat(5000); // UTF-8 で 70 KB を超える
        tag.putString("CssString", css);
        survives(tag);
        survives(page("<style>" + css + "</style><p>x</p>"));
    }

    @Test
    @DisplayName("5,000 要素の頁が往復し、文書に戻せる")
    void aPageWithThousandsOfElementsSurvives() {
        StringBuilder html = new StringBuilder("<ul>");
        for (int i = 0; i < 5000; i++) html.append("<li id=r").append(i).append(" class='row odd'>row ").append(i).append("</li>");
        CompoundTag tag = page(html + "</ul>");
        survives(tag);
        CompoundTag back = roundTrip(WebSyncS2CPacket.STREAM_CODEC, new WebSyncS2CPacket("wire", "dom_sync", tag)).data();
        var target = ServerTrees.parse("");
        assertEquals(1, HtmlNodeSerializer.deserializeChildren(back.getCompound("DomTree"), target).size());
    }

    @Test
    @DisplayName("深い入れ子の頁が往復する")
    void aDeepPageSurvives() {
        survives(page("<div>".repeat(400) + "deep"));
    }

    @Test
    @DisplayName("Headless State の長い文字列・大きい表が往復する")
    void aLargeStateValueSurvives() {
        CompoundTag values = new CompoundTag();
        StateNbtConverter.putValue(values, "text", "あ".repeat(40_000));
        StateNbtConverter.putValue(values, "rows", java.util.stream.IntStream.range(0, 5000)
                .mapToObj(i -> Map.of("id", i, "name", "row " + i, "count", i * 2)).toList());
        StateNbtConverter.KeyTable keys = StateNbtConverter.KeyTable.of(List.of("text", "rows"));
        OpenUiS2CPacket open = roundTrip(OpenUiS2CPacket.STREAM_CODEC, new OpenUiS2CPacket("mymod:t", "wire:1", 9001, keys, values));
        assertEquals(values, open.initialState());
        StateDeltaS2CPacket delta = roundTrip(StateDeltaS2CPacket.STREAM_CODEC,
                new StateDeltaS2CPacket(9001, "wire:1", keys, keys.size(), values, java.util.List.of(), false));
        assertEquals(values, delta.deltas());
        StateNbtConverter.clearReceivedKeyTables();
    }

    @Test
    @DisplayName("先に測った大きさは、実際に書いたバイト数と同じ")
    void theMeasuredSizeIsTheWrittenSize() {
        CompoundTag tag = page("<style>.あ::before{content:'😀'}</style><p title='日本語'>x</p>".repeat(20));
        tag.putIntArray("ints", new int[] {1, 2, 3});
        tag.putLongArray("longs", new long[] {1, 2});
        tag.putByteArray("bytes", new byte[] {1});
        tag.putDouble("d", 1.5);
        tag.putShort("s", (short) 1);
        tag.putLong("l", 1);
        tag.putFloat("f", 1);
        StateNbtConverter.putValue(tag, "mixed", List.of(1, "x", List.of()));
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        WireTags.write(buf, tag);
        assertEquals(buf.readableBytes(), WireTags.measure(tag).bytes());
        assertEquals(tag, WireTags.read(buf, WireLimit.TO_CLIENT));
        buf.release();
    }

    @Test
    @DisplayName("上限を超える・壊れたバイト列は、場所を取る前に断る")
    void hostileBytesAreRejected() {
        CompoundTag big = new CompoundTag();
        big.putString("Value", "x".repeat(200_000));
        CompoundTag deep = new CompoundTag();
        for (int i = 0; i < 40; i++) {
            CompoundTag outer = new CompoundTag();
            outer.put("a", deep);
            deep = outer;
        }
        for (CompoundTag tag : List.of(big, deep)) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            WireTags.write(buf, tag);
            assertThrows(DecoderException.class, () -> WireTags.read(buf, WireLimit.TO_SERVER));
            buf.release();
        }
        // 型の後に、中身の無い大きな件数・長さ（文字列・表・一覧・int の配列）
        for (int type : new int[] {8, 10, 9, 11}) {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
            buf.writeByte(type);
            if (type == 9) buf.writeByte(1);
            if (type == 11) buf.writeInt(Integer.MAX_VALUE);
            else buf.writeVarInt(Integer.MAX_VALUE);
            assertThrows(DecoderException.class, () -> WireTags.read(buf, WireLimit.TO_CLIENT), "type " + type);
            buf.release();
        }
    }

    @Test
    @DisplayName("ほかのパケットも往復する")
    void everyOtherPacketSurvives() {
        CompoundTag payload = new CompoundTag();
        payload.putString("Value", "日本語");
        assertEquals(new WebActionC2SPacket("s", "ui_event", payload),
                roundTrip(WebActionC2SPacket.STREAM_CODEC, new WebActionC2SPacket("s", "ui_event", payload)));
        assertEquals(new UiActionC2SPacket("block:1,2,3", "go", payload),
                roundTrip(UiActionC2SPacket.STREAM_CODEC, new UiActionC2SPacket("block:1,2,3", "go", payload)));
        SubscribeC2SPacket ar = new SubscribeC2SPacket("", false, true, false, 8.0, "all", List.of("Health"), List.of());
        assertEquals(ar.toString(), roundTrip(SubscribeC2SPacket.STREAM_CODEC, ar).toString());
        Map<String, Object> data = Map.of("a", 1, "b", 2.5, "c", List.of("x", true), "d", Map.of("e", 5L));
        PubSubUpdateS2CPacket pub = roundTrip(PubSubUpdateS2CPacket.STREAM_CODEC, new PubSubUpdateS2CPacket("mymod:stats", true, data));
        assertEquals(data, pub.diffData());
        assertTrue(pub.isFull());
        Map<String, Object> removed = new java.util.HashMap<>();
        removed.put("target", null); // 無くなった鍵。「届かなかった」と区別する
        PubSubUpdateS2CPacket gone = roundTrip(PubSubUpdateS2CPacket.STREAM_CODEC, new PubSubUpdateS2CPacket("ar_sync", false, removed));
        assertTrue(gone.diffData().containsKey("target"));
    }
}
