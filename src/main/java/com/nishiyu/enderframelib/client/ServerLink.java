package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.loader.client.ServerConnection;
import com.nishiyu.enderframelib.network.RequestUiC2SPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * サーバーへの送信口。クライアントからの送信は全てここを通す（EF10-1）。EnderFrameLib の無いサーバーにもつなげるので、相手に受ける口が
 * あるものだけを送る。無ければ捨てて、理由を 1 つの接続で 1 度だけログに書く（ローダーは、相手に口の無いものを送ると例外を投げる）。
 */
public final class ServerLink {
    /** 送る所（試験は替える）。Minecraft のスレッドで呼ぶ。 */
    private static volatile Consumer<CustomPacketPayload> sender = ServerLink::toConnection;
    /** この接続で、送れない理由をもう書いたか（Minecraft のスレッド）。 */
    private static boolean told;

    private ServerLink() {}

    /** 送る所を替える（{@code null} で既定に戻す）。 */
    public static void use(@Nullable Consumer<CustomPacketPayload> replacement) { sender = replacement != null ? replacement : ServerLink::toConnection; }

    /** どのスレッドからでもよい。送るのは Minecraft のスレッド（M3f-9b。決定 CE ④）。1 つのパケットに書けない長さの操作と ID は送らない。 */
    public static void send(CustomPacketPayload packet) {
        if (packet instanceof UiActionC2SPacket action && !action.fits()) {
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] the action '{}' of UI '{}' is too long to send ({} characters)",
                    action.action(), action.instanceId(), action.value().length());
            return;
        }
        if (packet instanceof RequestUiC2SPacket page && !page.fits()) {
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] the id of a page is too long to ask the server for it ({} characters): {}...",
                    page.instanceId().length(), page.instanceId().substring(0, 64));
            return;
        }
        ClientLogicThreads.toGame(() -> sender.accept(packet));
    }

    /** つないでいるサーバーに EnderFrameLib があるか（つないでいなければ false）。 */
    public static boolean isOpen() {
        ServerConnection server = ServerConnection.now();
        return server != null && server.canReceive(UiActionC2SPacket.TYPE);
    }

    /** ワールドを離れた。次のサーバーでは、理由をまた 1 度書く。 */
    static void leaveWorld() { told = false; }

    private static void toConnection(CustomPacketPayload packet) {
        ServerConnection server = ServerConnection.now();
        if (server != null) deliver(packet, p -> server.canReceive(p.type()), server::send); // 無ければ、ゲームの外か切断の途中
    }

    /** 受ける口があれば送る。無いと初めて分かったときに、理由を書く。書いたら true。 */
    static boolean deliver(CustomPacketPayload packet, Predicate<CustomPacketPayload> accepts, Consumer<CustomPacketPayload> out) {
        if (accepts.test(packet)) {
            out.accept(packet);
            return false;
        }
        if (told) return false;
        told = true;
        EnderFrameLib.LOGGER.warn("[EnderFrameLib] this server does not have EnderFrameLib, so nothing is sent to it (first: {}). Screens and HUDs opened by"
                + " client code work; server actions, data-channel values and entity NBT stay empty. EnderFrameClientAPI.isInstalledOnServer() tells which"
                + " server this is", packet.type().id());
        return true;
    }
}
