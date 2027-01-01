package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.devtools.page.KnownPage;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** 一覧から試しに開いたページ 1 枚（EF13-3）。Minecraft のスレッドだけ。 */
interface TrialPage {
    /** 手元のファイルのページを試すときの、セッションの名前。 */
    String ID = "devtools_trial";

    /**
     * 開き方。
     *
     * @param width  ページの幅（CSS px。0 なら画面いっぱい。{@code height} も同じ）
     * @param hud    画面でなく、HUD として出すか
     * @param values 渡す値
     */
    record Way(int width, int height, boolean hud, Map<String, Object> values) {}

    /** 渡す値を替える（null で消す）。 */
    void value(String key, @Nullable Object value);

    /** まだ出ているか。 */
    boolean isOpen();

    void close();

    /**
     * 開く。
     *
     * @param acted ページの操作を受ける（サーバーのページの操作はサーバーへ届くので、来ない）
     */
    static TrialPage open(KnownPage page, Way way, Consumer<OwnPage.Action> acted) {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (page.server() && server != null) return new Served(server, page.name(), way);
        return new Own(page.name(), way, acted);
    }

    /** 手元のファイル。サーバーには何も送らないので、サーバーにこのページを知る物が無くても試せる。 */
    final class Own implements TrialPage {
        private final OwnPage page = new OwnPage(ID);

        Own(String name, Way way, Consumer<OwnPage.Action> acted) {
            ClientTemplateManager.clearCache(); // 閉じている間に直されたファイル
            page.takeServerActions();
            page.listener(new OwnPage.Listener() {
                @Override public void action(OwnPage.Action action) { acted.accept(action); }

                @Override public void gone() {}
            });
            page.show(name, "", way.width, way.height);
            way.values.forEach(page::set);
            if (way.hud) page.openHud(HudOptions.DEFAULT);
            else page.openScreen();
        }

        @Override public void value(String key, @Nullable Object value) { page.set(key, value); }

        @Override public boolean isOpen() { return !page.isClosed(); }

        @Override public void close() { page.close(); }
    }

    /** 自分のワールドのデータパックのページ。{@code Ui.datapack} で開くのと同じ。 */
    final class Served implements TrialPage {
        private final MinecraftServer server;
        /** 開いたページの状態（サーバーのスレッドだけ。開けなかったら null）。 */
        private @Nullable UIState state;
        private volatile boolean open = true;

        Served(MinecraftServer server, String name, Way way) {
            this.server = server;
            var me = Minecraft.getInstance().player.getUUID();
            server.execute(() -> {
                ServerPlayer player = server.getPlayerList().getPlayer(me);
                Ui page = Ui.datapack(name).size(way.width, way.height);
                state = player == null ? null : way.hud ? EnderFrameAPI.get().hud(player, page) : EnderFrameAPI.get().open(player, page);
                open = state != null;
                if (state != null) way.values.forEach(state::set);
            });
        }

        @Override public void value(String key, @Nullable Object value) { server.execute(() -> { if (state != null && !state.isClosed()) state.set(key, value); }); }

        @Override
        public boolean isOpen() {
            if (open) server.execute(() -> open = state != null && !state.isClosed());
            return open;
        }

        @Override
        public void close() {
            open = false;
            server.execute(() -> { if (state != null) state.close(); });
        }
    }
}
