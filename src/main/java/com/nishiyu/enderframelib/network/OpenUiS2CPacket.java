package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.network.StateNbtConverter.KeyTable;
import com.nishiyu.enderframelib.network.StateNbtConverter.ReceivedKeyTables;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * 1 つの UI（{@code UIState}）の頁と値の全体を渡す。画面・HUD・面を開くときと、頁を差し替えたとき・頼まれたときに送る。
 *
 * <p>以後の {@link StateDeltaS2CPacket} はインスタンス ID とキー名を番号で送るため、ここでインスタンスの番号（{@code wireId}）と
 * キー辞書（{@code keys}）の全体を渡す。受信側はデコード時に {@link ReceivedKeyTables} へ登録する。</p>
 *
 * @param width  文書の幅（CSS px）。0 ならサーバーは決めない（画面なら窓いっぱい、ほかはクライアントの今の大きさ）
 * @param height 文書の高さ（同じ決まり）
 * @param sync   送った順の番号（{@link StopViewingC2SPacket} が、最後に受け取った番号を添える）
 */
@ApiStatus.Internal
public record OpenUiS2CPacket(
        PageContent page,
        String instanceId,
        int wireId,
        KeyTable keys,
        CompoundTag initialState,
        UiPlacement placement,
        int width,
        int height,
        int sync
) implements CustomPacketPayload {

    public static final Type<OpenUiS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "open_ui"));

    public static final StreamCodec<FriendlyByteBuf, OpenUiS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> packet.write(buf), OpenUiS2CPacket::read);

    public static OpenUiS2CPacket read(FriendlyByteBuf buf) {
        PageContent page = PageContent.read(buf);
        String instanceId = buf.readUtf(256);
        int wireId = buf.readVarInt();
        KeyTable keys = KeyTable.of(StateNbtConverter.readNames(buf));
        CompoundTag initialState = new CompoundTag();
        StateNbtConverter.readEntries(buf, keys, initialState);
        ReceivedKeyTables.open(wireId, instanceId, keys);
        UiPlacement placement = buf.readEnum(UiPlacement.class);
        int width = buf.readVarInt();
        int height = buf.readVarInt();
        return new OpenUiS2CPacket(page, instanceId, wireId, keys, initialState, placement, width, height, buf.readVarInt());
    }

    public void write(FriendlyByteBuf buf) {
        page.write(buf);
        buf.writeUtf(instanceId, 256);
        buf.writeVarInt(wireId);
        StateNbtConverter.writeNames(buf, keys.names());
        StateNbtConverter.writeEntries(buf, keys, initialState);
        buf.writeEnum(placement);
        buf.writeVarInt(Math.max(0, width));
        buf.writeVarInt(Math.max(0, height));
        buf.writeVarInt(sync);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        EnderFrameNetwork.onClient(context, client -> client.openUi(this));
    }
}
