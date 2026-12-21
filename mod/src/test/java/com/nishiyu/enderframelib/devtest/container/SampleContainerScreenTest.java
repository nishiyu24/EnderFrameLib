package com.nishiyu.enderframelib.devtest.container;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.gui.WebRecipeViewerBridge;
import com.nishiyu.enderframelib.client.gui.WebRecipeViewerBridge.GhostDropTarget;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Element;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import sun.misc.Unsafe;

/**
 * コンテナとゴーストの品物の見本（devTest の {@link SampleContainer}。M6f-7H-7）を頭の無いまま開き、MOD のコンテナ画面
 * （{@code AbstractEnderContainerScreen}）とレシピビューアの橋（{@code WebRecipeViewerBridge}）を確かめる: 頁の 45 枠へ品物の枠を置き、
 * 描く位置・入力の位置・レシピビューアに渡す外形が倍率の掛かった画面で一致し、ゴーストの品物を受けて頁へ写す。
 *
 * <p>試験の JVM では Minecraft の品物のレジストリを初期化できない（NeoForge の起動の外）ので、品物は名前で渡し、名前と品物の
 * 間の解決（{@code ItemStack} ⇔ {@code minecraft:…}）はゲームの中で確かめる（{@code mod/docs/TEST_SPEC_CONTAINER_IME.html}）。</p>
 */
@ExtendWith(MinecraftTestBootstrap.class)
public class SampleContainerScreenTest {
    private static final String SESSION = "devtest_container_test";
    /** GUI の座標の画面の大きさ（頁 320×200 を 1 以外の倍率で描く）。 */
    static final int SCREEN_W = 640, SCREEN_H = 360;

