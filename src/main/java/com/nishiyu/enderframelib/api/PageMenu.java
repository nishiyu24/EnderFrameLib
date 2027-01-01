package com.nishiyu.enderframelib.api;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The items of a page: a chest, a machine, a shop. Open the page with {@link EnderFrameAPI#open(ServerPlayer, Ui, PageMenu)}. No menu
 * type, menu class or screen has to be written.
 *
 * <pre>{@code
 * api.open(player, Ui.template("mymod:crusher").at(crusher), PageMenu.create()
 *         .slot(crusher.items, 0, slot -> slot.accepts(Ingredient.of(ItemTags.COALS)))   // data-slot="0"
 *         .slot(crusher.items, 1)                                                        // data-slot="1"
 *         .slot(crusher.items, 2, slot -> slot.takeOnly())                               // data-slot="2"
 *         .value("progress", () -> crusher.progress));                                   // {{progress}}
 * }</pre>
 *
 * <p>The slots are numbered from 0 in the order they are added, and the page shows them with {@code data-slot="<number>"}. The 27 slots of
 * the player's inventory and the 9 of the hotbar follow ({@code <mc-inventory start="3">} after three slots).</p>
 *
 * <p>The server decides what goes into and out of every slot; what the client sends is not trusted. Several players can open the same
 * container. The menu closes when a container is no longer valid for the player (its block is gone or too far away), when the block of
 * {@link Ui.Template#at} is, and when {@link #validWhile} says so.</p>
 *
 * <p>Make a new one each time you open a page.</p>
 */
@ApiStatus.AvailableSince("2.0")
public final class PageMenu {
    /** ページの枠の数の上限（サーバーから届く数も、この中かを見る）。 */
    private static final int MAX_SLOTS = 1024;
    private static final int TAKE_ONLY = 1, VIEW_ONLY = 2, NO_SHIFT_CLICK = 4;

    private final List<Slot> slots = new ArrayList<>();
    private final Map<String, Supplier<?>> values = new LinkedHashMap<>();
    private final List<Predicate<ServerPlayer>> conditions = new ArrayList<>();
    private final Set<Container> returned = Collections.newSetFromMap(new IdentityHashMap<>());
    private @Nullable Consumer<ServerPlayer> onClose;
    private Component title = Component.translatable("enderframelib.screen.page");
    private boolean inventory = true;
    private int width, height;

    private PageMenu() {}

    /** A menu without slots of its own. */
    public static PageMenu create() { return new PageMenu(); }

    // ------------------------------------------------------------------ slots

    /** Adds a slot that takes and gives everything the container allows ({@link Container#canPlaceItem}). */
    public PageMenu slot(@NotNull Container container, int index) { return slot(container, index, rule -> {}); }

    /** Adds a slot with a rule. */
    public PageMenu slot(@NotNull Container container, int index, @NotNull Consumer<SlotRule> rule) {
        Objects.checkIndex(index, container.getContainerSize());
        SlotRule made = new SlotRule();
        rule.accept(made);
        return slot(new RuledSlot(container, index, made));
    }

    /** Adds all slots of a container. */
    public PageMenu slots(@NotNull Container container) { return slots(container, rule -> {}); }

    /** Adds all slots of a container with the same rule. */
    public PageMenu slots(@NotNull Container container, @NotNull Consumer<SlotRule> rule) {
        SlotRule made = new SlotRule();
        rule.accept(made);
        for (int i = 0; i < container.getContainerSize(); i++) slot(new RuledSlot(container, i, made));
        return this;
    }

    /** Adds a slot of your own class, such as NeoForge's {@code SlotItemHandler}. Its position is not used. Give each menu a new one. */
    public PageMenu slot(@NotNull Slot slot) {
        if (slots.size() == MAX_SLOTS) throw new IllegalStateException("a page has at most " + MAX_SLOTS + " slots of its own");
        slots.add(Objects.requireNonNull(slot, "slot cannot be null"));
        return this;
    }

    /** Leaves out the slots of the player's inventory. */
    public PageMenu withoutInventory() {
        inventory = false;
        return this;
    }

    // ------------------------------------------------------------------ values and the page

    /**
     * A value of the page that follows something on the server, such as the progress of a machine. It is read in every tick while the menu
     * is open, and sent when it changed. The same as calling {@code set} on the {@code UIState} that {@code open} returned.
     */
    public PageMenu value(@NotNull String key, @NotNull Supplier<?> value) {
        values.put(Objects.requireNonNull(key, "key cannot be null"), Objects.requireNonNull(value, "value cannot be null"));
        return this;
    }

    /**
     * The size of the page in CSS pixels. As in Minecraft's own containers, a pixel is one GUI unit and the page is in the middle of the
     * window; it is made smaller when the window is too small. The default is the size of the {@link Ui}, or 176 by 166.
     */
    public PageMenu size(int width, int height) {
        if (width < 1 || height < 1) throw new IllegalArgumentException("not a size: " + width + "x" + height);
        this.width = width;
        this.height = height;
        return this;
    }

    /** What the narrator reads when the screen opens and the page has no {@code <title>}. */
    public PageMenu title(@NotNull Component title) {
        this.title = Objects.requireNonNull(title, "title cannot be null");
        return this;
    }

    // ------------------------------------------------------------------ how long it is open

    /** Closes the menu when the block entity is removed or too far away. Not needed when it is a {@link Container} with a slot here. */
    public PageMenu at(@NotNull BlockEntity block) {
        Objects.requireNonNull(block, "block cannot be null");
        return validWhile(player -> Container.stillValidBlockEntity(block, player));
    }

    /**
     * Closes the menu when the answer is false. Asked in every tick and before every click. A condition that throws is false, and the
     * exception is logged once for the menu.
     */
    public PageMenu validWhile(@NotNull Predicate<ServerPlayer> condition) {
        conditions.add(Objects.requireNonNull(condition, "condition cannot be null"));
        return this;
    }

    /**
     * Gives the items in this container back when the menu closes, as a crafting table does. They are dropped when the player has no room,
     * died or left the game.
     */
    public PageMenu giveBack(@NotNull Container container) {
        returned.add(Objects.requireNonNull(container, "container cannot be null"));
        return this;
    }

    /**
     * Runs on the server when the menu has closed, for any reason. The handler can open the next page, such as the list the player came from;
     * when the menu closed because another page was opened, that other page stays.
     */
    public PageMenu onClose(@NotNull Consumer<ServerPlayer> handler) {
        onClose = Objects.requireNonNull(handler, "handler cannot be null");
        return this;
    }

    // ------------------------------------------------------------------ 実装から読む口

    /** ページの枠（番号の順）。 */
    @ApiStatus.Internal
    public List<Slot> slots() { return Collections.unmodifiableList(slots); }

    /** 枠の先の容れ物（同じ物は 1 度だけ）。 */
    @ApiStatus.Internal
    public Collection<Container> containers() {
        Set<Container> out = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Slot slot : slots) out.add(slot.container);
        return out;
    }

    @ApiStatus.Internal
    public Collection<Container> returned() { return returned; }

    @ApiStatus.Internal
    public Map<String, Supplier<?>> values() { return values; }

    @ApiStatus.Internal
    public Component title() { return title; }

    @ApiStatus.Internal
    public boolean hasInventory() { return inventory; }

    /** 決めていなければ 0。 */
    @ApiStatus.Internal
    public int width() { return width; }

    @ApiStatus.Internal
    public int height() { return height; }

    @ApiStatus.Internal
    public boolean isValidFor(ServerPlayer player) {
        for (Container container : containers()) if (!container.stillValid(player)) return false;
        for (Predicate<ServerPlayer> condition : conditions) if (!condition.test(player)) return false;
        return true;
    }

    @ApiStatus.Internal
    public void closed(ServerPlayer player) { if (onClose != null) onClose.accept(player); }

    /** 持ち物からの Shift＋クリックで、{@code slot} へ入れてよいか。 */
    @ApiStatus.Internal
    public static boolean fillsByShiftClick(Slot slot) { return !(slot instanceof RuledSlot ruled) || !ruled.rule.noShiftClick; }

    /** 枠の決まりのうち、クライアントが先に答えを出すのに要る分を書く。 */
    @ApiStatus.Internal
    public void write(RegistryFriendlyByteBuf buf) {
        List<Ingredient> known = new ArrayList<>(); // 同じ決まりの枠が並ぶので、アイテムの一覧は 1 度だけ書く
        List<Integer> each = new ArrayList<>();
        for (Slot slot : slots) {
            Ingredient items = knownItems(slot);
            int at = 0;
            while (at < known.size() && known.get(at) != items) at++;
            if (items != null && at == known.size()) known.add(items);
            each.add(items == null ? 0 : at + 1);
        }
        ComponentSerialization.STREAM_CODEC.encode(buf, title);
        buf.writeBoolean(inventory);
        buf.writeVarInt(known.size());
        for (Ingredient items : known) Ingredient.CONTENTS_STREAM_CODEC.encode(buf, items);
        buf.writeVarInt(slots.size());
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            int flags = 0;
            if (slot instanceof RuledSlot ruled) {
                flags = (ruled.rule.takeOnly ? TAKE_ONLY : 0) | (ruled.rule.viewOnly ? VIEW_ONLY : 0) | (ruled.rule.noShiftClick ? NO_SHIFT_CLICK : 0);
            }
            buf.writeByte(flags);
            buf.writeVarInt(Math.max(1, slot.getMaxStackSize()));
            buf.writeVarInt(each.get(i));
        }
    }

    /** {@code slot} に入れてよいアイテムのうち、クライアントも知ってよい分（無ければ null）。 */
    private static @Nullable Ingredient knownItems(Slot slot) { return slot instanceof RuledSlot ruled && ruled.rule.accepts instanceof Ingredient items ? items : null; }

    /** クライアントの側のメニュー。枠は空の容れ物を指し、中身は Minecraft の同期で届く。サーバーの容れ物と、MOD の書いた処理は入らない。 */
    @ApiStatus.Internal
    public PageMenu forClient() {
        PageMenu menu = create();
        menu.title = title;
        menu.inventory = inventory;
        Container items = emptySlots(slots.size());
        for (int i = 0; i < slots.size(); i++) {
            Slot slot = slots.get(i);
            menu.slot(items, i, rule -> {
                if (slot instanceof RuledSlot ruled) {
                    rule.takeOnly = ruled.rule.takeOnly;
                    rule.viewOnly = ruled.rule.viewOnly;
                    rule.noShiftClick = ruled.rule.noShiftClick;
                }
                rule.max = Math.max(1, slot.getMaxStackSize());
                rule.accepts = knownItems(slot);
            });
        }
        return menu;
    }

    private static Container emptySlots(int count) {
        return new SimpleContainer(count) {
            @Override public int getMaxStackSize() { return Integer.MAX_VALUE; } // 上限は枠ごとに届く
        };
    }

    /** {@link #write} の書いた、クライアントの側のメニュー。 */
    @ApiStatus.Internal
    public static PageMenu read(RegistryFriendlyByteBuf buf) {
        PageMenu menu = create();
        menu.title = ComponentSerialization.STREAM_CODEC.decode(buf);
        menu.inventory = buf.readBoolean();
        List<Ingredient> known = new ArrayList<>();
        for (int i = count(buf); i > 0; i--) known.add(Ingredient.CONTENTS_STREAM_CODEC.decode(buf));
        int count = count(buf);
        Container items = emptySlots(count);
        for (int i = 0; i < count; i++) {
            int flags = buf.readByte(), max = Math.max(1, buf.readVarInt()), accepts = buf.readVarInt();
            menu.slot(items, i, rule -> {
                rule.takeOnly = (flags & TAKE_ONLY) != 0;
                rule.viewOnly = (flags & VIEW_ONLY) != 0;
                rule.noShiftClick = (flags & NO_SHIFT_CLICK) != 0;
                rule.max = max;
                if (accepts > 0) rule.accepts = known.get(accepts - 1);
            });
        }
        return menu;
    }

    private static int count(RegistryFriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_SLOTS) throw new IllegalArgumentException("not a number of slots: " + count);
        return count;
    }
}
