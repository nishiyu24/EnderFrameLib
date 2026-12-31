package com.nishiyu.enderframelib.devtest.mcworld;

import com.nishiyu.enderframelib.devtest.mcworld.InnerWorldGameTest.Someone;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.IOUtilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * 受け渡しチェストの、サーバーの側。どう操作しても物が増えも減りもしないこと・入れてはいけない物と許可・持ち主・保存を見る。操作は、本物のパケットで
 * 本物の受け手へ渡す（中の人の分は、バイトにして外の接続を通す）。
 */
@GameTestHolder(McWorld.OWNER)
@PrefixGameTestTemplate(false)
public final class GateGameTest {
    /** 持ち物の最後の枠（手前の 9 番目）と、チェストの画面でその枠の番号。 */
    private static final int BAG = 8, BAG_SLOT = Gate.SIZE + 27 + BAG;

    private GateGameTest() {}

    // ------------------------------------------------------------------ 台

    /** 中のワールドに入り、足元の隣に平らな台を作る。置く所（台の上）を返す。 */
    private static BlockPos enter(GameTestHelper helper, Someone s) {
        s.shut.clear();
        s.inside.clear();
        s.ask(true);
        helper.assertTrue(s.inner() != null, "could not enter: " + s.shut);
        s.send(new ServerboundAcceptTeleportationPacket(s.last(ClientboundPlayerPositionPacket.class).getId()));
        InnerWorld.level().owner().file().creative = false; // 前の試験が付けた印
        s.inner().setInvulnerable(true);
        s.inner().getInventory().clearContent();
        BlockPos at = s.inner().blockPosition().south(2);
        for (int y = 0; y < 3; y++) { // 途中で落ちた回の物が残っていることがある
            if (InnerWorld.level().getBlockEntity(at.above(y)) instanceof Container c) c.clearContent();
            InnerWorld.level().setBlockAndUpdate(at.above(y), Blocks.AIR.defaultBlockState());
        }
        InnerWorld.level().setBlockAndUpdate(at.below(), Blocks.STONE.defaultBlockState());
        return at;
    }

