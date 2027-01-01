package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.network.HudOptionsS2CPacket;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** サーバーが HUD に出したページの出し方（EF14-3）が、ページの後に、本物の接続へ出る。 */
@GameTestHolder("enderframelib")
@PrefixGameTestTemplate(false)
public final class HudOptionsGameTest {
    private HudOptionsGameTest() {}

    @GameTest(template = "empty_floor", batch = "hud_options")
    public static void theOptionsFollowThePage(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper);
        try {
            check(helper, player);
        } finally { // 落ちても、同じ名前の人をほかの試験に残さない
            PageMenuGameTest.disconnect(player);
        }
        helper.succeed();
    }

    private static void check(GameTestHelper helper, ServerPlayer player) {
        EnderFrameAPI api = EnderFrameAPI.get();
        String hud = UiIds.personal("custom_hud", player), notice = UiIds.personal("custom_notice", player);
        List<String> expected = new ArrayList<>();

        UIState plain = api.hud(player, Ui.html("<p>1</p>"));
        expected.add("page " + hud);
        UIState first = api.hud(player, Ui.html("<p>2</p>"), HudOptions.notice(4));
        expected.add("page " + notice);
        expected.add("options " + notice + " true 4.0");
        helper.assertTrue(plain != null && first != null && !plain.isClosed(), "the notice replaced the overlay of the player");
        // 次の通知は、ページの種類が違っても、前の通知に替わる
        helper.assertTrue(api.hud(player, Ui.datapack("enderframelib:hud_test"), HudOptions.notice(2.5)) != null, "a notice of a datapack was not shown");
        expected.add("page " + notice);
        expected.add("options " + notice + " true 2.5");
        api.hud(player, Ui.html("<p>3</p>").session("hudtest:front"), HudOptions.front());
        expected.add("page hudtest:front");
        expected.add("options hudtest:front true 0.0");
        var source = player.createCommandSourceStack().withPermission(2);
        for (String end : new String[] {"", " 9"}) {
            source.getServer().getCommands().performPrefixedCommand(source, "ef hud notice @s enderframelib:hud_test" + end);
            expected.add("page " + notice);
            expected.add("options " + notice + " true " + (end.isEmpty() ? "5.0" : "9.0"));
        }
        List<String> sent = new ArrayList<>();
        for (Object packet : PageMenuGameTest.sent(player)) {
            if (packet instanceof OpenUiS2CPacket open) sent.add("page " + open.instanceId());
            if (packet instanceof HudOptionsS2CPacket(String id, HudOptions options)) sent.add("options " + id + " " + options.inFront() + " " + options.seconds());
        }
        helper.assertTrue(sent.equals(expected), "sent " + sent + " instead of " + expected);
        for (String id : List.of(hud, notice, "hudtest:front")) if (api.findState(id) != null) api.findState(id).close();
    }
}
