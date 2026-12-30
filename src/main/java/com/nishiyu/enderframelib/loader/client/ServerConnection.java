package com.nishiyu.enderframelib.loader.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;

/** 今つないでいるサーバー。 */
public final class ServerConnection {
    private final ClientPacketListener connection;

    private ServerConnection(ClientPacketListener connection) { this.connection = connection; }

    /** 無ければ null（ゲームの外か、切断の途中）。 */
    public static @Nullable ServerConnection now() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc != null ? mc.getConnection() : null;
        return connection != null ? new ServerConnection(connection) : null;
    }

    /** サーバーに、このパケットを受ける口があるか。 */
    public boolean canReceive(CustomPacketPayload.Type<?> type) { return connection.hasChannel(type); }

    /** 受ける口の無いサーバーに送ると、例外を投げる。 */
    public void send(CustomPacketPayload packet) { connection.send(packet); }
}
