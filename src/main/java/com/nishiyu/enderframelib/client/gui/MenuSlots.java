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
 * メニューの枠（バニラの {@link Slot}）を、ページの枠の要素（{@code data-slot}）の位置へ置く。見えているフレームだけから決め、同じフレームの間は前に
 * 決めた位置を使う（EF3-5。以前は毎フレーム、文書に問い合わせ、枠ごとに祖先の {@code style} の文字を調べた）。
 *
 * <p>位置はページの CSS px で覚え、{@link Slot#x} には GUI の単位で書く。{@link Slot#x} は、ほかの MOD が Minecraft の画面と同じに読む（EF7-4）。</p>
 */
final class MenuSlots {
    /** 見えない枠を置く場所。 */
    private static final int HIDDEN = -10000;
    /** アイテムの大きさ。 */
    static final int ITEM = 16;
    /** 枠の座標は final なので反射で書く。 */
    private static final @Nullable Field SLOT_X = coordinate("x", "xPos"), SLOT_Y = coordinate("y", "yPos");

    private @Nullable FrameSnapshot frame;
    private List<SessionFrame.MenuSlot> elements = List.of();
    /** 枠の番号 → 位置（{x, y}。見えない枠は null）。ページが 1 度も置いていない枠は無い（画面が自分で置く）。 */
    private final Map<Integer, int[]> placements = new HashMap<>();
    /** 枠の位置（ページの CSS px。初めはメニューが決めた位置）。ページが出るまで隠している間も、ここは変えない。 */
    private final Map<Slot, int[]> places = new IdentityHashMap<>();
    /** 画面が動かす前の {@link Slot#x}・{@link Slot#y}。同じメニューを、ほかの画面も使う（Minecraft の持ち物のメニューは、ワールドにいる間ずっと 1 つ）。 */
    private final Map<Slot, int[]> before = new IdentityHashMap<>();

    /**
     * 枠を置く。画面が動かした枠も戻すので、毎フレーム書く。
     *
     * @param waiting ページを、このフレームは描かないか（{@link com.nishiyu.enderframelib.client.SizeWait}）
     * @param scale   ページの 1 CSS px の、GUI の単位での大きさ
     */
    void place(SessionContext session, @Nullable AbstractContainerMenu menu, boolean waiting, float scale) {
        if (menu == null) return;
        FrameSnapshot shown = waiting ? null : session.shownFrame().orElse(null);
        for (Slot slot : menu.slots) before.computeIfAbsent(slot, s -> new int[] {s.x, s.y});
        if (shown == null) { // ページが出ていない: アイテムだけを見せない
            menu.slots.forEach(slot -> put(slot, HIDDEN, HIDDEN));
            return;
        }
        List<SessionFrame.MenuSlot> now = session.frame().slots();
        if (shown != frame || now != elements) {
            frame = shown;
            elements = now;
            placements.replaceAll((index, at) -> null);
            for (SessionFrame.MenuSlot slot : now) placements.put(slot.index(), position(shown, slot.element()));
        }
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            int[] at = placements.containsKey(i) ? placements.get(i) : places.getOrDefault(slot, before.get(slot));
            if (at != null) move(slot, at[0], at[1], scale);
            else move(slot, HIDDEN, HIDDEN, scale);
        }
    }

    /** 要素の中央に置くアイテムの位置。要素が見えないか、アイテムが切り抜き（スクロールのボックス・ページの端）に掛かれば null（Minecraft はアイテムを切り抜けない）。 */
    private static int @Nullable [] position(FrameSnapshot frame, ElementHandle element) {
        DOMRect box = frame.bounds(element).orElse(null), seen = frame.visibleBounds(element).orElse(null);
        if (box == null || seen == null || seen.getWidth() <= 0 || seen.getHeight() <= 0) return null;
        int x = (int) Math.round(box.getX() + (box.getWidth() - ITEM) / 2), y = (int) Math.round(box.getY() + (box.getHeight() - ITEM) / 2);
        return cut(box.getLeft(), box.getRight(), seen.getLeft(), seen.getRight(), x) || cut(box.getTop(), box.getBottom(), seen.getTop(), seen.getBottom(), y)
                ? null : new int[] {x, y};
    }

    /** 要素（{@code from}〜{@code to}）の見える所（{@code start}〜{@code end}）が切られていて、{@code item} からのアイテムに掛かるか。 */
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

    /** 枠を、ページの {@code (x, y)}（CSS px）へ動かす（{@link #restore} で戻る）。 */
    void move(Slot slot, int x, int y, float scale) {
        before.putIfAbsent(slot, new int[] {slot.x, slot.y});
        places.put(slot, new int[] {x, y});
        put(slot, x == HIDDEN ? HIDDEN : Math.round(x * scale), y == HIDDEN ? HIDDEN : Math.round(y * scale));
    }

    /** 枠のアイテムの左上（ページの CSS px）。 */
    float[] at(Slot slot, float scale) {
        int[] at = places.get(slot);
        return at == null || slot.x == HIDDEN ? new float[] {slot.x / scale, slot.y / scale} : new float[] {at[0], at[1]};
    }

    /** ページの点が、枠のアイテムの上か。Minecraft と同じく、周りの 1 つ分も入れる。 */
    boolean over(Slot slot, double webX, double webY, float scale) {
        float[] at = at(slot, scale);
        return webX >= at[0] - 1 && webX < at[0] + ITEM + 1 && webY >= at[1] - 1 && webY < at[1] + ITEM + 1;
    }

    /** 画面が表示から外れた: 動かした枠を全て、動かす前の位置へ戻す。 */
    void restore() {
        before.forEach((slot, at) -> put(slot, at[0], at[1]));
        before.clear();
        places.clear();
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
