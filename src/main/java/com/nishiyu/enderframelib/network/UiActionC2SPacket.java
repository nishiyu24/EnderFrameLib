package com.nishiyu.enderframelib.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * 頁の動作（{@code onclick="server:…"}・{@code sendServerAction}）をサーバーへ知らせる。
 *
 * <p>動作の書き方 {@code [server:]名前[:引数]} を読むのは {@link #of} だけで、パケットには分けた後の名前と値が入る。以前は画面・HUD・
 * 世界の面で読み方が違い、面では {@code server:buy:sword} の引数が失われていた。</p>
 *
 * @param instanceId 動作の起きた UI（メニューだけに結びついた画面は空）
 * @param action     動作の名前
 * @param elementId  動作を書いた要素の id（無ければ空）
 * @param eventName  イベントの名前（{@code onclick} ほか。コードから送った動作は {@code rpc}）
 * @param value      値（書かれた引数か、イベントの値）
 */
@ApiStatus.Internal
public record UiActionC2SPacket(String instanceId, String action, String elementId, String eventName, String value) implements CustomPacketPayload {

    /** コードから送った動作のイベントの名前。 */
    public static final String RPC = "rpc";

    private static final String PREFIX = "server:";
    private static final int MAX_ID = 256;
    private static final int MAX_ACTION = 128;
    private static final int MAX_EVENT = 64;
    /** 値の長さの上限（文字数）。 */
    public static final int MAX_VALUE = WireLimit.TO_SERVER.bytes();

    public static final Type<UiActionC2SPacket> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("enderframelib", "ui_action"));

    public static final StreamCodec<FriendlyByteBuf, UiActionC2SPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> packet.write(buf), UiActionC2SPacket::read);

    /** 動作の字句 {@code written} を読んで作る。{@code value} が空なら、書かれた引数が値になる。 */
    public static UiActionC2SPacket of(String instanceId, String written, @Nullable String elementId, @Nullable String eventName,
                                       @Nullable String value) {
        String name = isForServer(written) ? written.substring(PREFIX.length()) : written;
        String argument = "";
        int colon = name.indexOf(':');
        if (colon >= 0) {
            argument = name.substring(colon + 1);
            name = name.substring(0, colon);
        }
        return new UiActionC2SPacket(instanceId != null ? instanceId : "", name, elementId != null ? elementId : "",
                eventName != null && !eventName.isEmpty() ? eventName : RPC, value != null && !value.isEmpty() ? value : argument);
    }

    /** サーバーへ送ると書いた動作（{@code server:…}）か。 */
    public static boolean isForServer(String written) {
        return written.startsWith(PREFIX);
    }

    /** 動作に引数が書いてあるか。頁に書いた引数は、イベントが自動で付ける値（クリックの位置など）に勝つ。 */
    public static boolean hasArgument(String written) {
        return written.indexOf(':', isForServer(written) ? PREFIX.length() : 0) >= 0;
    }

    /** 1 つのパケットに書ける長さに収まるか（収まらないものを書くと、例外で接続が切れる）。 */
    public boolean fits() {
        return instanceId.length() <= MAX_ID && action.length() <= MAX_ACTION && elementId.length() <= MAX_ID
                && eventName.length() <= MAX_EVENT && value.length() <= MAX_VALUE;
    }

    private static UiActionC2SPacket read(FriendlyByteBuf buf) {
        return new UiActionC2SPacket(buf.readUtf(MAX_ID), buf.readUtf(MAX_ACTION), buf.readUtf(MAX_ID), buf.readUtf(MAX_EVENT), buf.readUtf(MAX_VALUE));
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeUtf(instanceId, MAX_ID);
        buf.writeUtf(action, MAX_ACTION);
        buf.writeUtf(elementId, MAX_ID);
        buf.writeUtf(eventName, MAX_EVENT);
        buf.writeUtf(value, MAX_VALUE);
    }

    @Override
    public @NotNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
