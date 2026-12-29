package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.RegistrationScope;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.WebActionReceiver;
import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.content.DisplayBlockEntity;
import com.nishiyu.enderframelib.content.EnderFrameContent;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.UiActionC2SPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.UiRequests;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** 置いた HTML の画面を、近くの人だけが見て操作でき、操作がその画面のブロックエンティティへ届くこと（EF2-7）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class ScreenReachGameTest {

    private static final String PAGE = "<p>Diamonds: <span id='count'>%d</span></p><button id='go' onclick='server:collect'>Collect</button>";

    /** 導入の文書（{@code docs/getting-started.html}）の例のとおりに操作を受ける画面。 */
    private static final class Panel extends DisplayBlockEntity implements WebActionReceiver {
        private int diamonds;

        private Panel(BlockPos pos, BlockState state) {
            super(pos, state);
        }

        @Override
        protected void onScreenFormed(int width, int height) {
            EnderFrameAPI.get().stateOf(Ui.html(PAGE.formatted(diamonds)).session(getSessionId()).size(100, 100));
        }

        @Override
        public void onWebServerAction(ServerPlayer player, String action, String value, CompoundTag payload) {
            if (action.equals("collect")) {
                EnderFrameAPI.get().findState(getSessionId()).loadHtml(PAGE.formatted(++diamonds));
            }
        }
    }

    @GameTest(template = "empty_floor", batch = "screen_reach_near", timeoutTicks = 100)
    public static void anActionReachesTheBlockEntityOfTheScreen(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Panel panel = screen(helper.getLevel(), pos, 1);
        UIStateImpl session = load(panel.getSessionId());
        ServerPlayer player = playerAt(helper, Vec3.atCenterOf(pos).add(0, 0, 3));

        AtomicReference<String> page = watch(session);
        UiRequests.request(player, panel.getSessionId());
        helper.assertTrue(session.isViewer(player), "a player in front of the screen cannot view it");
        click(player, panel.getSessionId());
        helper.assertTrue(panel.diamonds == 1, "the action did not reach the block entity");
        session.flush();
        helper.assertTrue(PAGE.formatted(1).equals(page.get()), "the page was not updated: " + page.get());

        finish(helper, panel, player);
    }

    /** 誰も見ないまま時間が過ぎても、サーバーを起動し直しても、近づけばブロックの作った頁が出る（EF2-8）。 */
    @GameTest(template = "empty_floor", batch = "screen_left_alone", timeoutTicks = 100)
    public static void aScreenLeftAloneStillShowsItsPage(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Panel panel = screen(helper.getLevel(), pos, 1);
        String id = panel.getSessionId();
        ServerPlayer player = playerAt(helper, Vec3.atCenterOf(pos).add(0, 0, 3));
        UIStateManager.evictIdlePages(System.currentTimeMillis() + 11 * 60 * 1000L);
        UiRequests.request(player, id);
        helper.assertTrue(UIStateManager.findState(id) != null, "the page of a placed screen was thrown away");

        panel.diamonds = 7;
        UIStateManager.close(id); // 起動し直した後と同じ
        EnderFrameServerState.onChunkSent(player, helper.getLevel().getChunkAt(pos));
        UIStateImpl session = UIStateManager.find(id);
        helper.assertTrue(session != null, "the page did not come back with the chunk");
        AtomicReference<String> page = watch(session);
        UiRequests.request(player, id);
        helper.assertTrue(session.isViewer(player), "a player in front of the screen cannot view the page that came back");
        helper.assertTrue(PAGE.formatted(7).equals(page.get()), "the page is out of date: " + page.get());
        finish(helper, panel, player);
    }

    @GameTest(template = "empty_floor", batch = "screen_reach_far", timeoutTicks = 100)
    public static void aScreenIsClosedToThoseWhoAreNotThere(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Panel panel = screen(helper.getLevel(), pos, 1);
        UIStateImpl session = load(panel.getSessionId());
        Vec3 near = Vec3.atCenterOf(pos);
        ServerPlayer player = playerAt(helper, near.add(200, 0, 0));

        UiRequests.request(player, panel.getSessionId());
        click(player, panel.getSessionId());
        helper.assertTrue(!session.isViewer(player) && panel.diamonds == 0, "a player 200 blocks away used the screen");

        player.setPos(near.add(40, 0, 0)); // 見える距離だが、手は届かない
        click(player, panel.getSessionId());
        helper.assertTrue(!session.isViewer(player) && panel.diamonds == 0, "a player 40 blocks away clicked the screen");
        UiRequests.request(player, panel.getSessionId());
        helper.assertTrue(session.isViewer(player), "a player 40 blocks away cannot view the screen");
        session.removeViewer(player);

        player.setPos(near);
        player.setServerLevel(nether);
        UiRequests.request(player, panel.getSessionId());
        click(player, panel.getSessionId());
        helper.assertTrue(!session.isViewer(player) && panel.diamonds == 0, "a player in another dimension used the screen");
        player.setServerLevel(helper.getLevel());

        finish(helper, panel, player);
    }

    /** 操作を受ける距離は、運営が決める（EF6-3）。 */
    @GameTest(template = "empty_floor", batch = "screen_reach_setting", timeoutTicks = 100)
    public static void theReachFollowsTheFile(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Panel panel = screen(helper.getLevel(), pos, 1);
        load(panel.getSessionId());
        ServerPlayer player = playerAt(helper, Vec3.atCenterOf(pos).add(0, 0, 20));
        ServerSettingsGameTest.with(Map.of("input.reach", 12), () -> click(player, panel.getSessionId()));
        helper.assertTrue(panel.diamonds == 0, "a player 20 blocks away clicked the screen with a reach of 12");
        ServerSettingsGameTest.with(Map.of("input.reach", 32), () -> click(player, panel.getSessionId()));
        helper.assertTrue(panel.diamonds == 1, "a player 20 blocks away could not click the screen with a reach of 32");
        finish(helper, panel, player);
    }

    @GameTest(template = "empty_floor", batch = "screen_reach_large", timeoutTicks = 100)
    public static void theFarCornerOfALargeScreenIsInReach(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(BlockPos.ZERO).above(20);
        int size = EnderScreenBlockEntity.MAX_SIZE;
        Panel panel = screen(helper.getLevel(), pos, size);
        helper.assertTrue(panel.getScreenWidth() == size && panel.getScreenHeight() == size, "the screen was not formed");
        load(panel.getSessionId());
        Vec3 corner = Vec3.atCenterOf(pos.relative(Direction.EAST, size - 1).above(size - 1));
        ServerPlayer player = playerAt(helper, corner.add(0, 0, 3)); // 左下のブロックから 21 ブロック

        // テンプレートの画面（状態の持ち主）も同じ端で届く
        AtomicInteger toggles = new AtomicInteger();
        UIState state = EnderFrameAPI.get().stateOf(panel, "enderframelib:reach_test");
        state.onAction("toggle", (p, payload) -> toggles.incrementAndGet());
        state.addViewer(player);
        act(player, state.instanceId(), "toggle");
        helper.assertTrue(toggles.get() == 1, "the far corner of a 16x16 template screen is out of reach");
        player.setPos(corner.add(20, 0, 0));
        act(player, state.instanceId(), "toggle");
        helper.assertTrue(toggles.get() == 1, "an action 20 blocks beside the template screen was accepted");
        state.close();

        click(player, panel.getSessionId());
        helper.assertTrue(panel.diamonds == 0, "an action 20 blocks beside the screen was accepted");
        player.setPos(corner.add(0, 0, 3));
        click(player, panel.getSessionId());
        helper.assertTrue(panel.diamonds == 1, "the far corner of a 16x16 screen is out of reach");

        finish(helper, panel, player);
    }

    /** 遠くからでも、大きい画面や望遠鏡で覗いた画面は見えるので、画面のあるチャンクを送ってある人には頁を渡す。操作は受けない（EF5-5）。 */
    @GameTest(template = "empty_floor", batch = "screen_reach_board", timeoutTicks = 100)
    public static void aScreenIsReadFromWhereverItsChunkIsSent(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Panel board = screen(helper.getLevel(), pos, 2);
        UIStateImpl session = load(board.getSessionId());
        ServerPlayer player = playerAt(helper, Vec3.atCenterOf(pos).add(0, 0, 200));

        UiRequests.request(player, board.getSessionId());
        helper.assertTrue(!session.isViewer(player), "a player who was not sent the chunk got the page");
        player.setChunkTrackingView(ChunkTrackingView.of(player.chunkPosition(), 32));
        UiRequests.request(player, board.getSessionId());
        helper.assertTrue(session.isViewer(player), "a player 200 blocks away, who was sent the chunk, cannot view the screen");
        click(player, board.getSessionId());
        helper.assertTrue(board.diamonds == 0, "a player 200 blocks away clicked the screen");
        session.removeViewer(player);
        player.setServerLevel(helper.getLevel().getServer().getLevel(Level.NETHER)); // 同じ座標のチャンクを送ってある
        UiRequests.request(player, board.getSessionId());
        helper.assertTrue(!session.isViewer(player), "a player in another dimension got the page");
        player.setServerLevel(helper.getLevel());
        player.setChunkTrackingView(ChunkTrackingView.EMPTY);
        finish(helper, board, player);
    }

    @GameTest(template = "empty_floor", batch = "screen_reach_opened", timeoutTicks = 100)
    public static void aSessionTheServerOpenedIsUsableFromAnywhere(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Panel panel = screen(helper.getLevel(), pos, 1);
        panel.setCustomSessionId("reach_shared");
        ServerPlayer player = playerAt(helper, Vec3.atCenterOf(pos).add(200, 0, 0));

        // 同じセッションを、サーバーが遠くのプレイヤーの画面としても開く
        AtomicReference<String> name = new AtomicReference<>();
        EnderFrameAPI.get().open(player, Ui.html("<input id='name' onchange='server:rename'>" + PAGE.formatted(0)).session("reach_shared"))
                .onAction("rename", (p, payload) -> name.set(payload.getString("Value")));
        UIStateImpl session = UIStateManager.find("reach_shared");
        helper.assertTrue(session.isViewer(player), "the player the server opened it for cannot view it");
        UiRequests.act(player, UiActionC2SPacket.of("reach_shared", "server:rename", "name", "onchange", "Alex"));
        helper.assertTrue("Alex".equals(name.get()), "the input was refused");
        click(player, "reach_shared");
        helper.assertTrue(panel.diamonds == 0, "a far player reached the block entity");

        finish(helper, panel, player);
    }

    /** 提供元の {@code allowsPlayer} が断る人は、画面の目の前にいても見られず、操作はブロックへ届かない（EF1-11）。 */
    @GameTest(template = "empty_floor", batch = "screen_reach_refused", timeoutTicks = 100)
    public static void aProviderCanRefuseAPlayerInFrontOfTheScreen(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Panel panel = screen(helper.getLevel(), pos, 1);
        String id = panel.getSessionId();
        UIStateImpl session = load(id);
        ServerPlayer player = playerAt(helper, Vec3.atCenterOf(pos).add(0, 0, 3));
        boolean[] allowed = {false};
        UiProvider provider = new UiProvider() {
            @Override
            public boolean matches(String uiId) {
                return uiId.equals(id);
            }

            @Override
            public boolean allowsPlayer(ServerPlayer p, String sessionId) {
                return allowed[0];
            }
        };
        EnderFrameAPI.get().registerProvider(provider, RegistrationScope.SERVER);
        try {
            UiRequests.request(player, id);
            click(player, id);
            helper.assertTrue(!session.isViewer(player) && panel.diamonds == 0, "a player the provider refuses used the screen");
            allowed[0] = true;
            click(player, id);
            helper.assertTrue(session.isViewer(player) && panel.diamonds == 1, "a player the provider allows cannot use the screen");
        } finally {
            EnderFrameAPI.get().unregisterProvider(provider);
        }

        finish(helper, panel, player);
    }

    /** テンプレートを替えると、近くの人は新しいテンプレートを見る。前の値は引き継がない（EF2-17）。 */
    @GameTest(template = "empty_floor", batch = "screen_template_change", timeoutTicks = 100)
    public static void changingTheTemplateShowsTheNewOne(GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        Panel panel = screen(helper.getLevel(), pos, 1);
        String id = Ui.Template.blockInstanceId(panel);
        ServerPlayer player = playerAt(helper, Vec3.atCenterOf(pos).add(0, 0, 3));
        // 仮のプレイヤーは移動もチャンクの受け取りも知らせないので、代わりに知らせて、チャンクの追跡を始めさせる
        helper.getLevel().getChunkSource().move(player);
        helper.onEachTick(() -> player.connection.chunkSender.onChunkBatchReceivedByClient(64f));
        helper.runAfterDelay(20, () -> {
            panel.setCustomTemplateId("enderframelib:one");
            UIState one = UIStateManager.findState(id);
            helper.assertTrue(one != null && one.viewers().contains(player), "a player nearby does not see the first template");
            one.set("mode", "old");

            panel.setCustomTemplateId("enderframelib:two");
            UIState two = UIStateManager.findState(id);
            helper.assertTrue(two != null && two.templateId().equals("enderframelib:two"), "the screen still has the old template");
            helper.assertTrue(two.viewers().contains(player), "a player nearby does not see the new template");
            helper.assertTrue(two.get("mode") == null, "the new template got a value of the old one");

            two.set("mode", "new");
            try { // 映している画面の状態を、別のテンプレートの頼みで捨てない
                EnderFrameAPI.get().stateOf(panel, "enderframelib:one");
                helper.fail("a state for another template was given");
            } catch (IllegalStateException expected) {
                helper.assertTrue("new".equals(two.get("mode")), "the values of the shown screen were lost");
            }

            panel.setCustomTemplateId(null);
            helper.assertTrue(UIStateManager.findState(id) == null, "the state is left after the template was removed");
            finish(helper, panel, player);
        });
    }

    /** {@code pos} を左下にした {@code size}×{@code size} の南向きの画面。左下（master）が {@link Panel}。 */
    private static Panel screen(ServerLevel level, BlockPos pos, int size) {
        for (int x = 0; x < size; x++) {
            for (int y = 0; y < size; y++) {
                BlockPos at = pos.relative(Direction.EAST, x).above(y);
                level.setBlockAndUpdate(at, EnderFrameContent.DISPLAY_BLOCK.defaultBlockState());
                if (x == 0 && y == 0) level.setBlockEntity(new Panel(at, level.getBlockState(at)));
                ((EnderScreenBlockEntity) level.getBlockEntity(at)).setFacing(Direction.SOUTH);
            }
        }
        EnderScreenBlockEntity.draw(level, pos);
        return (Panel) level.getBlockEntity(pos);
    }

    private static UIStateImpl load(String sessionId) {
        UIStateImpl session = UIStateManager.getOrCreatePage(sessionId);
        session.loadHtml(PAGE.formatted(0));
        return session;
    }

    /** {@code session} がこれから送る頁の、最後の本文。 */
    private static AtomicReference<String> watch(UIStateImpl session) {
        AtomicReference<String> html = new AtomicReference<>();
        session.setPacketSender((player, packet) -> {
            if (packet instanceof OpenUiS2CPacket open) html.set(open.page().html());
        });
        return html;
    }

    @SuppressWarnings({"deprecation", "removal"}) // 1.21.1 時点でこれしかない
    private static ServerPlayer playerAt(GameTestHelper helper, Vec3 at) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(at);
        return player;
    }

    private static void click(ServerPlayer player, String sessionId) {
        act(player, sessionId, "server:collect");
    }

    private static void act(ServerPlayer player, String sessionId, String action) {
        UiRequests.act(player, UiActionC2SPacket.of(sessionId, action, "go", "onclick", ""));
    }

    private static void finish(GameTestHelper helper, Panel panel, ServerPlayer player) {
        BlockPos pos = panel.getBlockPos();
        int w = panel.getScreenWidth();
        int h = panel.getScreenHeight();
        panel.clearScreen();
        for (int x = 0; x < w; x++) {
            for (int y = 0; y < h; y++) helper.getLevel().removeBlock(pos.relative(Direction.EAST, x).above(y), false);
        }
        EnderFrameServerState.onPlayerLogout(player);
        player.connection.disconnect(Component.literal("gametest done"));
        helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        helper.succeed();
    }
}
