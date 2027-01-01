package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionInput;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.devtools.game.Inside;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import io.github.bulixengine.host.KeyMods;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * ページごとの拡大・縮小の実機の確認（{@code -Dcompat.check=zoom}。EF14-4）: ホイールとキーを、Minecraft が窓から受け取る口へ送り、100px の四角の大きさを
 * 画素で数える。Ctrl を押しているかだけは、OS のキーの状態を見るので、代わりの答えを渡す。
 */
final class ZoomCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String ID = "compat_zoom";
    private static final int BLUE = 0x2040FF;

    private static final String HTML = "<style>html,body{margin:0;height:100%;background:#fff}div{width:100px;height:100px;background:#2040ff}</style><div></div>";

    private ZoomCheck() {}

    private static class Page extends AbstractEnderScreen {
        Page(int width, int height) {
            super(Component.literal("zoom"), ID, width, height);
            allowZoom();
        }

        @Override protected String buildInitialHtml() { return HTML; }
    }

    /** 大きさの決まったページ（型が違うので、別に覚える）。 */
    private static final class Fixed extends Page {
        Fixed() { super(400, 300); }
    }

    static void run() {
        try {
            doing(() -> MC.setScreen(new Page(0, 0)));
            int whole = shown(0);
            say(whole > 0, "窓いっぱいのページ: 100px の四角が %d 画素", whole);
            wheel(1);
            wheel(1);
            int big = shown(whole);
            say(Math.abs(big - whole * 1.25) <= 1, "Ctrl とホイールで 2 目盛り大きくすると 125%%（%d 画素）", big);
            shot("zoom-0-125");
            doing(() -> MC.setScreen(null));
            until(() -> on(() -> ClientWebManager.getSession(ID) == null), 3000);
            doing(() -> MC.setScreen(new Page(0, 0)));
            int again = shown(0);
            say(again == big, "閉じて開き直しても、同じ大きさ（%d 画素）", again);
            EnderFrameBuiltInConfig.CURRENT.pageZoom = false;
            int off = shown(again);
            say(off == whole, "設定で切ると、開いている画面も元の大きさ（%d 画素）", off);
            wheel(1);
            frames(10);
            say(width() == whole, "切ってある間は、Ctrl とホイールで変わらない（%d 画素）", width());
            EnderFrameBuiltInConfig.CURRENT.pageZoom = true;
            int on = shown(off);
            say(on == big, "入れ直すと、覚えた大きさ（%d 画素）", on);

            doing(() -> OsInput.key(InputConstants.KEY_0, InputConstants.PRESS, 2));
            doing(() -> OsInput.key(InputConstants.KEY_0, InputConstants.RELEASE, 2));
            int back = shown(again);
            say(back == whole, "Ctrl+0 で元の大きさ（%d 画素）", back);

            doing(() -> MC.setScreen(new Fixed()));
            int fixed = shown(0);
            wheel(-1);
            wheel(-1);
            int small = shown(fixed);
            say(Math.abs(small - fixed * 0.8) <= 1, "大きさの決まったページは、全体が縮む（%d → %d 画素）", fixed, small);
            shot("zoom-1-fixed");
            doing(() -> OsInput.key(InputConstants.KEY_0, InputConstants.PRESS, 2));
            say(shown(small) == fixed, "Ctrl+0 で元へ");

            fromServer("許していない", Ui.html(HTML), whole, whole);
            fromServer("許した", Ui.html(HTML).allowZoom(), whole, big);
        } finally {
            EnderFrameBuiltInConfig.CURRENT.pageZoom = true;
            doing(() -> MC.setScreen(null));
        }
    }

    /** サーバーが開いた画面: 作り手の許しが、クライアントまで届く。 */
    private static void fromServer(String what, Ui ui, int before, int after) {
        doing(() -> MC.setScreen(null));
        AtomicReference<String> opened = new AtomicReference<>();
        PagesCheck.server(player -> opened.set(EnderFrameAPI.get().open(player, ui).instanceId()));
        String id = opened.get();
        until(() -> on(() -> MC.screen instanceof EnderScreen shown && id.equals(shown.getWebSessionId())), 5000);
        int first = shown(0);
        wheel(id, 1);
        wheel(id, 1);
        int then = after == before ? still() : shown(first);
        say(first == before && then == after, "サーバーの画面: %sページは、Ctrl とホイールで %d → %d 画素", what, first, then);
    }

    /** 変わらないことを見る: 少し待ってからの幅。 */
    private static int still() {
        frames(20);
        return width();
    }

    private static void wheel(int notches) { wheel(ID, notches); }

    /** ページ {@code session} の画面の真ん中で、Ctrl を押したまま 1 目盛り回す。 */
    static void wheel(String session, int notches) {
        doing(() -> {
            OsInput.move(MC.screen.width / 2.0, MC.screen.height / 2.0);
            SessionInput input = ClientWebManager.getSession(session).input();
            Object real = Inside.get(SessionInput.class, "modifiers", input);
            Inside.set(SessionInput.class, "modifiers", input, (IntSupplier) () -> KeyMods.CONTROL);
            OsInput.wheel(notches);
            Inside.set(SessionInput.class, "modifiers", input, real);
        });
        frames(3);
    }

    /** 四角の幅（画素）。{@code before} から変わって、2 回続けて同じになるまで待つ。 */
    private static int shown(int before) {
        int[] last = {-1};
        until(() -> {
            int now = width(), was = last[0];
            last[0] = now;
            return now > 0 && now == was && now != before;
        }, 4000);
        return last[0];
    }

    private static int width() {
        WindowShot window = WindowShot.take();
        int most = 0;
        for (int y = 0; y < window.height(); y += 8) {
            int count = 0;
            for (int x = 0; x < window.width(); x++) if (window.at(x, y) == BLUE) count++;
            most = Math.max(most, count);
        }
        return most;
    }
}
