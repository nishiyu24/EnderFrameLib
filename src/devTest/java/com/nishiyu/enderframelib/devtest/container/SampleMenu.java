package com.nishiyu.enderframelib.devtest.container;

import com.nishiyu.enderframelib.EnderFrameLib;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * コンテナのサンプルの中身（{@link SampleContainer}）: 箱の 9 枠と、プレイヤーの持ち物 27 枠・ホットバー 9 枠。枠の番号は
 * 0〜8 が箱、9〜35 が持ち物、36〜44 がホットバーで、ページの {@code data-slot} と同じ。閉じると箱の中身はプレイヤーへ返す。
 *
 * <p>サーバーの側では箱の中身が変わるたびに {@code [efl_sample] box …} をログへ出す（ゲームの中の確かめで、クリックと
 * Shift＋クリックが本当にアイテムを動かしたかを見る。{@code docs/TEST_SPEC_CONTAINER_IME.html}）。</p>
 */
public final class SampleMenu extends AbstractContainerMenu {
    /** 箱の枠の数。 */
    public static final int BOX_SLOTS = 9;
    /** 全ての枠の数（箱・持ち物・ホットバー）。 */
    public static final int ALL_SLOTS = BOX_SLOTS + 36;

    private final Container box;

    /** クライアントの側（サーバーから開けと言われたとき。中身は同期で届く）。 */
    public SampleMenu(int containerId, Inventory inventory) {
        this(SampleContainer.MENU, containerId, inventory, new SimpleContainer(BOX_SLOTS));
    }

    /** サーバーの側。中身が変わるたびにログへ出す。 */
    static SampleMenu server(int containerId, Inventory inventory) {
        SimpleContainer box = new SimpleContainer(BOX_SLOTS) {
            @Override
            public void setChanged() {
                super.setChanged();
                EnderFrameLib.LOGGER.info("[efl_sample] box {}", describe(this));
            }
        };
        return new SampleMenu(SampleContainer.MENU, containerId, inventory, box);
    }

    /** 種類を渡す口（試験は登録の外で組むので種類が null）。 */
    public SampleMenu(MenuType<?> type, int containerId, Inventory inventory, Container box) {
        super(type, containerId);
        checkContainerSize(box, BOX_SLOTS);
        this.box = box;
        box.startOpen(inventory.player);
        // 位置はページの枠（data-slot）が決める（AbstractEnderContainerScreen）。ここの 0 は仮の値
        for (int i = 0; i < BOX_SLOTS; i++) addSlot(new Slot(box, i, 0, 0));
        for (int i = 0; i < 27; i++) addSlot(new Slot(inventory, 9 + i, 0, 0));
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, 0, 0));
    }

    /** 箱（試験と確かめ用）。 */
    public Container box() {
        return box;
    }

    /** Shift＋クリック: 箱 → 持ち物（後ろから）、持ち物 → 箱。 */
    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index < BOX_SLOTS ? moveItemStackTo(stack, BOX_SLOTS, ALL_SLOTS, true) : moveItemStackTo(stack, 0, BOX_SLOTS, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return true;
    }

    @Override
    public void removed(@NotNull Player player) {
        super.removed(player);
        box.stopOpen(player);
        if (!player.level().isClientSide()) clearContainer(player, box); // 閉じたら中身を返す（サンプルなので箱は残さない）
    }

    /** 中身の短い説明（例 {@code [0=minecraft:stone×3]}）。 */
    static String describe(Container c) {
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            if (!s.isEmpty()) parts.add(i + "=" + BuiltInRegistries.ITEM.getKey(s.getItem()) + "×" + s.getCount());
        }
        return parts.toString();
    }
}
