package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 受け渡しチェスト（{@code mcworld:gate}）。外と中のどちらのワールドにも置け、置いた人が同じなら、どれを開いても同じ中身が見える。物を送る処理は無い。
 * 中身はこのブロックでなく外のワールドが持つ（{@link Store}）ので、壊しても、中のワールドが閉じていても残る。手でも、ホッパーや他の MOD のパイプでも使える。
 *
 * <p>入れてよいかは {@link #canPlaceItem} の 1 か所で決める。取り出すのは、いつでもよい。</p>
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class Gate extends BlockEntity implements Container, MenuProvider {
    static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(McWorld.NAMESPACE, "gate");
    static final int SIZE = 27;
    /** クリエイティブを使った中のワールドから、外へ物を出してよいか。サーバーの設定なので、クライアントは変えられない。 */
    static final ModConfigSpec.BooleanValue CREATIVE;
    private static final ModConfigSpec CONFIG;
    private static final String FILE = McWorld.NAMESPACE + "-server.toml", OPTION = "allowCreativeTransfer";

    static {
        var b = new ModConfigSpec.Builder();
        CREATIVE = b.comment("中のワールドで 1 度でもクリエイティブを使った後も、受け渡しチェストで外のワールドへ物を出せるようにするか").define(OPTION, false);
        CONFIG = b.build();
    }

    /** 登録の催しの中で作る。 */
    static Case block;
    static BlockEntityType<Gate> type;

    /** 中身の持ち主（外の人の UUID）。まだ決まっていなければ null。 */
    @Nullable
    private UUID owner;

    Gate(BlockPos pos, BlockState state) { super(type, pos, state); }

    // ------------------------------------------------------------------ 中身

    /** 置いた人ごとの中身。外のオーバーワールドの保存データ。 */
    static final class Store extends SavedData {
        private static final Factory<Store> FACTORY = new Factory<>(Store::new, Store::load);
        private final Map<UUID, NonNullList<ItemStack>> all = new HashMap<>();

        static Store of(MinecraftServer server) { return InnerWorld.outside(server).getDataStorage().computeIfAbsent(FACTORY, McWorld.NAMESPACE + "_gate"); }

        private static Store load(CompoundTag tag, HolderLookup.Provider registries) {
            Store s = new Store();
            for (String k : tag.getAllKeys()) ContainerHelper.loadAllItems(tag.getCompound(k), s.items(UUID.fromString(k)), registries);
            return s;
        }

        NonNullList<ItemStack> items(UUID owner) { return all.computeIfAbsent(owner, k -> NonNullList.withSize(SIZE, ItemStack.EMPTY)); }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            all.forEach((k, items) -> tag.put(k.toString(), ContainerHelper.saveAllItems(new CompoundTag(), items, registries)));
            return tag;
        }
    }

    /** クライアントと、持ち主の決まっていないチェストでは、いつも空。 */
    private NonNullList<ItemStack> items() { return owner == null || level == null || level.isClientSide ? NonNullList.withSize(SIZE, ItemStack.EMPTY) : Store.of(level.getServer()).items(owner); }

    @Nullable UUID owner() { return owner; }

    /** {@code p} の物にする。中の人が置いたら、その外の人の物になる。 */
    private void own(Player p) {
        owner = p.level() instanceof InnerLevel ? InnerWorld.outer(p) : p.getUUID();
        super.setChanged();
    }

    // ------------------------------------------------------------------ 入れてよいか

    /** ここからは外へ出せない理由（出せるなら null）。コピーで開いたワールドの物は、元のワールドにも残っているので、出すと 2 つに増える。こちらは設定でも許さない。 */
    @Nullable
    private String closed() {
        if (!(level instanceof InnerLevel l)) return null;
        if (l.owner().file().copied) return "コピーで開いたワールドからは、外へは出せません（元のワールドにも同じ物が残っているため）";
        return l.owner().file().creative && !CREATIVE.get() ? "このワールドではクリエイティブを使ったので、外へは出せません（許可: " + FILE + " の " + OPTION + "）" : null;
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return owner != null && closed() == null && !tied(stack); }

    /** ワールドごとの記録を番号で指すので、別のワールドでは違う物になるアイテム（地図）か。箱と袋の中も見る。 */
    static boolean tied(ItemStack stack) {
        if (stack.has(DataComponents.MAP_ID)) return true;
        var box = stack.get(DataComponents.CONTAINER);
        if (box != null && box.nonEmptyStream().anyMatch(Gate::tied)) return true;
        var bag = stack.get(DataComponents.BUNDLE_CONTENTS);
        return bag != null && bag.itemCopyStream().anyMatch(Gate::tied);
    }

    // ------------------------------------------------------------------ 容れ物

    @Override public int getContainerSize() { return SIZE; }

    @Override public boolean isEmpty() { return items().stream().allMatch(ItemStack::isEmpty); }

    @Override public ItemStack getItem(int slot) { return items().get(slot); }

    @Override
    public ItemStack removeItem(int slot, int count) {
        ItemStack taken = ContainerHelper.removeItem(items(), slot, count);
        if (!taken.isEmpty()) setChanged();
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack taken = ContainerHelper.takeItem(items(), slot);
        if (!taken.isEmpty()) setChanged();
        return taken;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items().set(slot, stack);
        setChanged();
    }

    /** 変わるのは、このブロックでなく外のワールドの保存データ。 */
    @Override public void setChanged() { if (level != null && !level.isClientSide) Store.of(level.getServer()).setDirty(); }

    @Override public boolean stillValid(Player player) { return Container.stillValidBlockEntity(this, player); }

    /** {@code /setblock}・{@code /fill}・{@code /clone} が、ブロックを替える前に呼ぶ。中身はこのブロックの物ではないので、消さない。 */
    @Override public void clearContent() { }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) { if (owner != null) tag.putUUID("owner", owner); }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) { owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null; }

    // ------------------------------------------------------------------ 画面

    @Override public Component getDisplayName() { return Component.literal(closed() != null ? "受け渡しチェスト（取り出しだけ）" : "受け渡しチェスト"); }

    @Override public AbstractContainerMenu createMenu(int id, Inventory bag, Player player) { return new Menu(id, bag, this); }

    /** 本物の 3 段のチェスト。クライアントは、チェストとして開く。 */
    private static final class Menu extends ChestMenu {
        private final Gate gate;

        Menu(int id, Inventory bag, Gate gate) {
            super(MenuType.GENERIC_9x3, id, bag, gate, SIZE / 9);
            this.gate = gate;
            for (int i = 0; i < SIZE; i++) {
                Slot was = slots.get(i), now = new Place(gate, i, was.x, was.y);
                now.index = i;
                slots.set(i, now);
            }
        }

        /** Shift で同じアイテムの束へ足すときは、Minecraft は枠に {@code mayPlace} を聞かないので、先に断る。 */
        @Override
        public ItemStack quickMoveStack(Player player, int slot) { return slot >= SIZE && !gate.canPlaceItem(0, slots.get(slot).getItem()) ? ItemStack.EMPTY : super.quickMoveStack(player, slot); }
    }

    private static final class Place extends Slot {
        private final Gate gate;

        Place(Gate gate, int slot, int x, int y) {
            super(gate, slot, x, y);
            this.gate = gate;
        }

        @Override public boolean mayPlace(ItemStack stack) { return gate.canPlaceItem(getContainerSlot(), stack); }

        /** 枠にある袋へ、つまんだ物を右クリックで押し込むときと、一部だけ取るとき。何もつまんでいなければ、取るだけなのでよい。 */
        @Override
        public boolean allowModification(Player player) {
            ItemStack carried = player.containerMenu.getCarried();
            return carried.isEmpty() || mayPlace(carried);
        }
    }

    // ------------------------------------------------------------------ ブロック

    static final class Case extends Block implements EntityBlock {
        Case() { super(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(2.5f).sound(SoundType.WOOD)); }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new Gate(pos, state); }

        /** アイテムに書いてある持ち主は、この前にコピーされている。置いた人で必ず上書きする。 */
        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
            if (!level.isClientSide && placer instanceof Player p && level.getBlockEntity(pos) instanceof Gate g) g.own(p);
        }

        /** 命令などで置いて持ち主の無いチェストは、初めに開いた人の物になる。 */
        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof Gate g) {
                if (g.owner == null) g.own(player);
                player.openMenu(g);
                if (g.closed() != null) player.displayClientMessage(Component.literal(g.closed()), false);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    // ------------------------------------------------------------------ 登録

    @SubscribeEvent static void onConstruct(FMLConstructModEvent event) { ModLoadingContext.get().getActiveContainer().registerConfig(ModConfig.Type.SERVER, CONFIG, FILE); }

    @SubscribeEvent
    static void onRegister(RegisterEvent event) {
        event.register(Registries.BLOCK, r -> r.register(ID, block = new Case()));
        event.register(Registries.BLOCK_ENTITY_TYPE, r -> r.register(ID, type = BlockEntityType.Builder.of(Gate::new, block).build(null)));
        event.register(Registries.ITEM, r -> r.register(ID, new BlockItem(block, new Item.Properties().component(DataComponents.ITEM_NAME, Component.literal("受け渡しチェスト")))));
    }

    /** ホッパーは {@link Container} として、他の MOD のパイプはこの口から使う。 */
    @SubscribeEvent static void onCapabilities(RegisterCapabilitiesEvent event) { event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type, (gate, side) -> new InvWrapper(gate)); }
}
