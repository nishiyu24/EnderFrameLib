package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.web.DOMRect;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * メニューの枠（バニラの {@link Slot}）を、頁の枠の要素（{@code data-slot}）の位置へ置く。見えているフレームだけから決め、同じフレームの間は前に
 * 決めた位置を使う（EF3-5。以前は毎フレーム、文書に問い合わせ、枠ごとに祖先の {@code style} の文字を調べた）。
 */
final class MenuSlots {
    /** 見えない枠を置く場所。 */
    private static final int HIDDEN = -10000;
    /** 品物の大きさ。 */
    private static final int ITEM = 16;
    /** 枠の座標は final なので反射で書く。 */
    private static final @Nullable Field SLOT_X = coordinate("x", "xPos"), SLOT_Y = coordinate("y", "yPos");

    private @Nullable FrameSnapshot frame;
    private List<SessionFrame.MenuSlot> elements = List.of();
    /** 枠の番号 → 位置（{x, y}。見えない枠は null）。頁が 1 度も置いていない枠は無い（画面が自分で置く）。 */
    private final Map<Integer, int[]> placements = new HashMap<>();
    /** 頁が出るまで隠している間の、メニューが決めた位置。 */
    private @Nullable List<int[]> own;
    /** 画面が動かす前の位置。同じメニューを、ほかの画面も使う（Minecraft の持ち物のメニューは、ワールドにいる間ずっと 1 つ）。 */
    private final Map<Slot, int[]> before = new IdentityHashMap<>();

    /**
     * 枠を置く。画面が動かした枠も戻すので、毎フレーム書く。
     *
     * @param waiting 頁を、このフレームは描かないか（{@link com.nishiyu.enderframelib.client.SizeWait}）
     */
    void place(SessionContext session, @Nullable AbstractContainerMenu menu, boolean waiting) {
        if (menu == null) return;
        FrameSnapshot shown = waiting ? null : session.shownFrame().orElse(null);
        if (shown == null) { // 頁が出ていない: 品物だけを見せない
            if (own == null) own = menu.slots.stream().map(slot -> new int[] {slot.x, slot.y}).toList();
            menu.slots.forEach(slot -> move(slot, HIDDEN, HIDDEN));
            return;
        }
        if (own != null) for (int i = 0; i < own.size(); i++) move(menu.slots.get(i), own.get(i)[0], own.get(i)[1]);
        own = null;
        List<SessionFrame.MenuSlot> now = session.frame().slots();
        if (shown != frame || now != elements) {
            frame = shown;
            elements = now;
            placements.replaceAll((index, at) -> null);
            for (SessionFrame.MenuSlot slot : now) placements.put(slot.index(), position(shown, slot.element()));
        }
        placements.forEach((index, at) -> {
            if (index < 0 || index >= menu.slots.size()) return;
            Slot slot = menu.slots.get(index);
            if (at != null) move(slot, at[0], at[1]);
            else move(slot, HIDDEN, HIDDEN);
        });
    }

    /** 要素の中央に置く品物の位置。要素が見えないか、品物が切り抜き（スクロールの箱・頁の端）に掛かれば null（Minecraft は品物を切り抜けない）。 */
    private static int @Nullable [] position(FrameSnapshot frame, ElementHandle element) {
        DOMRect box = frame.bounds(element).orElse(null), seen = frame.visibleBounds(element).orElse(null);
        if (box == null || seen == null || seen.getWidth() <= 0 || seen.getHeight() <= 0) return null;
        int x = (int) Math.round(box.getX() + (box.getWidth() - ITEM) / 2), y = (int) Math.round(box.getY() + (box.getHeight() - ITEM) / 2);
        return cut(box.getLeft(), box.getRight(), seen.getLeft(), seen.getRight(), x) || cut(box.getTop(), box.getBottom(), seen.getTop(), seen.getBottom(), y)
                ? null : new int[] {x, y};
    }

    /** 要素（{@code from}〜{@code to}）の見える所（{@code start}〜{@code end}）が切られていて、{@code item} からの品物に掛かるか。 */
    private static boolean cut(double from, double to, double start, double end, int item) {
        return start > from + 0.5 && start > item + 0.5 || end < to - 0.5 && end < item + ITEM - 0.5;
    }

    private static @Nullable Field coordinate(String... names) {
        try {
            for (Field field : Slot.class.getDeclaredFields()) {
                if (field.getType() != int.class || !java.util.List.of(names).contains(field.getName())) continue;
                field.setAccessible(true);
                return field;
            }
        } catch (RuntimeException | LinkageError e) {
            EnderFrameLib.LOGGER.warn("Cannot reach the position of Minecraft's slots", e);
        }
        return null;
    }

    /** 枠を動かす（{@link #restore} で戻る）。 */
    void move(Slot slot, int x, int y) {
        before.putIfAbsent(slot, new int[] {slot.x, slot.y});
        put(slot, x, y);
    }

    /** 画面が表示から外れた: 動かした枠を全て、動かす前の位置へ戻す。 */
    void restore() {
        before.forEach((slot, at) -> put(slot, at[0], at[1]));
        before.clear();
        own = null;
    }

    static void put(Slot slot, int x, int y) {
        try {
            if (SLOT_X != null) SLOT_X.setInt(slot, x);
            if (SLOT_Y != null) SLOT_Y.setInt(slot, y);
        } catch (IllegalAccessException | RuntimeException e) {
            // 失敗すると全ての枠が黙って誤った位置に描かれるので warn で出す
            EnderFrameLib.LOGGER.warn("Failed to set Slot position to ({}, {}); vanilla slots will render at their original positions", x, y, e);
        }
    }
}
