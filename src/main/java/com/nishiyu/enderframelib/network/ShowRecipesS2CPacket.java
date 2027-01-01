package com.nishiyu.enderframelib.network;

import com.nishiyu.enderframelib.api.ItemText;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

/** アイテム {@code item}（{@link ItemText} の形）を作るレシピを、受け手のレシピの MOD で開く（EF14-1）。 */
public record ShowRecipesS2CPacket(String item) implements CustomPacketPayload {

    public static final Type<ShowRecipesS2CPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "show_recipes"));

    public static final StreamCodec<FriendlyByteBuf, ShowRecipesS2CPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeUtf(packet.item, ItemText.MAX_LENGTH), buf -> new ShowRecipesS2CPacket(buf.readUtf(ItemText.MAX_LENGTH)));

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    void handle(ClientReceiver client) {
        client.showRecipes(item);
    }
}
