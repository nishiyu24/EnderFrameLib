package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

/** メニューの枠をページの要素の位置へ置く {@link MenuSlots}（EF3-5）。 */
class MenuSlotsTest {
    private static final List<Integer> HIDDEN = List.of(-10000, -10000);

    private static final class Menu extends AbstractContainerMenu {
        Menu(int count) {
            super(null, 0);
            for (int i = 0; i < count; i++) addSlot(new Slot(new SimpleContainer(count), i, 0, 0));
        }

        List<Integer> at(int slot) { return List.of(slots.get(slot).x, slots.get(slot).y); }

        @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

        @Override public boolean stillValid(Player player) { return true; }
    }

    private static void page(String html, int slots, BiConsumer<SessionContext, Menu> test) {
        SessionContext session = ClientWebManager.getOrCreateSession("menu_slots");
        try {
            session.loadLocalHtml("<style>body{margin:0}[data-slot]{width:18px;height:18px}</style>" + html, 200, 200);
            test.accept(session, new Menu(slots));
        } finally {
            ClientWebManager.clearSession("menu_slots");
        }
    }

    /** 1 フレーム進めて枠を置く。 */
    private static void next(MenuSlots slots, SessionContext session, Menu menu) {
        SessionTesting.step(session);
        slots.place(session, menu, false, 1f);
    }

    @Test
    void slotsFollowTheShownFrameAndNotTheDocument() {
        page("<div id=a data-slot=0></div>", 1, (session, menu) -> {
            MenuSlots slots = new MenuSlots();
            next(slots, session, menu);
            assertEquals(List.of(1, 1), menu.at(0), "背景の無い枠も置く");
            session.dom().getElementById("a").setAttribute("style", "margin-left:50px");
            slots.place(session, menu, false, 1f);
            assertEquals(List.of(1, 1), menu.at(0), "まだ見せていない変更には合わせない（文書に問い合わせない）");
            next(slots, session, menu);
            assertEquals(List.of(51, 1), menu.at(0));
        });
    }

    /** 画面とワールドの両方に出すページは、どちらかが追加の出力になる。そこへ描いても、ビューの「最後に描いたフレーム」は進まない。 */
    @Test
    void aFrameDrawnToAnotherOutputIsFollowedToo() {
        page("<div id=a data-slot=0></div>", 1, (session, menu) -> {
            MenuSlots slots = new MenuSlots();
            next(slots, session, menu);
            session.view().render(session.frame().committed(), session.nowMs());
            session.dom().getElementById("a").setAttribute("style", "margin-left:50px");
            next(slots, session, menu);
            assertEquals(List.of(51, 1), menu.at(0));
            assertEquals("a", session.input().hitAt(60, 5).map(hit -> SessionTesting.read(session,
                    () -> session.view().elements().resolve(hit.element()).orElseThrow().getId())).orElse(""), "当たりも同じフレームで決める");
        });
    }

    @Test
    void slotsThatAScrollBoxCutsAreHidden() {
        page("<div id=box style='height:40px;overflow:auto'>" + "<div data-slot=0></div><div data-slot=1></div><div data-slot=2></div><div data-slot=3></div></div>",
                4, (session, menu) -> {
            MenuSlots slots = new MenuSlots();
            next(slots, session, menu);
            assertEquals(List.of(1, 19), menu.at(1));
            assertEquals(HIDDEN, menu.at(2), "下の端で切れている");
            assertEquals(HIDDEN, menu.at(3), "箱の外");
            session.dom().getElementById("box").setScrollTop(32);
            next(slots, session, menu);
            assertEquals(HIDDEN, menu.at(0));
            assertEquals(HIDDEN, menu.at(1));
            assertEquals(List.of(1, 5), menu.at(2));
            assertEquals(List.of(1, 23), menu.at(3));
        });
    }

    @Test
    void anItemLargerThanItsElementIsNotCut() {
        page("<div data-slot=0 style='width:10px;height:10px;margin:20px'></div>", 1, (session, menu) -> {
            next(new MenuSlots(), session, menu);
            assertEquals(List.of(17, 17), menu.at(0));
        });
    }

    @Test
    void slotsWithoutAShownElementAreHidden() {
        page("<style>.off{display:none}</style><div id=a data-slot=0></div><div hidden><div data-slot=1></div></div>"
                + "<details><summary>x</summary><div data-slot=2></div></details><div class=off><div data-slot=3></div></div>", 5, (session, menu) -> {
            MenuSlots slots = new MenuSlots();
            next(slots, session, menu);
            assertEquals(List.of(1, 1), menu.at(0));
            for (int i = 1; i <= 3; i++) assertEquals(HIDDEN, menu.at(i), "見えない枠 " + i);
            assertEquals(List.of(0, 0), menu.at(4), "要素の無い枠は、画面が自分で置く");
            session.dom().getElementById("a").remove();
            next(slots, session, menu);
            assertEquals(HIDDEN, menu.at(0), "要素を外した枠は、元の所に残らない");
        });
    }

    /** ページが出る前に枠を置くと、アイテムだけが左上の角に重なって見えた。 */
    @Test
    void slotsWaitForThePage() {
        SessionContext session = ClientWebManager.getOrCreateSession("menu_slots");
        try {
            Menu menu = new Menu(2);
            MenuSlots.put(menu.slots.get(1), 5, 7);
            MenuSlots slots = new MenuSlots();
            slots.place(session, menu, false, 1f);
            slots.place(session, menu, false, 1f);
            assertEquals(HIDDEN, menu.at(0));
            assertEquals(HIDDEN, menu.at(1));
            session.loadLocalHtml("<body style='margin:0'><div data-slot=0 style='width:18px;height:18px'></div>", 200, 200);
            next(slots, session, menu);
            assertEquals(List.of(1, 1), menu.at(0));
            assertEquals(List.of(5, 7), menu.at(1), "要素の無い枠は、メニューが決めた所へ戻す");
        } finally {
            ClientWebManager.clearSession("menu_slots");
        }
    }

    /** 窓の大きさを変えた直後はページを描かない。アイテムだけを、前の窓の場所に残さない（EF8-7）。 */
    @Test
    void slotsHideWhileThePageWaitsForItsNewSize() {
        page("<div data-slot=0 style='margin-left:100px'></div>", 2, (session, menu) -> {
            MenuSlots.put(menu.slots.get(1), 5, 7);
            MenuSlots slots = new MenuSlots();
            next(slots, session, menu);
            assertEquals(List.of(101, 1), menu.at(0));
            slots.place(session, menu, true, 1f);
            assertEquals(HIDDEN, menu.at(0));
            assertEquals(HIDDEN, menu.at(1));
            next(slots, session, menu);
            assertEquals(List.of(101, 1), menu.at(0));
            assertEquals(List.of(5, 7), menu.at(1), "要素の無い枠は、元の所へ戻す");
        });
    }

    @Test
    void aSlotCanMoveToAnotherElement() {
        page("<div id=a data-slot=0></div><div id=b></div>", 1, (session, menu) -> {
            MenuSlots slots = new MenuSlots();
            next(slots, session, menu);
            session.dom().getElementById("a").removeAttribute("data-slot");
            session.dom().getElementById("b").setAttribute("data-slot", "0");
            next(slots, session, menu);
            assertEquals(List.of(1, 1), menu.at(0));
            session.dom().getElementById("b").setAttribute("data-slot", "7");
            next(slots, session, menu);
            assertEquals(HIDDEN, menu.at(0), "メニューに無い番号は無視する");
        });
    }
}
