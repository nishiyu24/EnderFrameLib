package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;

import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.api.client.TooltipPage;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.devtest.compat.Marks.Box;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * ページが違う場所に出るフレームが 1 つも無いか（EF8-7。{@code place}）。遅れて出るのはよい。ページに目印の色を塗り、毎フレームの画素で、あるべき場所に
 * あるかを見る: 窓の大きさを変える間の HUD・画面・画面の一部と、指すアイテム・値・ページの種類を替える間のツールチップ。
 */
final class PlaceCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int MARK = 0xD01884;
    /** 右下の端の目印。大きさを変えると長い文を折り返し直すので、新しい大きさの絵が出来るまでに何フレームか掛かる。 */
    private static final String EDGE = "<style>body{margin:0;height:100vh;overflow:hidden;font-size:9px;color:#0000}#e{position:fixed;right:0;bottom:0;width:18px;height:18px;background:#d01884}</style>"
            + "<div id='e' data-slot='9'></div>" + "<p>some words to wrap <b>again</b> and again</p>".repeat(1500);

    private PlaceCheck() {}

    static void run() {
        command("gamemode survival @a", "clear @a", "item replace entity @a container.9 with minecraft:diamond_pickaxe[damage=1171]",
                "item replace entity @a container.13 with minecraft:iron_sword[damage=50]", "item replace entity @a container.17 with minecraft:iron_axe[damage=200]");
        edges();
        windows();
        tooltips();
    }

    // ------------------------------------------------------------------ 窓の端

    private static final class Filled extends AbstractEnderScreen {
        Filled() { super(Component.literal("filled"), "place_filled", 0, 0); }

        @Override protected String buildInitialHtml() { return "<style>html{background:#d01884}</style>"; }
    }

    /** 窓いっぱいのページが、どの拡大率と窓の大きさでも、4 つの端の画素まで覆うか（EF14-5）。 */
    private static void edges() {
        int zoom = EnderFrameBuiltInConfig.CURRENT.uiZoomPercent;
        doing(() -> MC.setScreen(new Filled()));
        Box[] seen = new Box[1];
        Set<String> bad = new TreeSet<>();
        int looked = 0;
        try (Marks marks = new Marks(found -> seen[0] = found[0], MARK)) {
            for (int percent : new int[] {100, 125, 150, 175, 200, 225, 300}) {
                EnderFrameBuiltInConfig.CURRENT.uiZoomPercent = percent;
                for (int[] size : new int[][] {{1280, 720}, {1001, 563}, {855, 481}}) {
                    doing(() -> {
                        MC.getWindow().setWindowed(size[0], size[1]);
                        MC.resizeDisplay();
                    });
                    sleep(300);
                    frames(5);
                    int w = MC.getWindow().getWidth(), h = MC.getWindow().getHeight();
                    Box box = on(() -> seen[0]);
                    looked++;
                    if (!new Box(0, 0, w, h).equals(box)) bad.add(percent + "% の " + w + "×" + h + " で " + box);
                }
            }
        }
        EnderFrameBuiltInConfig.CURRENT.uiZoomPercent = zoom;
        doing(() -> {
            MC.setScreen(null);
            MC.getWindow().setWindowed(1280, 720);
        });
        say(bad.isEmpty(), "窓いっぱいのページが端まで覆わない組 %d（見た組 %d）%s", bad.size(), looked, bad.isEmpty() ? "" : " " + bad);
    }

    // ------------------------------------------------------------------ 窓の大きさを変える

    private static final class Full extends AbstractEnderScreen {
        Full() { super(Component.literal("full"), "place_full", 0, 0); }

        @Override protected String buildInitialHtml() { return EDGE; }
    }

    private static final class Bag extends AbstractEnderContainerScreen<InventoryMenu> {
        Bag() { super(MC.player.inventoryMenu, MC.player.getInventory(), Component.literal("bag"), "place_bag"); }

        @Override protected String buildInitialHtml() { return EDGE; }

        /** アイテムの枠が、隠れているか、目印の上にあるか。 */
        boolean slotFits() {
            Slot slot = menu.getSlot(9);
            double mark = 17 * getGuiScaleFactor();
            return slot.x < -1000 || Math.abs(slot.x + mark - getXSize()) <= 1.5 && Math.abs(slot.y + mark - getYSize()) <= 1.5;
        }
    }

    /** 窓の大きさに合わせて、置く所と大きさを決める部品。 */
    private static final class Corner extends Screen {
        EnderPageWidget part;

        Corner() { super(Component.literal("corner")); }

        @Override
        protected void init() {
            int w = width / 3, h = height / 2;
            part = addRenderableWidget(new EnderPageWidget(this, "place_part", width - w - 10, height - h - 10, w, h) {
                @Override protected String buildInitialHtml() { return EDGE; }
            });
        }
    }

    private static void windows() {
        ClientSession hud = on(() -> EnderFrameClientAPI.get().hud(Ui.html(EDGE).session("place_hud")));
        resize("HUD", () -> new double[] {MC.getWindow().getWidth(), MC.getWindow().getHeight()}, () -> true);
        doing(hud::close);
        Full full = on(Full::new);
        doing(() -> MC.setScreen(full));
        resize("ページの画面", () -> corner(full), () -> true);
        Bag bag = on(Bag::new);
        doing(() -> MC.setScreen(bag));
        resize("アイテムの枠のある画面", () -> corner(bag), bag::slotFits);
        Corner corner = on(Corner::new);
        doing(() -> MC.setScreen(corner));
        resize("画面の一部", () -> corner(corner.part), () -> true);
        doing(() -> MC.setScreen(null));
        frames(10);
    }

    /** ページの右下の端（窓の画素）。 */
    private static double[] corner(EnderScreen page) {
        Rect2i at = page.getWebViewportBounds();
        double scale = MC.getWindow().getGuiScale();
        return new double[] {(at.getX() + at.getWidth()) * scale, (at.getY() + at.getHeight()) * scale};
    }

    private static void resize(String name, Supplier<double[]> corner, BooleanSupplier slots) {
        frames(40);
        int[] n = new int[3]; // 出た・出ない・違う場所
        Set<String> bad = new HashSet<>();
        try (Marks marks = new Marks(found -> {
            if (!slots.getAsBoolean()) {
                n[2]++;
                bad.add("アイテムの枠");
            }
            Box box = found[0];
            if (box == null) {
                n[1]++;
                return;
            }
            n[0]++;
            double[] want = corner.get();
            double slack = MC.getWindow().getGuiScale() + 1; // ページの場所は、GUI の単位に丸めてある
            if (Math.abs(box.right() - want[0]) <= slack && Math.abs(box.bottom() - want[1]) <= slack) return;
            n[2]++;
            bad.add(String.format(Locale.ROOT, "%d,%d（正しくは %.0f,%.0f）", box.right(), box.bottom(), want[0], want[1]));
        }, MARK)) {
            for (int[] s : new int[][] {{900, 700}, {1280, 720}, {700, 500}, {1280, 720}, {1000, 500}, {1280, 720}}) {
                doing(() -> MC.getWindow().setWindowed(s[0], s[1]));
                sleep(450);
            }
        }
        say(n[2] == 0 && n[0] > 50, "%s: 窓の大きさを 6 回変える間、違う場所に出たフレーム %d（出た %d、待った %d）%s", name, n[2], n[0], n[1], bad.isEmpty() ? "" : " " + bad);
    }

    // ------------------------------------------------------------------ ツールチップ

    private static final int PICKAXE = 0xC81E3C, SWORD = 0x1E8CD2, AXE = 0x28AA50;
    private static final int[] COLORS = {PICKAXE, SWORD, AXE}, SLOTS = {9, 13, 17};
    private static final String TIP = "<style>body{margin:0;padding:6px}#t{width:{{w}}px;height:{{h}}px;background:{{c}}}</style><div id='t'></div>";

    private static int color(ItemStack stack) { return stack.is(Items.DIAMOND_PICKAXE) ? PICKAXE : stack.is(Items.IRON_SWORD) ? SWORD : stack.is(Items.IRON_AXE) ? AXE : 0; }

    /** ページの幅に足す値（場面が変える）。 */
    private static int wider;

    /** アイテムの種類で色が、耐久値と {@link #wider} で大きさが変わるページ。 */
    private static Map<String, ?> values(ItemStack stack) {
        return Map.of("c", String.format("#%06x", color(stack)), "w", 40 + (stack.getDamageValue() + wider) % 100, "h", 20 + stack.getDamageValue() % 37);
    }

    /** 1 つの場面で見たフレーム。 */
    private static final class Seen {
        int shown, none, wrong, minecraft;
        final Set<String> bad = new HashSet<>();
        /** 出たページのアイテム（色）。1 つも出ないアイテムがあれば、何も確かめていない。 */
        final Set<Integer> items = new HashSet<>();

        void wrong(String how) {
            wrong++;
            if (bad.add(how) && bad.size() == 1) CompatCheck.shot("place-wrong"); // 初めの 1 枚を残す
        }
    }

    private static void tooltips() {
        EnderFrameClientAPI.get().addTemplateSource(id -> id.equals("compat:place") ? TIP : id.equals("compat:place2") ? TIP + "<p>other</p>" : null);
        doing(() -> MC.getWindow().setWindowed(700, 500)); // 右に入り切らず、出る場所が、ページの大きさで変わる
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        frames(40);

        Surfaces.tooltip("compat", stack -> color(stack) != 0, TooltipPage.whole("compat:place").withSize(160, 80).withValues(PlaceCheck::values));
        scene("アイテムを 24 回替える", 24, 8, 3, i -> hover(SLOTS[i % 3], 0, 0));
        // 動くページを描き直す間隔（33 ms）より速く変える
        scene("同じアイテムの値が 2 フレームごとに変わる間に、マウスを動かす", 90, 2, 1, i -> doing(() -> {
            wider = i * 9;
            move(17, i % 7 * 2 - 6, i % 5 * 3 - 6);
        }));
        Surfaces.tooltip("compat2", stack -> stack.is(Items.IRON_SWORD), TooltipPage.whole("compat:place2").withSize(120, 100).withValues(PlaceCheck::values));
        scene("種類の違うページに 16 回替える", 16, 8, 2, i -> hover(SLOTS[i % 2], 0, 0));
        Surfaces.removeTooltip("compat2");

        Surfaces.tooltip("compat", stack -> color(stack) != 0, TooltipPage.within("compat:place").withSize(160, 80).withValues(PlaceCheck::values));
        inside();
        Surfaces.removeTooltip("compat");
        doing(() -> MC.setScreen(null));
        doing(() -> MC.getWindow().setWindowed(1280, 720));
    }

    /** 丸ごとのページ: 指しているアイテムの色で、Minecraft が決めた場所にあるか。 */
    private static void scene(String name, int times, int each, int items, Consumer<Integer> step) {
        hover(11, 0, 0); // 空の枠から始める
        frames(20);
        Seen seen = new Seen();
        Consumer<RenderTooltipEvent.Pre> plain = event -> { if (!event.isCanceled()) seen.minecraft++; };
        doing(() -> NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderTooltipEvent.Pre.class, plain));
        try (Marks marks = new Marks(found -> {
            Box box = theOne(found, seen);
            if (box == null) return;
            double scale = MC.getWindow().getGuiScale();
            int w = (int) Math.round((box.right() - box.left()) / scale), h = (int) Math.round((box.bottom() - box.top()) / scale);
            int[] mouse = mouse();
            var want = DefaultTooltipPositioner.INSTANCE.positionTooltip(MC.getWindow().getGuiScaledWidth(), MC.getWindow().getGuiScaledHeight(), mouse[0], mouse[1], w, h);
            if (Math.abs(box.left() - want.x() * scale) > 1.5 || Math.abs(box.top() - want.y() * scale) > 1.5) {
                seen.wrong(String.format(Locale.ROOT, "%d,%d（正しくは %.0f,%.0f）", box.left(), box.top(), want.x() * scale, want.y() * scale));
            }
        }, COLORS)) {
            for (int i = 0; i < times; i++) {
                step.accept(i);
                frames(each);
            }
        }
        doing(() -> NeoForge.EVENT_BUS.unregister(plain));
        say(seen.wrong == 0 && seen.minecraft == 0 && seen.shown > times * each * 3 / 8 && seen.items.size() == items, "ツールチップ・%s: 違う場所か違うアイテムのフレーム %d（%d 品が出た %d、待った %d、Minecraft の枠 %d）%s", name,
                seen.wrong, seen.items.size(), seen.shown, seen.none, seen.minecraft, seen.bad.isEmpty() ? "" : " " + seen.bad);
    }

    /** 指しているアイテムの色の四角（出ていなければ null。違うアイテムの色も出ていれば、違うと数える）。 */
    private static Box theOne(Box[] found, Seen seen) {
        Slot slot = MC.screen instanceof InventoryScreen screen ? screen.getSlotUnderMouse() : null;
        int color = slot == null ? 0 : color(slot.getItem());
        Box box = null;
        for (int i = 0; i < COLORS.length; i++) {
            if (found[i] == null) continue;
            if (COLORS[i] == color) box = found[i];
            else seen.wrong("違うアイテム");
        }
        if (box == null) seen.none++;
        else {
            seen.shown++;
            seen.items.add(color);
        }
        return box;
    }

    /** 中に足すページ: 出てから場所が動かず、ページの無い Minecraft のツールチップが先に出ないか。 */
    private static void inside() {
        Seen seen = new Seen();
        Set<Box> places = new HashSet<>();
        boolean[] drawn = new boolean[1];
        Consumer<RenderTooltipEvent.Pre> plain = event -> drawn[0] = !event.isCanceled();
        doing(() -> NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderTooltipEvent.Pre.class, plain));
        try (Marks marks = new Marks(found -> {
            Box box = theOne(found, seen);
            if (box != null && places.add(box) && places.size() > 1) seen.wrong("動いた " + places);
            if (box == null && drawn[0]) seen.wrong("ページの無いツールチップ");
            drawn[0] = false;
        }, COLORS)) {
            for (int i = 0; i < 18; i++) {
                int slot = SLOTS[i % 3];
                doing(() -> {
                    places.clear();
                    move(slot, 0, 0);
                });
                frames(12);
            }
        }
        doing(() -> NeoForge.EVENT_BUS.unregister(plain));
        say(seen.wrong == 0 && seen.shown > 60 && seen.items.size() == 3, "Minecraft のツールチップの中のページ: 行が動いたか、違うアイテムのフレーム %d（%d 品が出た %d、待った %d）%s", seen.wrong, seen.items.size(), seen.shown, seen.none,
                seen.bad.isEmpty() ? "" : " " + List.copyOf(seen.bad));
    }

    private static int[] mouse() {
        var window = MC.getWindow();
        return new int[] {(int) (MC.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth()),
                (int) (MC.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight())};
    }

    /** 持ち物の画面の枠 {@code slot} を指す（真ん中からのずれは GUI の単位）。 */
    static void hover(int slot, int dx, int dy) { doing(() -> move(slot, dx, dy)); }

    private static void move(int slot, int dx, int dy) {
        InventoryScreen screen = (InventoryScreen) MC.screen;
        Slot on = screen.getMenu().getSlot(slot);
        com.nishiyu.enderframelib.devtools.game.OsInput.move(screen.getGuiLeft() + on.x + 8 + dx, screen.getGuiTop() + on.y + 8 + dy);
    }
}