    private final AtomicReference<WebActionC2SPacket> sent = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        ClientScreenInteractionManager.setServerActionSender(sent::set);
        ClientWebManager.clearSession(SESSION);
    }

    @AfterEach
    void tearDown() {
        ClientScreenInteractionManager.setServerActionSender(null);
        ClientWebManager.clearSession(SESSION);
    }

    /** 試験から画面の中を読む口。 */
    static final class Probe extends SampleContainerScreen {
        Probe(SampleMenu menu, Inventory inventory) {
            super(menu, inventory, Component.literal("sample"), SESSION);
        }

        /** Minecraft が窓の大きさを決めて {@code init} を呼ぶのと同じ。 */
        void open(int w, int h) {
            this.width = w;
            this.height = h;
            init();
        }

        int left() { return leftPos; }

        int top() { return topPos; }

        float scale() { return guiScaleFactor; }

        /** バニラが枠を描く画面の位置（{@code render} は leftPos・topPos を中心に倍率を掛けてから枠を leftPos + x に描く）。 */
        double[] drawnSlot(Slot slot) {
            return new double[]{leftPos + slot.x * guiScaleFactor, topPos + slot.y * guiScaleFactor};
        }

        /** レシピビューアが名前 {@code id} の品物を的 {@code target} に落とした（品物への解決は Minecraft のレジストリが要るので後）。 */
        void dropGhost(String target, String id) {
            acceptGhostResource(target, false, id, null);
        }

        double webX(double x) { return toWebX(x); }

        double webY(double y) { return toWebY(y); }

        /** 画面の点 (x, y) の押下でバニラが選ぶ枠か（{@code mouseClicked} が渡す枠の座標で判定する）。 */
        boolean hovers(Slot slot, double x, double y) {
            return isHovering(slot.x, slot.y, 16, 16, toSlotSpaceX(x), toSlotSpaceY(y));
        }
    }

    private static Inventory inventory() throws ReflectiveOperationException {
        Field f = Unsafe.class.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        Inventory inventory = (Inventory) ((Unsafe) f.get(null)).allocateInstance(Inventory.class);
        Field items = Inventory.class.getDeclaredField("items");
        items.setAccessible(true);
        items.set(inventory, NonNullList.withSize(36, ItemStack.EMPTY));
        return inventory;
    }

    private Probe openScreen() throws ReflectiveOperationException {
        Inventory inventory = inventory();
        SampleMenu menu = new SampleMenu(null, 1, inventory, new SimpleContainer(SampleMenu.BOX_SLOTS));
        Probe screen = new Probe(menu, inventory);
        screen.open(SCREEN_W, SCREEN_H);
        SessionContext session = ClientWebManager.getSession(SESSION);
        assertNotNull(session, "見本の頁のセッションが無い");
        SessionTesting.step(session);
        screen.reloadWebUI(); // 組んだ後の箱で枠を置き直す（画面は描くたびに置き直す）
        SessionTesting.step(session);
        return screen;
    }

    private static DOMRect rect(SessionContext session, String selector) {
        return SessionTesting.read(session, () -> {
            Element el = session.dom().querySelector(selector);
            assertNotNull(el, "頁に " + selector + " が無い");
            return el.getBoundingClientRect();
        });
    }

    private static boolean inside(Rect2i r, double x, double y) {
        return x >= r.getX() - 0.5 && y >= r.getY() - 0.5 && x <= r.getX() + r.getWidth() + 0.5 && y <= r.getY() + r.getHeight() + 0.5;
    }

    @Test
    void everySlotIsPlacedOnItsFrameWhereItIsDrawnAndClicked() throws ReflectiveOperationException {
        Probe screen = openScreen();
        SessionContext session = ClientWebManager.getSession(SESSION);
        assertTrue(Math.abs(screen.scale() - 1f) > 0.1f, "倍率 1 では原点のずれが見えない: " + screen.scale());
        List<String> bad = new ArrayList<>();
        for (Slot slot : screen.getMenu().slots) {
            DOMRect box = rect(session, "[data-slot=\"" + slot.index + "\"]");
            Rect2i frame = screen.toScreenRect((int) Math.round(box.getX()), (int) Math.round(box.getY()),
                    (int) Math.round(box.getWidth()), (int) Math.round(box.getHeight()));
            double[] drawn = screen.drawnSlot(slot);
            double size = 16 * screen.scale();
            double cx = drawn[0] + size / 2, cy = drawn[1] + size / 2;
            if (!inside(frame, drawn[0], drawn[1]) || !inside(frame, drawn[0] + size, drawn[1] + size)) {
                bad.add(slot.index + ": 枠 " + frame + " の外に描く (" + drawn[0] + ", " + drawn[1] + ")");
            }
            if (!screen.hovers(slot, cx, cy)) bad.add(slot.index + ": 描いた所 (" + cx + ", " + cy + ") の押下が枠に当たらない");
        }
        assertEquals(List.of(), bad, "品物の枠が頁の枠（data-slot）・押下の位置とずれる（左 " + screen.left() + "・倍率 " + screen.scale() + "）");
    }

    /**
     * 品物の枠は頁の上に描くので、枠の上の押下は枠（バニラのコンテナ画面）へ渡し、頁へは渡さない。頁は全面を塗るので、頁へ先に渡すと
     * 押下は全て「描いた所の上」として頁が使い、品物を 1 つも動かせなかった（ゲームの中で見つけた）。枠の外の押下は頁が使う。
     */
    @Test
    void aPressOnASlotGoesToTheSlotAndNotToThePage() throws ReflectiveOperationException {
        Probe screen = openScreen();
        SessionContext session = ClientWebManager.getSession(SESSION);
        List<String> seen = new ArrayList<>();
        SessionTesting.read(session, () -> {
            session.dom().getElementsByTagName("body").item(0).addEventListener("pointerdown", e -> {
                Element target = (Element) e.getTarget();
                seen.add(target.hasAttribute("data-slot") ? "slot " + target.getAttribute("data-slot") : "#" + target.getId());
            }, null);
            return null;
        });
        Slot slot = screen.getMenu().slots.get(38);
        double[] drawn = screen.drawnSlot(slot);
        double cx = drawn[0] + 8 * screen.scale(), cy = drawn[1] + 8 * screen.scale();
        boolean reachedVanilla = false;
        try {
            screen.mouseClicked(cx, cy, 0);
        } catch (NullPointerException vanillaNeedsTheGame) { // バニラの押下は Minecraft を読む（試験に無い）: そこまで来た
            reachedVanilla = true;
        }
        SessionTesting.step(session);
        screen.mouseReleased(cx, cy, 0);
        SessionTesting.step(session);
        assertTrue(reachedVanilla, "枠の上の押下がバニラの枠の処理へ届かない");
        assertEquals(List.of(), seen, "枠の上の押下を頁へも渡した");

        DOMRect title = rect(session, "#title");
        Rect2i t = screen.toScreenRect((int) Math.round(title.getX()), (int) Math.round(title.getY()),
                (int) Math.round(title.getWidth()), (int) Math.round(title.getHeight()));
        assertTrue(screen.mouseClicked(t.getX() + 2, t.getY() + 2, 0), "枠の外の押下は頁が使う");
        SessionTesting.step(session);
        screen.mouseReleased(t.getX() + 2, t.getY() + 2, 0);
        SessionTesting.step(session);
        assertEquals(List.of("#title"), seen, "枠の外の押下は頁へ渡す");
    }

    @Test
    void theRecipeViewerSeesTheGhostTargetsAndTheWholePage() throws ReflectiveOperationException {
        Probe screen = openScreen();
        SessionContext session = ClientWebManager.getSession(SESSION);
        List<GhostDropTarget> targets = screen.getGhostTargets();
        assertEquals(List.of("filter-0", "filter-1", "filter-2"), targets.stream().map(GhostDropTarget::elementId).toList());
        for (GhostDropTarget t : targets) {
            DOMRect box = rect(session, "#" + t.elementId());
            Rect2i want = screen.toScreenRect((int) Math.round(box.getX()), (int) Math.round(box.getY()),
                    (int) Math.round(box.getWidth()), (int) Math.round(box.getHeight()));
            assertEquals(List.of(want.getX(), want.getY(), want.getWidth(), want.getHeight()),
                    List.of(t.screenBounds().getX(), t.screenBounds().getY(), t.screenBounds().getWidth(), t.screenBounds().getHeight()), t.elementId());
        }
        // 品物の一覧を置かない領域: 大きさの決まった画面は描いた頁の全体（バニラの imageWidth は枠の座標の幅で、倍率を掛けた幅と違う）
        Rect2i page = screen.getWebViewportBounds();
        assertTrue(screen.getWebExclusionZones().stream().anyMatch(z -> z.getX() <= page.getX() && z.getY() <= page.getY()
                && z.getX() + z.getWidth() >= page.getX() + page.getWidth() && z.getY() + z.getHeight() >= page.getY() + page.getHeight()),
                "除外領域が頁の全体を覆わない: " + screen.getWebExclusionZones() + " / 頁 " + page);
    }

    @Test
    void aDroppedGhostItemIsWrittenToThePageAndTheServer() throws ReflectiveOperationException {
        Probe screen = openScreen();
        SessionContext session = ClientWebManager.getSession(SESSION);
        screen.dropGhost("filter-1", "minecraft:redstone");
        screen.state.syncToDom();
        SessionTesting.step(session);
        assertEquals("minecraft:redstone", SessionTesting.read(session, () -> session.dom().getElementById("filter-1").getAttribute("data-ghost-item")));
        assertEquals("minecraft:redstone", screen.state.get("filter1"), "data-model の値");
        assertEquals("minecraft:redstone", SessionTesting.read(session, () -> session.dom().getElementById("picked-1").getTextContent()), "data-bind の表示");
        assertEquals(1, session.frame().ghosts().size(), "重ね描きするゴーストの品物");
        WebActionC2SPacket action = sent.get();
        assertNotNull(action, "サーバーへの通知");
        assertEquals(List.of(SESSION, "ghost_drop:filter-1", "minecraft:redstone"),
                List.of(action.sessionId(), action.payload().getString("ActionName"), action.payload().getString("Value")));
    }

    @Test
    void theItemUnderThePointerIsAskedFromThePage() throws ReflectiveOperationException {
        Probe screen = openScreen();
        SessionContext session = ClientWebManager.getSession(SESSION);
        DOMRect img = rect(session, "#lookup");
        Rect2i r = screen.toScreenRect((int) Math.round(img.getX()), (int) Math.round(img.getY()),
                (int) Math.round(img.getWidth()), (int) Math.round(img.getHeight()));
        double cx = r.getX() + r.getWidth() / 2.0, cy = r.getY() + r.getHeight() / 2.0;
        assertEquals(List.of("item:minecraft:diamond", "item:minecraft:diamond"),
                WebRecipeViewerBridge.ingredientSpecsAt(SESSION, screen.webX(cx), screen.webY(cy)), "画像の src と data-item");
        DOMRect title = rect(session, "#title");
        Rect2i t = screen.toScreenRect((int) Math.round(title.getX()), (int) Math.round(title.getY()), 4, 4);
        assertEquals(List.of(), WebRecipeViewerBridge.ingredientSpecsAt(SESSION, screen.webX(t.getX() + 1), screen.webY(t.getY() + 1)), "品物の無い所");
    }
}
