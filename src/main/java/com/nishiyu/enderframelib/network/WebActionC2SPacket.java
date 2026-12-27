package com.nishiyu.enderframelib.network;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

@ApiStatus.Internal
public record WebActionC2SPacket(String sessionId, String action, CompoundTag payload) implements CustomPacketPayload {
    public static final Type<WebActionC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "web_action"));

    /** {@code action}: このセッションをもう見ていない（送った人を閲覧者から外す）。 */
    public static final String STOP_VIEWING = "stop_viewing";

    /** @param sync 最後に受け取った木の番号（開き直した頁と行き違ったら、サーバーが見分ける） */
    public static WebActionC2SPacket stopViewing(String sessionId, long sync) {
        CompoundTag payload = new CompoundTag();
        payload.putLong("Sync", sync);
        return new WebActionC2SPacket(sessionId, STOP_VIEWING, payload);
    }

    public static final StreamCodec<FriendlyByteBuf, WebActionC2SPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> packet.write(buf),
            WebActionC2SPacket::new
    );

    public WebActionC2SPacket(FriendlyByteBuf buf) {
        this(buf.readUtf(256), buf.readUtf(64), WireTags.read(buf, WireLimit.TO_SERVER) instanceof CompoundTag tag ? tag : new CompoundTag());
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeUtf(sessionId, 256);
        buf.writeUtf(action, 64);
        WireTags.write(buf, payload != null ? payload : new CompoundTag());
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
