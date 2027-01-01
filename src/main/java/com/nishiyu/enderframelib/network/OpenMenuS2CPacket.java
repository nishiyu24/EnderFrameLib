package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.api.PageMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/**
 * アイテムの枠のあるページのメニューが開いた（EF10-5）。枠の中身は、この後に Minecraft のパケットで届く。ページと値は {@link OpenUiS2CPacket} で届く。
 *
 * @param containerId メニューの番号（Minecraft が、中身のパケットと押した枠の知らせに添える）
 * @param width       ページの大きさ（CSS px）
 * @param zoomable    プレイヤーがページを拡大・縮小できるか
 * @param menu        クライアントの側のメニュー（{@link PageMenu#forClient}。1 人で遊ぶワールドではバイトにせずに渡るので、サーバーの物を入れない）
 */
public record OpenMenuS2CPacket(int containerId, String sessionId, int width, int height, boolean zoomable, PageMenu menu) implements CustomPacketPayload {

    public static final Type<OpenMenuS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "open_menu"));

    public static final StreamCodec<RegistryFriendlyByteBuf, OpenMenuS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> packet.write(buf), OpenMenuS2CPacket::read);

    private static OpenMenuS2CPacket read(RegistryFriendlyByteBuf buf) {
        return new OpenMenuS2CPacket(buf.readVarInt(), buf.readUtf(256), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), PageMenu.read(buf));
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(containerId);
        buf.writeUtf(sessionId, 256);
        buf.writeVarInt(width);
        buf.writeVarInt(height);
        buf.writeBoolean(zoomable);
        menu.write(buf);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }

    void handle(ClientReceiver client) { client.openMenu(this); }
}
