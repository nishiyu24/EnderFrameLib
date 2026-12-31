package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.devtools.game.Worlds;
import com.nishiyu.enderframelib.devtools.client.desktop.LinuxDesktopScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;

/**
 * EnderFrameLib の無いサーバーにつなぐ実機の確認（{@code -Dcompat.check=join}。EF10-1）: 入れて、クライアントだけの画面と HUD が動き、サーバーへ
 * 送る物のあるページでも切断されない。KubeJS があれば、クライアントのスクリプトのページも見る（EF12-4）。起動は {@code scripts/join-check.py}。
 */
final class JoinCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    /** ワールドの {@code 0 -58 0} に、起動したスクリプトが置いたもの。 */
    private static final BlockPos MARK = new BlockPos(0, -58, 0);
    private static final String HUD = "<p id='hud'>{{@player_name}}</p><p id='kills' data-channel='mymod:stats' data-bind='kills'>none</p>";
    private static final String PAGE = "<body style='background:#204060;color:white'><p id='n'>0</p><button id='here' style='width:200px;height:40px'>here</button>"
            + "<button id='server' onclick='server:buy' style='width:200px;height:40px'>server</button></body>";

    private JoinCheck() {}

    static void run() {
        if (Boolean.getBoolean("compat.tools")) withTools();
        else withoutTheMod();
        doing(Worlds::leave);
        say(until(() -> on(() -> MC.level == null), 10_000), "抜けられる");
    }

    /** DevTools も入れたクライアントで、本体だけのサーバーへ（EF13-11）。サーバーのページは、起動したスクリプトが開く。 */
    private static void withTools() {
        DuoCheck.join();
        say(connected(), "入れる");
        say(on(() -> EnderFrameClientAPI.get().isInstalledOnServer()), "サーバーに EnderFrameLib があると分かる");
        say(until(() -> on(() -> MC.screen instanceof UiScreen) && "join".equals(OnPage.text("#n")), 30_000), "サーバーのページが開く");
        doing(() -> MC.screen.onClose());
        ask("ef dev desktop");
        say(until(() -> on(() -> MC.screen instanceof LinuxDesktopScreen), 10_000), "/ef dev desktop が、自分のゲームで開く");
        sleep(2000);
        shot("join-desktop");
        doing(() -> MC.setScreen(null));
        ask("ef dev devkit");
        Path kit = MC.gameDirectory.toPath().resolve("enderframe_devkit");
        say(until(() -> Files.isRegularFile(kit.resolve("preview-playground.html")), 10_000), "/ef dev devkit が、書き出す（%s）", kit);
        ask("ef dev profile start");
        sleep(1000);
        ask("ef dev profile stop");
        sleep(200);
        say(connected(), "切断されない");
    }

    private static void ask(String line) { doing(() -> MC.player.connection.sendCommand(line)); }

    private static void withoutTheMod() {
        DuoCheck.join();
        say(connected(), "入れる");
        say(until(() -> on(() -> MC.level.getBlockState(MARK).is(Blocks.DIAMOND_BLOCK)), 20_000), "ワールドのブロックが、置いたとおりに見える（%s）", on(() -> MC.level.getBlockState(MARK).toString()));
        say(!on(() -> EnderFrameClientAPI.get().isInstalledOnServer()), "サーバーに EnderFrameLib が無いと分かる");

        ClientSession hud = on(() -> EnderFrameClientAPI.get().hud(Ui.html(HUD).session("join_hud")));
        ClientSession boards = on(() -> EnderFrameClientAPI.get().hud(Ui.html(TrackersCheck.PAGE).session("join_boards"))); // エンティティの値を頼むページ
        String me = on(() -> MC.getUser().getName());
        say(until(() -> me.equals(ReloadCheck.text("join_hud", "hud")), 10_000), "HUD が出て、手元の値が入る（%s）", ReloadCheck.text("join_hud", "hud"));

        ClientSession page = on(() -> EnderFrameClientAPI.get().open(Ui.html(PAGE).session("join_page")));
        say(until(() -> on(() -> MC.screen instanceof UiScreen) && "0".equals(OnPage.text("#n")), 10_000), "画面が開く（%s）", OnPage.text("#n"));
        page.post(() -> page.document().getElementById("here").addEventListener("click", e -> page.document().getElementById("n").setTextContent("1")));
        sleep(300);
        OnPage.click(OnPage.at("#here"));
        say(until(() -> "1".equals(OnPage.text("#n")), 5000), "手元の受け手が動く（%s）", OnPage.text("#n"));
        OnPage.click(OnPage.at("#server")); // 送る先が無い動作
        shot("join-page");
        sleep(3000);
        say(connected() && on(() -> MC.screen instanceof UiScreen), "サーバーへ送る物のあるページでも、切断されない（画面 %s）", on(() -> String.valueOf(MC.screen)));
        doing(page::close);
        if (ModList.get().isLoaded("kubejs")) KubeCheck.local();
        doing(boards::close);
        doing(hud::close);
    }

    private static boolean connected() { return on(() -> MC.getConnection() != null && MC.getConnection().getConnection().isConnected() && MC.level != null); }
}
