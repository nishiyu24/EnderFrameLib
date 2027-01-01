package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.menu.PageContainerMenu;
import com.nishiyu.enderframelib.network.EntitiesAround;
import com.nishiyu.enderframelib.network.EntityValuesS2CPacket;
import com.nishiyu.enderframelib.network.TrackedKind;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.EntityValues;
import com.nishiyu.enderframelib.server.EntityWatch;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** ほかの MOD の上書きや条件が例外を投げても、サーバーが動き続け、ほかの画面と値が届くこと（EF1-18）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class FailingModGameTest {
    private static final Ui.Html PAGE = Ui.html("<p>a page</p>");
    private static final String TEMPLATE = "enderframelib:failing_mod";

    /** 画面のブロックの、失敗する所。 */
    private enum Fails { NOWHERE, FORMED, STATE, TEMPLATE_ID }

    private static final class Panel extends TestScreens.Screen {
        private Fails fails = Fails.NOWHERE;
        private int pressed;

        private Panel(BlockPos pos, BlockState state) { super(pos, state); }

        private void failAt(Fails here) {
            if (fails == here) throw new IllegalStateException("a mod failed: " + here);
        }

        @Override
        public String getTemplateId() {
            failAt(Fails.TEMPLATE_ID);
            return super.getTemplateId();
        }

        @Override
        protected void onScreenFormed(int width, int height) {
            failAt(Fails.FORMED);
            if (getTemplateId() == null) EnderFrameAPI.get().stateOf(PAGE.session(getSessionId()));
        }

        @Override
        protected void onScreenState(UIState state) {
            state.onAction("go", (player, payload) -> pressed++);
            failAt(Fails.STATE);
            state.setAccessValidator(player -> true);
        }
    }

    /** 画面のブロックの失敗で、チャンクを送る途中で止まらない。失敗した画面のほかは映る。 */
    @GameTest(template = "empty_floor", batch = "failing_screens", timeoutTicks = 100)
    public static void aScreenThatFailsDoesNotStopTheOthers(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 2, 1));
        // 1 つおきに縦に並べるので、つながらない 1×1 の画面になり、同じチャンクに入る
        Panel unformed = panel(level, base), stateless = panel(level, base.above(2)), nameless = panel(level, base.above(4)),
                page = panel(level, base.above(6)), template = panel(level, base.above(8));
        List<Panel> all = List.of(unformed, stateless, nameless, page, template);
        for (Panel panel : all) EnderScreenBlockEntity.draw(level, panel.getBlockPos());
        for (Panel panel : List.of(stateless, nameless, template)) panel.setCustomTemplateId(TEMPLATE);
        for (Panel panel : all) UIStateManager.close(panel.getSessionId()); // サーバーを起動し直した後と同じ
        unformed.fails = Fails.FORMED;
        stateless.fails = Fails.STATE;
        nameless.fails = Fails.TEMPLATE_ID;

        ServerPlayer player = PageMenuGameTest.player(helper);
        for (int i = 0; i < 2; i++) EnderFrameServerState.onChunkSent(player, level.getChunkAt(base));
        helper.assertTrue(UIStateManager.find(page.getSessionId()) != null, "the page of the good screen was not made");
        UIStateImpl good = UIStateManager.find(template.getSessionId()), broken = UIStateManager.find(stateless.getSessionId());
        helper.assertTrue(good != null && good.isViewer(player), "the good screen is not shown");
        helper.assertTrue(UIStateManager.find(unformed.getSessionId()) == null, "a page was made without onScreenFormed");

        // 受け手を全部は足せなかった画面: 映るが、誰が使ってよいかを決める前かもしれないので、操作は受けない
        helper.assertTrue(broken != null && broken.isViewer(player), "the screen without its handlers is not shown");
        helper.assertTrue(broken.problems().list().size() == 1, "the developer is not told: " + broken.problems().list());
        for (Panel panel : List.of(stateless, template)) {
            player.setPos(Vec3.atCenterOf(panel.getBlockPos()).add(0, 0, 2));
            ScreenReachGameTest.act(player, panel.getSessionId(), "go");
        }
        helper.assertTrue(template.pressed == 1, "the good screen takes no actions");
        helper.assertTrue(stateless.pressed == 0, "a screen that was not set up to the end took an action");

        EnderFrameServerState.onChunkUnwatched(player, level, level.getChunkAt(base).getPos());
        helper.assertTrue(!good.isViewer(player) && !broken.isViewer(player), "the player left, but still sees the screens");

        nameless.fails = Fails.NOWHERE;
        for (Panel panel : all) remove(panel);
        finish(helper, player);
    }

    /** {@code onScreenFormed} の失敗で、画面を作るブロックの一部だけが画面になることが無い。 */
    @GameTest(template = "empty_floor", batch = "failing_screens", timeoutTicks = 100)
    public static void aScreenWhoseHookFailsIsStillWhole(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos left = helper.absolutePos(new BlockPos(1, 2, 1)), right = left.east();
        Panel first = panel(level, left), second = panel(level, right);
        first.fails = Fails.FORMED;
        EnderScreenBlockEntity.draw(level, left);
        for (Panel panel : List.of(first, second)) {
            helper.assertTrue(panel.isActive() && panel.getScreenWidth() == 2 && left.equals(panel.getScreenMasterPos()), "a part of the screen was left out: " + panel.getBlockPos());
        }
        for (Panel panel : List.of(first, second)) remove(panel);
        helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        helper.succeed();
    }

    /** 保存で例外を投げるエンティティとブロックの値は「無い」。ほかの値は届き、同じ tick に何度も試さない。 */
    @GameTest(template = "empty_floor", batch = "failing_values", timeoutTicks = 100)
    public static void valuesThatCannotBeSavedAreLeftOut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        boolean[] fails = {false};
        AtomicInteger tried = new AtomicInteger();
        Sheep broken = new Sheep(EntityType.SHEEP, level) {
            @Override
            public int getAirSupply() { // 保存の途中で読まれる
                if (!fails[0]) return super.getAirSupply();
                tried.incrementAndGet();
                throw new IllegalStateException("an entity of a mod cannot be saved");
            }
        };
        broken.setNoAi(true);
        broken.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))));
        level.addFreshEntity(broken);
        Sheep good = helper.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(1, 2, 1));
        List<ServerPlayer> players = List.of(PageMenuGameTest.player(helper), PageMenuGameTest.player(helper));

        WatchEntitiesC2SPacket asked = new WatchEntitiesC2SPacket(List.of(), List.of(new EntitiesAround(TrackedKind.ANIMAL, 4, List.of("Health", "Color", "Variant"))));
        List<Map<Integer, Map<String, String>>> sent = new ArrayList<>();
        fails[0] = true;
        try {
            EntityValues values = new EntityValues();
            for (ServerPlayer player : players) sent.add(new EntityWatch(asked).next(player, values).entities());
        } finally {
            fails[0] = false;
        }
        for (Map<Integer, Map<String, String>> each : sent) {
            helper.assertTrue(each.get(good.getId()).keySet().equals(Set.of("Health", "Color")), "of the good sheep: " + each);
            helper.assertTrue(each.get(broken.getId()).keySet().equals(Set.of("Health")), "of the broken sheep: " + each);
        }
        helper.assertTrue(tried.get() == 1, "the entity was saved " + tried.get() + " times in a tick");
        broken.discard();
        good.discard();

        // 照準の先のブロック
        Panel panel = panel(level, helper.absolutePos(new BlockPos(1, 3, 1)));
        EnderScreenBlockEntity.draw(level, panel.getBlockPos());
        ServerPlayer player = players.getFirst();
        player.setPos(helper.absoluteVec(new Vec3(1.5, 3, 4.5)));
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(panel.getBlockPos()));
        EntityWatch watch = new EntityWatch(new WatchEntitiesC2SPacket(List.of("Level"), List.of()));
        panel.fails = Fails.TEMPLATE_ID;
        EntityValuesS2CPacket seen;
        try {
            seen = watch.next(player, new EntityValues());
        } finally {
            panel.fails = Fails.NOWHERE;
        }
        helper.assertTrue(player.pick(20, 1, false) instanceof net.minecraft.world.phys.BlockHitResult hit && hit.getBlockPos().equals(panel.getBlockPos()), "the player does not look at the screen");
        helper.assertTrue(seen != null && seen.target().orElse(Map.of()).isEmpty(), "values of a block that cannot be saved: " + seen);
        remove(panel);
        PageMenuGameTest.disconnect(players.getLast());
        finish(helper, player);
    }

    /** 開いていてよいかの条件の失敗で、サーバーの tick が止まらない。そのページだけが閉じる。 */
    @GameTest(template = "empty_floor", batch = "failing_menus", timeoutTicks = 100)
    public static void aMenuWhoseConditionFailsIsClosed(GameTestHelper helper) {
        ServerPlayer player = PageMenuGameTest.player(helper), refused = PageMenuGameTest.player(helper), other = PageMenuGameTest.player(helper);
        boolean[] fails = {false};
        AtomicInteger closed = new AtomicInteger();
        EnderFrameAPI.get().open(player, PAGE, PageMenu.create().onClose(by -> closed.incrementAndGet()).validWhile(by -> {
            if (fails[0]) throw new IllegalStateException("a condition of a mod");
            return true;
        }));
        EnderFrameAPI.get().open(refused, PAGE, PageMenu.create()).setAccessValidator(by -> {
            if (fails[0]) throw new IllegalStateException("a validator of a mod");
            return true;
        });
        EnderFrameAPI.get().open(other, PAGE, PageMenu.create().validWhile(by -> true));
        List<ServerPlayer> all = List.of(player, refused, other);
        for (ServerPlayer each : all) each.tick();
        helper.assertTrue(all.stream().allMatch(each -> each.containerMenu instanceof PageContainerMenu), "a menu did not open");
        fails[0] = true;
        for (ServerPlayer each : all) each.tick();
        helper.assertTrue(!(player.containerMenu instanceof PageContainerMenu) && closed.get() == 1, "the menu whose condition failed is still open");
        helper.assertTrue(!(refused.containerMenu instanceof PageContainerMenu), "the menu whose validator failed is still open");
        helper.assertTrue(other.containerMenu instanceof PageContainerMenu, "the menu of another player was closed");
        PageMenuGameTest.disconnect(refused);
        PageMenuGameTest.disconnect(other);
        finish(helper, player);
    }

    /** {@code pos} に置いた、南向きの画面のブロック。まだ描かない。 */
    private static Panel panel(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, TestScreens.SCREEN.defaultBlockState());
        Panel panel = new Panel(pos, level.getBlockState(pos));
        level.setBlockEntity(panel);
        panel.setFacing(Direction.SOUTH);
        return panel;
    }

    private static void remove(Panel panel) {
        panel.clearScreen();
        panel.getLevel().removeBlock(panel.getBlockPos(), false);
    }

    private static void finish(GameTestHelper helper, ServerPlayer player) {
        PageMenuGameTest.disconnect(player);
        helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        helper.succeed();
    }
}
