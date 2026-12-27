package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.NodeList;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * メニューの枠（バニラの {@link Slot}）を、頁の枠の要素（{@code data-slot}）の位置へ置く。位置を決めるのは論理のスレッド（DOM と箱を読む）で、
 * Minecraft のスレッドは決まった位置を枠へ書くだけ（M3f-9b）。
 */
final class MenuSlots {
    /** 見えない枠を置く場所。 */
    private static final int HIDDEN = -10000;
    /** 枠の座標は final なので反射で書く。 */
    private static final @Nullable Field SLOT_X = coordinate("x", "xPos"), SLOT_Y = coordinate("y", "yPos");

    /** 最後に決めた、枠の番号ごとの位置（{x, y}。見えない枠は null）。 */
    private volatile Map<Integer, int[]> placements = Map.of();

    /** 枠を置く。すぐ答えられなければ前に決めた位置へ。 */
    void place(SessionContext session, @Nullable AbstractContainerMenu menu) {
        if (menu == null || menu.slots.isEmpty()) return;
        int count = menu.slots.size();
        Map<Integer, int[]> decided = session.answer(() -> placements = decide(session, count), () -> placements);
        decided.forEach((index, at) -> {
            Slot slot = menu.slots.get(index);
            if (at != null) move(slot, at[0], at[1]);
            else move(slot, HIDDEN, HIDDEN);
        });
    }

    /** 枠の位置を決める（論理のスレッド。番号が {@code count} の外の枠は無視する）。 */
    private static Map<Integer, int[]> decide(SessionContext session, int count) {
        if (!session.hasDocument()) return Map.of();
        Map<Integer, int[]> out = new HashMap<>();
        elements(session.dom()).forEach((index, el) -> {
            if (index < 0 || index >= count) return;
            DOMRect box = el.getBoundingClientRect();
            boolean shown = box != null && box.getWidth() > 0 && box.getHeight() > 0 && isVisible(el);
            out.put(index, !shown ? null : new int[] {
                    (int) Math.round(box.getX() + (box.getWidth() - 16.0) / 2.0),
                    (int) Math.round(box.getY() + (box.getHeight() - 16.0) / 2.0)});
        });
        return out;
    }

    /** 枠の番号 → 要素（{@code data-slot}、または {@code <slot>} の {@code index}・{@code id}。後に出たものが勝つ。M6f-7E）。 */
    private static Map<Integer, Element> elements(Document doc) {
        Map<Integer, Element> out = new HashMap<>();
        NodeList found = doc.querySelectorAll("[data-slot], slot");
        for (int i = 0, n = found.getLength(); i < n; i++) {
            if (!(found.item(i) instanceof Element el)) continue;
            String index = el.getAttribute("data-slot");
            if (index == null && "slot".equals(el.getLocalName())) {
                index = el.hasAttribute("index") ? el.getAttribute("index") : el.getAttribute("id");
            }
            if (index == null) continue;
            try {
                out.put(Integer.parseInt(index.trim()), el);
            } catch (NumberFormatException ignored) {
                // 番号でない枠は置かない
            }
        }
        return out;
    }

    private static boolean isVisible(Element el) {
        for (Element cur = el; cur != null; cur = cur.getParentElement()) {
            if (cur.hasAttribute("hidden")) return false;
            Element parent = cur.getParentElement();
            if (parent != null && "details".equals(parent.getLocalName()) && !parent.hasAttribute("open") && !"summary".equals(cur.getLocalName())) {
                return false;
            }
            String style = cur.hasAttribute("style") ? cur.getAttribute("style") : "";
            if (style.replaceAll("\\s+", "").toLowerCase(Locale.ROOT).contains("display:none")) return false;
        }
        return true;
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

    static void move(Slot slot, int x, int y) {
        try {
            if (SLOT_X != null) SLOT_X.setInt(slot, x);
            if (SLOT_Y != null) SLOT_Y.setInt(slot, y);
        } catch (IllegalAccessException | RuntimeException e) {
            // 失敗すると全ての枠が黙って誤った位置に描かれるので warn で出す
            EnderFrameLib.LOGGER.warn("Failed to set Slot position to ({}, {}); vanilla slots will render at their original positions", x, y, e);
        }
    }
}
