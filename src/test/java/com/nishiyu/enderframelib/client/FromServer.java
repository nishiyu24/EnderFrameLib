package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.boot.ServerPackets;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import com.nishiyu.enderframelib.network.StateNbtConverter.KeyTable;
import com.nishiyu.enderframelib.network.UiPlacement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/** 試験の補助: サーバーから届いたパケットを、ゲームと同じ受け手（{@link ServerPackets}）へ渡す。 */
public final class FromServer {

    private static final ServerPackets CLIENT = new ServerPackets(new PageNotices());
    private static int sync;

    private FromServer() {}

    /** サーバーの状態が送ったパケットを受け取る。 */
    public static void receive(CustomPacketPayload packet) {
        switch (packet) {
            case OpenUiS2CPacket open -> CLIENT.openUi(open);
            case StateDeltaS2CPacket delta when delta.closed() -> CLIENT.closeUi(delta.instanceId());
            case StateDeltaS2CPacket delta -> CLIENT.changeState(delta.instanceId(), delta.deltas(), delta.removed());
            default -> throw new IllegalArgumentException(packet.toString());
        }
    }

    /** テンプレートの画面を開く。 */
    public static void open(String templateId, String id, CompoundTag values) {
        send(PageContent.template(templateId), id, values, UiPlacement.SCREEN, 854, 480);
    }

    /** テンプレートを、ブロックの面に貼る。 */
    public static void openSurface(String templateId, String id, CompoundTag values, int width, int height) {
        send(PageContent.template(templateId), id, values, UiPlacement.SURFACE, width, height);
    }

    /** 今映っている所に、HTML のページを送る。 */
    public static void page(String id, String html, int width, int height) {
        page(id, PageContent.html(html, "", null), new CompoundTag(), width, height);
    }

    public static void page(String id, PageContent page, CompoundTag values, int width, int height) {
        send(page, id, values, UiPlacement.CONTENT, width, height);
    }

    public static void send(PageContent page, String id, CompoundTag values, UiPlacement placement, int width, int height) {
        CLIENT.openUi(new OpenUiS2CPacket(page, id, 1, KeyTable.EMPTY, values, placement, width, height, false, ++sync));
    }

    public static void change(String id, CompoundTag changed, String... removed) {
        CLIENT.changeState(id, changed, List.of(removed));
    }

    /** サーバーが UI を閉じた。 */
    public static void close(String id) {
        CLIENT.closeUi(id);
    }

    /** 最後に {@link #send} した「開く」の番号。 */
    public static int lastSync() {
        return sync;
    }
}
