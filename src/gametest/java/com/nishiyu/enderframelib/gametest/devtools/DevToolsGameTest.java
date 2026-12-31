package com.nishiyu.enderframelib.gametest.devtools;

import static com.nishiyu.enderframelib.gametest.CommandMistakeGameTest.fails;
import static com.nishiyu.enderframelib.gametest.CommandMistakeGameTest.run;

import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.display.DisplayRodMenu;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.UiRequests;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * DevTools のブロック・アイテム・制御棒と {@code /ef dev}（EF13-11）。NeoForge は、DevTools の無い起動でもこの型を読む。DevTools の型を値として渡すと
 * 読むだけで落ちるので（継承を確かめるために、その型を探す）、ブロックとアイテムは登録の名前で見て、使うのは static の口だけにする。
 */
@GameTestHolder(DevTools.MODID)
@PrefixGameTestTemplate(false)
public class DevToolsGameTest {
    private static final String PAGE = "enderframelib:animation_test", SAMPLE = "enderframelib_devtools:showcase";

    @GameTest(template = "empty_floor", batch = "dev_place", timeoutTicks = 100)
    public static void placingAScreenShowsThePageOrChangesNothing(GameTestHelper helper) {
        List<String> bad = new ArrayList<>();
        BlockPos at = helper.absolutePos(new BlockPos(2, 1, 1)), beside = at.west();
        String pos = at.getX() + " " + at.getY() + " " + at.getZ(), conflict = "already used by another kind of UI";

        BlockState before = helper.getLevel().getBlockState(at), besideBefore = helper.getLevel().getBlockState(beside);
        fails(helper, bad, "ef dev place " + pos + " north 2 1 mymod:nothing", "Datapack UI not found");
        fails(helper, bad, "ef dev place " + pos + " up 2 1", "Invalid facing 'up'");
        UIStateManager.getOrCreateState("mymod:panel", "taken");
        fails(helper, bad, "ef dev place " + pos + " north 2 1 " + PAGE + " 96 64 taken", conflict);
        if (helper.getLevel().getBlockState(at) != before || helper.getLevel().getBlockState(beside) != besideBefore) bad.add("できないと言いながら、ブロックを置いた");

        String said = run(helper, "ef dev place " + pos + " north 2 1 " + PAGE + " 96 64 dev_board");
        if (!said.startsWith("成功") || !said.contains(PAGE)) bad.add("place → " + said);
        if (!"enderframelib_devtools:display_block".equals(BuiltInRegistries.BLOCK.getKey(helper.getLevel().getBlockState(at).getBlock()).toString())) bad.add("置いたブロック: " + helper.getLevel().getBlockState(at));
        EnderScreenBlockEntity screen = (EnderScreenBlockEntity) helper.getLevel().getBlockEntity(at);
        if (screen.getScreenWidth() != 2 || !"dev_board".equals(screen.getSessionId()) || !UIStateManager.pageIds().contains("dev_board")) bad.add("置いた画面にページが無い: " + screen.getSessionId());
        run(helper, "ef screen template " + pos + " mymod:panel");
        run(helper, "ef dev place " + pos + " north 1 1");
        if (screen.getTemplateId() != null || !SAMPLE.equals(screen.getDatapackUiId())) bad.add("置き直した画面: " + screen.getTemplateId() + " " + screen.getDatapackUiId());

        run(helper, "ef screen clear " + pos + " true");
        run(helper, "fill " + pos + " " + beside.getX() + " " + beside.getY() + " " + beside.getZ() + " air");
        run(helper, "ef state clear taken");
        finish(helper, bad);
    }

    @GameTest(template = "empty_floor", batch = "dev_item", timeoutTicks = 100)
    public static void aGivenItemCarriesThePage(GameTestHelper helper) {
        List<String> bad = new ArrayList<>();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        String name = player.getGameProfile().getName();
        UIStateManager.getOrCreateState("mymod:panel", "taken");
        fails(helper, bad, "ef dev item " + name + " " + PAGE + " 96 64 taken", "already used by another kind of UI");
        if (player.getInventory().contains(stack -> !stack.isEmpty())) bad.add("できないのに渡した");

        String said = run(helper, "ef dev item " + name + " " + PAGE + " 96 64 dev_item");
        ItemStack given = player.getInventory().getItem(0);
        if (!said.startsWith("成功") || !"enderframelib_devtools:blank_item".equals(BuiltInRegistries.ITEM.getKey(given.getItem()).toString())) bad.add("item → " + said + " / " + given);
        else {
            CompoundTag tag = given.get(DataComponents.CUSTOM_DATA).copyTag();
            if (!"dev_item".equals(tag.getString("SessionId"))) bad.add("渡したアイテムのページ: " + tag);
        }
        if (!UIStateManager.pageIds().contains("dev_item")) bad.add("渡したアイテムのページが無い");

        run(helper, "ef state clear taken");
        leave(player);
        finish(helper, bad);
    }

    /**
     * 制御棒のメニューの「自分」: 選んだサイトを自分の HUD に出し、HUD を消し、自分の画面として開く。ボタンの操作はクライアントからの
     * イベントと同じ口（{@link UiRequests#act}。ページが宣言したアクションかも確かめる）で渡す。
     */
    @GameTest(template = "empty_floor", batch = "dev_rod", timeoutTicks = 100)
    public static void rodShowsASiteToYourself(GameTestHelper helper) {
        List<String> bad = new ArrayList<>();
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        String rod = "efrod_" + player.getUUID().toString().replace("-", ""); // DisplayRodMenu のプレイヤーごとのメニュー
        String screenId = UiIds.personal("dp_ui_enderframelib_devtools_showcase", player); // ID を書かずに開いたページは、その人だけのもの
        EnderFrameAPI api = EnderFrameAPI.get();

        DisplayRodMenu.openForAir(player);
        if (api.findState(rod) == null) bad.add("制御棒のメニューが開いていない");
        press(player, rod, "server:tab:self", "server:self:hud", "server:pick:" + SAMPLE);
        if (api.findState(UiIds.personal("custom_hud", player)) == null) bad.add("「自分」の HUD にサイトが出ていない");

        DisplayRodMenu.openForAir(player); // サイトを選ぶとメニューは閉じる
        press(player, rod, "server:tab:self", "server:clear");
        if (api.findState(rod) == null) bad.add("HUD を消した後もメニューは開いたまま（知らせを出す）");
        press(player, rod, "server:self:screen", "server:pick:" + SAMPLE);
        if (api.findState(screenId) == null) bad.add("「自分」の画面でサイトが開いていない");

        leave(player);
        finish(helper, bad);
    }

    private static void press(ServerPlayer player, String page, String... actions) {
        for (String action : actions) UiRequests.act(player, UiActionC2SPacket.of(page, action, "button", "onclick", ""));
    }

    private static void leave(ServerPlayer player) {
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));
    }

    private static void finish(GameTestHelper helper, List<String> bad) {
        run(helper, "ef session clear_all");
        if (!EnderFrameServerState.isEmpty()) bad.add("残った: " + EnderFrameServerState.describeState());
        helper.assertTrue(bad.isEmpty(), bad.size() + " 件: " + String.join(" ／ ", bad));
        helper.succeed();
    }
}
