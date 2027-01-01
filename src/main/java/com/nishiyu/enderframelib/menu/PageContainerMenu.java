package com.nishiyu.enderframelib.menu;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.PageMenu;
import com.nishiyu.enderframelib.network.OpenMenuS2CPacket;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * {@link PageMenu} のメニュー（EF11-3）。枠の番号は、ページの枠、持ち物の 27 枠、ホットバーの 9 枠の順。Minecraft の持ち物の画面と同じく、メニューの型
 * （{@code MenuType}）を持たない。登録すると、この MOD の無いクライアントがサーバーに入れなくなる（EF10-5）。
 *
 * <p>アイテムを動かすのは Minecraft の {@link #clicked} で、クライアントが言うのは「どの枠をどう押したか」だけ。枠の決まりはサーバーの物を見る。</p>
 */
public final class PageContainerMenu extends AbstractContainerMenu {
    /** 持ち物とホットバーの枠の数。 */
    private static final int MAIN = 27, HOTBAR = 9;

    private final PageMenu menu;
    private final String sessionId;
    private final int width, height;
    /** サーバーの側の、このページ（クライアントでは null）。 */
    private final @Nullable MenuPage page;
    private final Set<String> failed = new HashSet<>();
    /** 見せないまま閉じるページ（{@link #closeOpen}）。 */
    private boolean skipped;

    private PageContainerMenu(int id, Inventory inventory, String sessionId, int width, int height, PageMenu menu, @Nullable MenuPage page) {
        super(null, id);
        this.menu = menu;
        this.sessionId = sessionId;
        this.width = width;
        this.height = height;
        this.page = page;
        for (Slot slot : menu.slots()) addSlot(slot);
        if (menu.hasInventory()) {
            for (int i = 0; i < MAIN; i++) addSlot(new Slot(inventory, HOTBAR + i, 0, 0));
            for (int i = 0; i < HOTBAR; i++) addSlot(new Slot(inventory, i, 0, 0));
        }
        if (page != null) {
            for (Container container : menu.containers()) container.startOpen(inventory.player);
            follow();
        }
    }

    /** サーバーの側。 */
    public static PageContainerMenu onServer(int id, Inventory inventory, PageMenu menu, MenuPage page, int width, int height) {
        return new PageContainerMenu(id, inventory, page.id(), width, height, menu, page);
    }

    /** 届いた知らせから作る、クライアントの側。 */
    public static PageContainerMenu onClient(OpenMenuS2CPacket opened, Inventory inventory) {
        return new PageContainerMenu(opened.containerId(), inventory, opened.sessionId(), opened.width(), opened.height(), opened.menu(), null);
    }

    /** クライアントの側を作る知らせ（サーバーの側で呼ぶ）。 */
    public OpenMenuS2CPacket opened() { return new OpenMenuS2CPacket(containerId, sessionId, width, height, page != null && page.zoomable(), menu.forClient()); }

    /**
     * {@code player} の開いているページのメニューを閉じる（別のページを開く前に）。閉じたときの {@code onClose} が開いたページは、見せないまま閉じる。
     * そちらの {@code onClose} は呼ばない（「閉じたら開き直す」作りどうしで、終わらなくなる）。
     */
    public static void closeOpen(ServerPlayer player) {
        if (!(player.containerMenu instanceof PageContainerMenu)) return;
        player.closeContainer();
        while (player.containerMenu instanceof PageContainerMenu unseen) {
            unseen.skipped = true;
            player.closeContainer();
        }
    }

    public String sessionId() { return sessionId; }

    /** ページの大きさ（CSS px）。 */
    public int width() { return width; }

    public int height() { return height; }

    // ------------------------------------------------------------------ 値

    @Override
    public void broadcastChanges() {
        follow();
        super.broadcastChanges();
    }

    /** サーバーの物に付いて行く値を読む。読めない値は 1 度だけ記録し、ほかの値とアイテムは動かし続ける。 */
    private void follow() {
        if (page == null) return;
        menu.values().forEach((key, value) -> {
            try {
                page.value(key, value.get());
            } catch (RuntimeException | LinkageError e) {
                report("the value '" + key + "' cannot be read", e);
            }
        });
    }

    /** ほかの MOD の関数の失敗を、このメニューで 1 度だけ記録する（tick ごとに呼ぶので、毎回は出さない）。 */
    private void report(String what, Throwable error) {
        if (failed.add(what)) EnderFrameLib.LOGGER.error("[EnderFrameLib] the menu '{}': {} (reported once)", sessionId, what, error);
    }

    // ------------------------------------------------------------------ 開いていてよいか

    /** サーバーは、tick ごとと、枠を押されるたびに聞く。例外を投げた条件は、真でないとする（EF1-18）。 */
    @Override
    public boolean stillValid(@NotNull Player player) {
        if (page == null) return true;
        if (!(player instanceof ServerPlayer by)) return false;
        try {
            return page.isValidFor(by) && menu.isValidFor(by);
        } catch (RuntimeException | LinkageError e) {
            report("a validWhile condition or a container failed, so the menu is closed", e);
            return false;
        }
    }

    /** 枠の外（-999）のほかは、ある枠の番号だけ。Minecraft は、ほかの負の番号も通し、アイテムを動かす途中で例外になる。 */
    @Override
    public boolean isValidSlotIndex(int index) {
        return index == SLOT_CLICKED_OUTSIDE || index >= 0 && index < slots.size();
    }

    @Override
    public void clicked(int index, int button, @NotNull ClickType type, @NotNull Player player) {
        if (index == SLOT_CLICKED_OUTSIDE && type == ClickType.SWAP) return; // 入れ替える枠が無い
        super.clicked(index, button, type, player);
    }

    @Override
    public void removed(@NotNull Player player) {
        super.removed(player);
        if (page == null || !(player instanceof ServerPlayer by)) return;
        for (Container container : menu.containers()) container.stopOpen(player);
        for (Container container : menu.returned()) clearContainer(player, container);
        page.closed(by);
    }

    /** 閉じ終わった。{@code onClose} の中で次のページを開いてよい。 */
    public void closed(ServerPlayer by) {
        if (page == null || skipped) return;
        try {
            menu.closed(by);
        } catch (RuntimeException | LinkageError e) {
            EnderFrameLib.LOGGER.error("[EnderFrameLib] the onClose handler of the menu '{}' failed", sessionId, e);
        }
    }

    // ------------------------------------------------------------------ Shift＋クリック

    /**
     * ページの枠からは持ち物へ（後ろから）、持ち物からは、入れられるページの枠へ（番号の順）。そのアイテムを入れる枠がページに無ければ、持ち物とホットバーの間で移る。
     * 枠が満ちて入り切らなかった分は、動かさない（Minecraft のチェスト・かまどと同じ）。
     *
     * <p>Minecraft の {@code moveItemStackTo} は、同じアイテムのある枠へ {@link Slot#mayPlace} を聞かずに足すので使わない。</p>
     */
    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        Slot from = slots.get(index);
        if (!from.hasItem() || !from.mayPickup(player)) return ItemStack.EMPTY;
        ItemStack before = from.getItem().copy(), left = before.copy();
        int own = menu.slots().size();
        if (index < own) {
            put(left, from, slots.subList(own, slots.size()).reversed());
        } else {
            List<Slot> page = slots.subList(0, own).stream().filter(slot -> PageMenu.fillsByShiftClick(slot) && slot.mayPlace(before)).toList();
            put(left, from, page);
            if (page.isEmpty()) {
                put(left, from, index < own + MAIN ? slots.subList(own + MAIN, slots.size()) : slots.subList(own, own + MAIN));
            }
        }
        int moved = before.getCount() - left.getCount();
        if (moved == 0) return ItemStack.EMPTY;
        from.setByPlayer(left.isEmpty() ? ItemStack.EMPTY : left, before);
        from.onTake(player, before.copyWithCount(moved));
        return before;
    }

    /** {@code left} を、同じアイテムのある枠、次に空いた枠へ入れ、入れた分を減らす。 */
    private static void put(ItemStack left, Slot from, List<Slot> into) {
        for (boolean empty : new boolean[] {false, true}) {
            for (Slot slot : into) {
                if (left.isEmpty()) return;
                if (slot.hasItem() == empty || slot.container == from.container && slot.getContainerSlot() == from.getContainerSlot()) continue;
                if (slot.getItem().getCount() < slot.getMaxStackSize(left)) slot.safeInsert(left);
            }
        }
    }
}
