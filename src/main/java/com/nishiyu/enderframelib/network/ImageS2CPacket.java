package com.nishiyu.enderframelib.network;

import java.util.Arrays;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * サーバーの画像の 1 切れ（EF11-5。{@link RequestImageC2SPacket} の答え）。渡せない画像と、替わった画像の知らせも兼ねる。
 *
 * @param total   画像の全体のバイト数（{@link #NONE}・{@link #CHANGED} のこともある）
 * @param version 中身の目印。途中で替わったら、初めから頼み直す
 * @param from    この切れが何バイト目からか
 */
public record ImageS2CPacket(String name, int total, long version, int from, byte[] part) implements CustomPacketPayload {
    /** 1 切れの大きさ。小さいほど、ほかのパケットが待たずに済む。 */
    public static final int PART_BYTES = 16 << 10;
    /** 1 枚の大きさの上限。 */
    public static final int MAX_IMAGE_BYTES = 2 << 20;
    /** {@link #total} の値: 渡せない（無い・大きすぎる・見せてよい人でない）。 */
    private static final int NONE = 0;
    /** {@link #total} の値: 前に渡した画像が替わった。 */
    private static final int CHANGED = -1;

    public static final Type<ImageS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "image"));

    public static final StreamCodec<FriendlyByteBuf, ImageS2CPacket> STREAM_CODEC = StreamCodec.of((buf, packet) -> packet.write(buf), ImageS2CPacket::read);

    /** {@code from} バイト目からの頼みを断る。 */
    public static ImageS2CPacket none(String name, int from) { return new ImageS2CPacket(name, NONE, 0, from, new byte[0]); }

    public static ImageS2CPacket changed(String name) { return new ImageS2CPacket(name, CHANGED, 0, 0, new byte[0]); }

    /** 画像 {@code image} の、{@code from} バイト目からの 1 切れ。 */
    public static ImageS2CPacket part(String name, byte[] image, long version, int from) {
        return new ImageS2CPacket(name, image.length, version, from, Arrays.copyOfRange(image, from, Math.min(image.length, from + PART_BYTES)));
    }

    public boolean isNone() { return total == NONE; }

    public boolean isChanged() { return total == CHANGED; }

    private void write(FriendlyByteBuf buf) {
        buf.writeUtf(name, RequestImageC2SPacket.MOST_NAME);
        buf.writeInt(total).writeInt(from);
        if (total > 0) buf.writeLong(version).writeByteArray(part);
    }

    private static ImageS2CPacket read(FriendlyByteBuf buf) {
        String name = buf.readUtf(RequestImageC2SPacket.MOST_NAME);
        int total = buf.readInt(), from = buf.readInt();
        return total > 0 ? new ImageS2CPacket(name, total, buf.readLong(), from, buf.readByteArray(PART_BYTES)) : new ImageS2CPacket(name, total, 0, from, new byte[0]);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    void handle(ClientReceiver client) {
        client.image(this);
    }
}