    private static ServerboundUseItemOnPacket use(BlockPos on) { return new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(on).add(0, 0.5, 0), Direction.UP, on, false), 1); }

    /** 中の人が、手に持った {@code stack} を {@code at} に置く。 */
    private static Gate put(GameTestHelper helper, Someone s, BlockPos at, ItemStack stack) {
        s.inner().getInventory().selected = 0;
        s.inner().getInventory().setItem(0, stack);
        s.send(use(at.below()));
        helper.assertTrue(InnerWorld.level().getBlockEntity(at) instanceof Gate && s.inner().getInventory().getItem(0).isEmpty(), "the chest was not placed inside: " + InnerWorld.level().getBlockState(at));
        return (Gate) InnerWorld.level().getBlockEntity(at);
    }

    private static Gate outside(ServerLevel level, Someone s, BlockPos at) {
        level.setBlockAndUpdate(at, Gate.block.defaultBlockState());
        Gate.block.setPlacedBy(level, at, level.getBlockState(at), s.outer, ItemStack.EMPTY);
        return (Gate) level.getBlockEntity(at);
    }

    private static NonNullList<ItemStack> stored(Someone s) { return Gate.Store.of(s.outer.server).items(s.outer.getUUID()); }

    private static int count(Iterable<ItemStack> items, Item item) {
        int n = 0;
        for (ItemStack i : items) if (i.is(item)) n += i.getCount();
        return n;
    }

    /** この起動の試験の印が付いた {@code item} の数。ホッパーは、前の試験の落とし物も吸う。 */
    private static int marked(Iterable<ItemStack> items, Item item) {
        int n = 0;
        for (ItemStack i : items) if (i.is(item) && ours(i)) n += i.getCount();
        return n;
    }

    private static void click(Someone s, boolean inner, int slot, int button, ClickType type) {
        ServerPlayer p = inner ? s.inner() : s.outer;
        var packet = new ServerboundContainerClickPacket(p.containerMenu.containerId, p.containerMenu.getStateId(), slot, button, type, ItemStack.EMPTY, Int2ObjectMaps.emptyMap());
        if (inner) s.send(packet);
        else p.connection.handleContainerClick(packet);
    }

    private static ItemStack map() {
        ItemStack s = new ItemStack(Items.FILLED_MAP);
        s.set(DataComponents.MAP_ID, new MapId(0));
        return s;
    }

    private static ItemStack box(ItemStack... inside) {
        ItemStack s = new ItemStack(Items.SHULKER_BOX);
        s.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(inside)));
        return s;
    }

    private static ItemStack bundle(ItemStack inside) {
        ItemStack s = new ItemStack(Items.BUNDLE);
        s.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(inside)));
        return s;
    }

    /** 全員が出て、中のワールドが閉じるまで待ってから終わる。 */
    private static void end(GameTestHelper helper, List<BlockPos> blocks, Someone... all) {
        for (Someone s : all) if (s.inner() != null) s.ask(false);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")).thenExecute(() -> {
            for (Someone s : all) {
                stored(s).clear();
                s.outer.getInventory().clearContent();
                helper.getLevel().getServer().getPlayerList().remove(s.outer);
            }
            for (BlockPos p : blocks) helper.getLevel().setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
        }).thenSucceed();
    }

    // ------------------------------------------------------------------ でたらめに操作しても、合計が変わらない

    /** この起動の試験のアイテムに付ける印。中のワールドには前の試験の落とし物が残っていて、塊と一緒に後から現れる。 */
    private static final CustomData MARK = mark();

    private static CustomData mark() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("efcheck", UUID.randomUUID());
        return CustomData.of(tag);
    }

    private static ItemStack marked(ItemStack stack) {
        stack.set(DataComponents.CUSTOM_DATA, MARK);
        return stack;
    }

    private static boolean ours(ItemStack stack) { return MARK.equals(stack.get(DataComponents.CUSTOM_DATA)); }

    private static void add(Map<String, Integer> to, Iterable<ItemStack> items) {
        for (ItemStack i : items) {
            if (!ours(i)) continue;
            var bag = i.get(DataComponents.BUNDLE_CONTENTS); // 袋の中身は、右クリックで出し入れできる
            to.merge(i.getItem() + (bag == null ? " " + i.getComponentsPatch() : ""), i.getCount(), Integer::sum);
            if (bag != null) add(to, bag.itemsCopy());
        }
    }

    /** 受け渡しの中身・両方のワールドの人・落ちた物の、アイテムごとの合計。 */
    private static Map<String, Integer> total(ServerLevel outside, Someone owner, List<ServerPlayer> people) {
        Map<String, Integer> all = new TreeMap<>();
        add(all, stored(owner));
        for (ServerPlayer p : people) {
            add(all, list(p.getInventory()));
            add(all, p.inventoryMenu.getCraftSlots().getItems());
            add(all, List.of(p.containerMenu.getCarried()));
        }
        for (ServerLevel l : List.of(outside, InnerWorld.level())) for (var e : l.getAllEntities()) if (e instanceof ItemEntity i) add(all, List.of(i.getItem()));
        return all;
    }

    /** この試験の、地面にある物を、同じワールドの人の持ち物へ戻す（でたらめに捨てるので、すぐ全てが地面に落ちる）。 */
    private static void pickUp(ServerLevel level, ServerPlayer by) {
        for (var e : level.getAllEntities()) {
            if (!(e instanceof ItemEntity i) || !ours(i.getItem())) continue;
            ItemStack rest = i.getItem().copy();
            by.getInventory().add(rest);
            if (rest.isEmpty()) i.discard();
            else i.setItem(rest);
        }
    }

    /** 中の 2 人と外の 1 人が同時に開き、あらゆる種類のクリックをでたらめに送る。 */
    @GameTest(template = "empty_floor", batch = "mcworld_gate_clicks", timeoutTicks = 4_000)
    public static void noClickMakesOrLosesItems(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Someone a = new Someone(server, level, "gate-a", true), b = new Someone(server, level, "gate-b", true), c = new Someone(server, level, "gate-c", false);
        BlockPos in = enter(helper, a), out = helper.absolutePos(new BlockPos(2, 1, 2));
        enter(helper, b);
        put(helper, a, in, new ItemStack(Gate.block));
        outside(level, a, out);
        stored(a).clear();
        InnerWorld.level().owner().guard(() -> b.inner().moveTo(a.inner().position()));
        c.outer.setGameMode(GameType.SURVIVAL);
        c.outer.setInvulnerable(true);
        c.outer.moveTo(out.getX() + 0.5, out.getY(), out.getZ() - 1.5, 0, 0);
        c.outer.getInventory().clearContent();

        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.setDamageValue(100);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("efcheck"));
        List<List<ItemStack>> bags = List.of(List.of(new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.COBBLESTONE, 40), map(), box(map())),
                List.of(new ItemStack(Items.DIAMOND, 33), sword, new ItemStack(Items.ENDER_PEARL, 16), bundle(marked(map()))),
                List.of(new ItemStack(Items.DIAMOND, 50), new ItemStack(Items.COBBLESTONE, 7), box(new ItemStack(Items.EMERALD, 7)), map(), bundle(marked(new ItemStack(Items.ENDER_PEARL, 5)))));
        List<Someone> all = List.of(a, b, c);
        List<ServerPlayer> people = List.of(a.inner(), b.inner(), c.outer);
        for (int i = 0; i < 3; i++) for (int k = 0; k < bags.get(i).size(); k++) people.get(i).getInventory().setItem(9 + k, marked(bags.get(i).get(k)));
        a.send(use(in));
        b.send(use(in));
        level.getBlockState(out).useWithoutItem(level, c.outer, new BlockHitResult(Vec3.atCenterOf(out), Direction.NORTH, out, false));
        for (ServerPlayer p : people) helper.assertTrue(p.containerMenu.slots.size() == 63 && p.containerMenu.getSlot(0).container instanceof Gate, p.getScoreboardName() + " did not open the chest: " + p.containerMenu);
        Map<String, Integer> before = total(level, a, people);

        Random random = new Random(20261227);
        int[] crossed = new int[2], turn = {0};
        Runnable round = () -> {
            pickUp(InnerWorld.level(), people.get(random.nextInt(2)));
            pickUp(level, c.outer);
            helper.assertTrue(total(level, a, people).equals(before), "picking up changed the items: " + total(level, a, people));
            // 1 人ずつ順に、入っている物を全部取り出す（でたらめなクリックだけでは、片方へ 1 度も渡らないことがある）
            int taker = turn[0]++ % 3;
            for (int slot = 0; slot < Gate.SIZE; slot++) click(all.get(taker), taker < 2, slot, 0, ClickType.QUICK_MOVE);
            helper.assertTrue(total(level, a, people).equals(before), "taking everything out by " + taker + " changed the items: " + total(level, a, people));
            for (int i = 0; i < 200; i++) {
                ClickType type = ClickType.values()[random.nextInt(ClickType.values().length)];
                boolean away = (type == ClickType.PICKUP || type == ClickType.QUICK_CRAFT || type == ClickType.THROW) && random.nextInt(8) == 0; // ほかの種類は、Minecraft が例外にして送った人を切る
                int who = random.nextInt(3), slot = away ? -999 : random.nextInt(63);
                int button = switch (type) {
                    case SWAP -> random.nextInt(8) == 0 ? 40 : random.nextInt(9);
                    case QUICK_CRAFT -> random.nextInt(11);
                    default -> random.nextInt(2);
                };
                click(all.get(who), who < 2, slot, button, type);
                Map<String, Integer> now = total(level, a, people);
                helper.assertTrue(now.equals(before), type + " " + slot + " " + button + " by " + who + " changed the items:\n" + before + "\n" + now);
                helper.assertTrue(stored(a).stream().noneMatch(Gate::tied), type + " " + slot + " " + button + " by " + who + " put a map into the chest");
                // 初めに持っていた数より多い: 丸石は外へ、ダイヤは中へ渡った
                if (count(list(c.outer.getInventory()), Items.COBBLESTONE) > 7) crossed[0]++;
                if (count(list(a.inner().getInventory()), Items.DIAMOND) + count(list(b.inner().getInventory()), Items.DIAMOND) > 33) crossed[1]++;
            }
        };
        // 塊の用意ができるまで、落ちた物は一覧に出ない
        var run = helper.startSequence().thenWaitUntil(() -> { for (ServerPlayer p : people) helper.assertTrue(p.serverLevel().isPositionEntityTicking(p.blockPosition()), "the chunks are not ready"); });
        for (int i = 0; i < 20; i++) run = run.thenExecuteAfter(1, round);
        run.thenExecute(() -> {
            for (ServerPlayer p : people) helper.assertTrue(p.containerMenu.getSlot(0).container instanceof Gate, p.getScoreboardName() + " lost the chest on the way");
            helper.assertTrue(crossed[0] > 0 && crossed[1] > 0, "nothing went out, or in: " + crossed[0] + ", " + crossed[1]);
            // ブロックが無くなると、開いている画面は閉じる
            level.setBlockAndUpdate(out, Blocks.AIR.defaultBlockState());
            InnerWorld.level().setBlockAndUpdate(in, Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(3, () -> {
            for (ServerPlayer p : List.of(a.inner(), b.inner())) helper.assertTrue(p.containerMenu == p.inventoryMenu, p.getScoreboardName() + " still uses a chest that is gone");
            helper.assertTrue(c.outer.containerMenu.stillValid(c.outer) == (c.outer.containerMenu == c.outer.inventoryMenu), "the chest outside is still usable");
            for (ServerPlayer p : people) p.getInventory().clearContent();
            for (ServerLevel l : List.of(level, InnerWorld.level())) for (var e : l.getAllEntities()) if (e instanceof ItemEntity i && ours(i.getItem())) e.discard();
            end(helper, List.of(out), a, b, c);
        });
    }

    // ------------------------------------------------------------------ 持ち主・入れてはいけない物・許可

    private static Container hopper(ServerLevel level, BlockPos at, ItemStack... items) {
        level.setBlockAndUpdate(at, Blocks.HOPPER.defaultBlockState());
        Container c = (Container) level.getBlockEntity(at);
        for (int i = 0; i < items.length; i++) c.setItem(i, items[i]);
        return c;
    }

    private static List<ItemStack> list(Container c) { return IntStream.range(0, c.getContainerSize()).mapToObj(c::getItem).toList(); }

    /** 台の上の、今開いている受け渡しチェストの題。 */
    private static String title(Someone s) { return s.last(ClientboundOpenScreenPacket.class).getTitle().getString(); }

    @GameTest(template = "empty_floor", batch = "mcworld_gate_rules", timeoutTicks = 4_000)
    public static void theServerDecidesWhatGoesIn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Someone a = new Someone(server, level, "gate-a", true), b = new Someone(server, level, "gate-b", true);
        BlockPos in = enter(helper, a), out = helper.absolutePos(new BlockPos(2, 2, 2));
        for (Someone s : List.of(a, b)) stored(s).clear();
        Gate.CREATIVE.set(false);

        // 持ち主は置いた人。アイテムに別の人の名前を書いても、変えられない
        ItemStack forged = new ItemStack(Gate.block);
        CompoundTag tag = new CompoundTag();
        tag.putString("id", Gate.ID.toString());
        tag.putUUID("owner", b.outer.getUUID());
        forged.set(DataComponents.BLOCK_ENTITY_DATA, CustomData.of(tag));
        Gate inner = put(helper, a, in, forged);
        helper.assertTrue(a.outer.getUUID().equals(inner.owner()), "the chest inside belongs to " + inner.owner());
        Gate outer = outside(level, a, out);
        helper.assertTrue(a.outer.getUUID().equals(outer.owner()), "the chest outside belongs to " + outer.owner());

        // 命令で置いたチェストには何も入らず、開いた人の物になる
        BlockPos loose = out.east();
        level.setBlockAndUpdate(loose, Gate.block.defaultBlockState());
        Gate unowned = (Gate) level.getBlockEntity(loose);
        helper.assertFalse(unowned.canPlaceItem(0, new ItemStack(Items.DIRT)), "a chest without an owner takes items");
        level.getBlockState(loose).useWithoutItem(level, b.outer, new BlockHitResult(Vec3.atCenterOf(loose), Direction.NORTH, loose, false));
        helper.assertTrue(b.outer.getUUID().equals(unowned.owner()), "opening did not give the chest an owner");
        b.outer.doCloseContainer();

        // 地図は、そのままでも、箱や袋の中でも入らない
        for (ItemStack bad : List.of(map(), box(new ItemStack(Items.DIRT), map()), bundle(map()), box(box(map())))) helper.assertFalse(inner.canPlaceItem(0, bad) || outer.canPlaceItem(0, bad), "it takes " + bad.getComponentsPatch());
        var pipe = level.getCapability(Capabilities.ItemHandler.BLOCK, out, null);
        helper.assertTrue(pipe != null && pipe.insertItem(0, map(), false).is(Items.FILLED_MAP) && pipe.insertItem(0, new ItemStack(Items.DIRT, 3), false).isEmpty(), "pipes do not follow the rules");
        helper.assertTrue(stored(a).getFirst().is(Items.DIRT) && inner.getItem(0).getCount() == 3 && stored(b).stream().allMatch(ItemStack::isEmpty), "both sides do not share the items of their owner");
        // チェストの中の袋へも、つまんだ地図は押し込めない
        stored(a).set(1, bundle(new ItemStack(Items.STICK, 2)));
        a.inner().getInventory().setItem(BAG, map());
        a.send(use(in));
        click(a, true, BAG_SLOT, 0, ClickType.PICKUP);
        click(a, true, 1, 1, ClickType.PICKUP);
        helper.assertTrue(stored(a).stream().noneMatch(Gate::tied) && a.inner().containerMenu.getCarried().is(Items.FILLED_MAP), "a map went into a bundle in the chest: " + stored(a).get(1).getComponentsPatch());
        a.inner().containerMenu.setCarried(ItemStack.EMPTY);
        a.inner().doCloseContainer();
        stored(a).set(1, ItemStack.EMPTY);
        Container above = hopper(level, out.above(), map(), new ItemStack(Items.DIAMOND, 2));

        // レシピと、壊したときに落ちる物
        helper.assertTrue(server.getRecipeManager().byKey(Gate.ID).isPresent(), "there is no recipe");
        helper.assertTrue(Block.getDrops(level.getBlockState(out), level, out, outer).stream().map(ItemStack::getItem).toList().equals(List.of(Gate.block.asItem())), "a broken chest does not drop itself");

        BlockPos feeder = in.above();
        Container[] inside = new Container[1];
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(count(stored(a), Items.DIAMOND) == 2, "the hopper outside does not fill the chest")).thenExecute(() -> {
            helper.assertTrue(above.getItem(0).is(Items.FILLED_MAP), "the hopper put a map into the chest");
            // 1 度クリエイティブになると、サバイバルに戻っても、許可が無ければ入らない
            InnerWorld.level().owner().guard(() -> a.inner().setGameMode(GameType.CREATIVE));
            InnerWorld.level().owner().guard(() -> a.inner().setGameMode(GameType.SURVIVAL));
            inside[0] = hopper(InnerWorld.level(), feeder, marked(new ItemStack(Items.EMERALD, 2)), new ItemStack(Items.DIRT, 2));
            a.inner().getInventory().setItem(BAG, new ItemStack(Items.DIRT, 10));
            a.send(use(in));
            helper.assertTrue(title(a).contains("取り出しだけ"), "the title does not say that nothing goes in: " + title(a));
            click(a, true, BAG_SLOT, 0, ClickType.QUICK_MOVE); // 同じアイテムの束がある
            click(a, true, 5, BAG, ClickType.SWAP);
            click(a, true, BAG_SLOT, 0, ClickType.PICKUP);
            click(a, true, 5, 0, ClickType.PICKUP);
            click(a, true, BAG_SLOT, 0, ClickType.PICKUP);
            helper.assertTrue(count(stored(a), Items.DIRT) == 3 && a.inner().getInventory().getItem(BAG).getCount() == 10, "items went out by hand: " + stored(a));
            for (int i = 0; i < Gate.SIZE; i++) {
                if (!stored(a).get(i).is(Items.DIAMOND)) continue;
                click(a, true, i, 1, ClickType.PICKUP);
                helper.assertTrue(a.inner().containerMenu.getCarried().getCount() == 1, "a half cannot be taken out: " + a.inner().containerMenu.getCarried());
                click(a, true, BAG_SLOT - 1, 0, ClickType.PICKUP);
                click(a, true, i, 0, ClickType.QUICK_MOVE);
            }
            helper.assertTrue(count(stored(a), Items.DIAMOND) == 0 && a.inner().getInventory().countItem(Items.DIAMOND) == 2, "the items cannot be taken out: " + stored(a));
        }).thenIdle(30).thenExecute(() -> {
            helper.assertTrue(marked(stored(a), Items.EMERALD) == 0 && marked(list(inside[0]), Items.EMERALD) == 2 && count(stored(a), Items.DIRT) == 3, "items went out by a hopper: " + list(inside[0]) + " -> " + stored(a));
            helper.assertTrue(outer.canPlaceItem(0, new ItemStack(Items.DIRT)), "the chest outside is closed, too");
            Gate.CREATIVE.set(true);
        }).thenWaitUntil(() -> helper.assertTrue(marked(stored(a), Items.EMERALD) == 2, "the permission does not open the chest")).thenExecute(() -> {
            Gate.CREATIVE.set(false);
            // 印は、中のワールドを閉じても残る
            a.ask(false);
        }).thenWaitUntil(() -> helper.assertTrue(InnerWorld.level() == null, "the inner world is still open")).thenExecute(() -> {
            a.ask(true);
            Gate again = (Gate) InnerWorld.level().getBlockEntity(in);
            helper.assertTrue(InnerWorld.level().owner().file().creative && !again.canPlaceItem(0, new ItemStack(Items.DIRT)) && a.outer.getUUID().equals(again.owner()), "the inner world forgot that someone was creative, or the owner");
            // 命令でブロックを替えても、壊しても、中身は残る
            String at = " " + out.getX() + " " + out.getY() + " " + out.getZ();
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "setblock" + at + " minecraft:stone");
            helper.assertTrue(level.getBlockState(out).is(Blocks.STONE) && marked(stored(a), Items.EMERALD) == 2, "/setblock emptied the chest: " + stored(a));
            outside(level, a, out);
            server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "fill" + at + at + " minecraft:air destroy");
            InnerWorld.level().destroyBlock(in, false);
            helper.assertTrue(level.getBlockState(out).isAir() && marked(stored(a), Items.EMERALD) == 2, "breaking emptied the chest: " + stored(a));
            for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(out).inflate(4))) e.discard();
            InnerWorld.level().owner().file().creative = false;
            above.clearContent();
            end(helper, List.of(out.above(), out, loose), a, b);
        });
    }

    // ------------------------------------------------------------------ 保存

    private static CompoundTag read(Path file) {
        try {
            return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        } catch (IOException e) {
            throw new IllegalStateException(file.toString(), e);
        }
    }

    /** 保存したアイテムの並び（{@code list} の欄）にある {@code item} の数。 */
    private static int kept(CompoundTag tag, String list, Item item) {
        return tag.getList(list, Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).filter(t -> t.getString("id").equals(item.toString())).mapToInt(t -> t.getInt("count")).sum();
    }

    /**
     * 出た直後にゲームが落ちても、増えも減りもしない: 出た次の刻みには、外の人・チェストの中身・中の人の 3 つのファイルが、同じ時の値になっている。
     * つまんでいた物は、地面でなく持ち物へ戻る。
     */
    @GameTest(template = "empty_floor", batch = "mcworld_gate_files", timeoutTicks = 4_000)
    public static void leavingWritesBothSidesTogether(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        Someone a = new Someone(server, level, "gate-a", true);
        a.outer.setGameMode(GameType.SURVIVAL);
        BlockPos in = enter(helper, a), out = helper.absolutePos(new BlockPos(2, 1, 2));
        stored(a).clear();
        put(helper, a, in, new ItemStack(Gate.block));
        outside(level, a, out);
        a.outer.moveTo(out.getX() + 0.5, out.getY(), out.getZ() - 1.5, 0, 0);
        a.outer.getInventory().clearContent();
        a.outer.getInventory().setItem(BAG, new ItemStack(Items.DIAMOND, 12));
        Path root = server.getWorldPath(LevelResource.ROOT), inner = InnerWorld.folder(server).resolve("playerdata").resolve(a.inner().getStringUUID() + ".dat"),
                outer = root.resolve("playerdata").resolve(a.outer.getStringUUID() + ".dat"), store = root.resolve("data").resolve("mcworld_gate.dat");
        server.saveEverything(true, true, true); // 前の自動保存
        IOUtilities.waitUntilIOWorkerComplete();

        level.getBlockState(out).useWithoutItem(level, a.outer, new BlockHitResult(Vec3.atCenterOf(out), Direction.NORTH, out, false));
        click(a, false, BAG_SLOT, 0, ClickType.QUICK_MOVE);
        a.outer.doCloseContainer();
        a.send(use(in));
        click(a, true, 0, 1, ClickType.PICKUP); // 右: 半分の 6 個をつまむ
        helper.assertTrue(a.inner().containerMenu.getCarried().getCount() == 6 && stored(a).getFirst().getCount() == 6, "half of the diamonds were not taken: " + stored(a));
        a.ask(false);
        helper.startSequence().thenExecuteAfter(2, () -> {
            IOUtilities.waitUntilIOWorkerComplete();
            int bag = kept(read(outer), "Inventory", Items.DIAMOND), chest = kept(read(store).getCompound("data").getCompound(a.outer.getStringUUID()), "Items", Items.DIAMOND), inside = kept(read(inner), "Inventory", Items.DIAMOND);
            helper.assertTrue(bag == 0 && chest == 6 && inside == 6, "a crash now would change the 12 diamonds: outside " + bag + ", chest " + chest + ", inside " + inside);
            end(helper, List.of(out), a);
        });
    }
}
