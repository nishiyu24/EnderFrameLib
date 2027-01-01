package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.key;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.at;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.click;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.move;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.press;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.read;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.text;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.type;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.client.EnderPageWidget;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.UiScreen;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.ProblemLines;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.devtest.container.SampleContainerScreen;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * レシピを見る MOD と一緒の確認（{@code compat.check=viewer}。JEI・EMI・REI のどれか 1 つを入れる。EF7-2・EF7-5）。プレイヤーと同じ操作で見るので、
 * どの MOD でも同じに流せる。
 */
final class ViewerCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String FIELD = "#ime-field", SLOT = "[data-slot='9']", LOOKUP = "#lookup", COVER = "position:fixed;left:0;top:0;width:100vw;height:100vh;background:#ff00ff;z-index:99999";

    /** 1 色のページ（上に何かが重なれば、画素の色で分かる）。 */
    private static final class Plain extends EnderPageWidget {
        Plain(Screen screen, String id, int x, int y) { super(screen, id, x, y, 130, 90); }

        @Override protected String buildInitialHtml() { return "<div style='" + COVER + "'></div>"; }

        @Override protected void registerWebActions() {}
    }

    private ViewerCheck() {}

    static void run() {
        command("clear @a", "recipe give @a *");
        MC.execute(() -> MC.player.connection.sendCommand("efdev container"));
        if (!until(() -> MC.screen instanceof SampleContainerScreen && at(LOOKUP) != null, 10_000)) {
            say(false, "サンプルのコンテナが開かない");
            return;
        }
        SampleContainerScreen box = (SampleContainerScreen) MC.screen;
        doing(() -> box.support().setMarginRatio(0.6f)); // 横に一覧を置く幅を残す
        frames(120);
        around(box);
        command("item replace entity @a container.9 with minecraft:chest 40");
        until(() -> on(() -> box.getMenu().getSlot(9).hasItem()), 5000);
        recipe(box);
        typing(box);
        pageItem(box);
        dropping(box);
        OtherViewer other = OtherViewer.loaded();
        if (other != null) searching(box, other);
        if (other != null) fluid(box, other);
        doing(() -> MC.player.closeContainer());
        until(() -> MC.screen == null, 5000);
        serverPage();
        command("clear @a", "gamemode survival @a"); // クリエイティブでは、別の画面に替わる
        until(() -> on(() -> !MC.player.hasInfiniteMaterials()), 5000);
        inventory();
        command("gamemode creative @a");
    }

    private static void around(SampleContainerScreen box) {
        read(s -> {
            Element cover = s.dom().createElement("div");
            cover.setAttribute("id", "cover");
            cover.setAttribute("style", COVER);
            s.dom().getBody().appendChild(cover);
            return "";
        }, "");
        move(new double[] {1, 1});
        frames(10);
        Rect2i page = box.getWebViewportBounds();
        say(on(() -> brightRightOf(page)) > 200, "一覧のアイテムが、ページの右に描かれている");
        int over = on(() -> covered(page));
        say(over == 0, "コンテナのページに、一覧が重ならない（重なった画素 %d、ページのエラー %s）", over, wrong()); // エラーの数の札も、ページに重なる
        shot("viewer-container");
        read(s -> {
            s.element("cover").remove();
            return "";
        }, "");
        frames(5);
    }

    /** ページより右、知らせの板より下の、明るい画素の数（画面の背景は暗いので、アイテムの絵だけが明るい）。 */
    static int brightRightOf(Rect2i page) {
        double scale = MC.getWindow().getGuiScale();
        int found = 0;
        try (var image = Picture.take()) {
            for (int y = image.getHeight() * 2 / 5; y < image.getHeight() * 4 / 5; y++) {
                for (int x = (int) ((page.getX() + page.getWidth() + 4) * scale); x < image.getWidth(); x++) {
                    int c = Picture.abgr(image, x, y);
                    if (Math.max(c & 255, Math.max(c >> 8 & 255, c >> 16 & 255)) > 150) found++;
                }
            }
        }
        return found;
    }

    /** 開いているページのエラー。 */
    private static List<String> wrong() {
        List<String> all = new ArrayList<>();
        for (SessionContext session : List.copyOf(ClientWebManager.sessions())) {
            OpenPage page = new OpenPage(session);
            page.check().join().with(page.happened()).forEach(problem -> all.add(ProblemLines.plain(problem)));
        }
        return all;
    }

    /** 1 色のページの範囲の、色の違う画素の数。 */
    private static int covered(Rect2i page) {
        double scale = MC.getWindow().getGuiScale();
        int found = 0;
        try (var image = Picture.take()) {
            for (int y = (int) (page.getY() * scale) + 2; y < (page.getY() + page.getHeight()) * scale - 2; y++) {
                for (int x = (int) (page.getX() * scale) + 2; x < (page.getX() + page.getWidth()) * scale - 2; x++) if ((Picture.abgr(image, x, y) & 0xFFFFFF) != 0xFF00FF) found++;
            }
        }
        return found;
    }

    /** 枠のアイテムからレシピを開いて、Esc で戻る。 */
    private static void recipe(SampleContainerScreen box) {
        read(s -> {
            ((HTMLInputElement) s.dom().querySelector(FIELD)).setValue("kept");
            return "";
        }, "");
        move(at(SLOT));
        frames(5);
        press(InputConstants.KEY_R, (char) 0);
        boolean left = until(() -> MC.screen != box, 3000);
        say(left && MC.screen != null, "枠のアイテムの上で R を押すと、レシピが開く: %s", MC.screen == null ? "無し" : MC.screen.getClass().getName());
        if (!left) return;
        shot("viewer-recipe");
        sleep(7000); // 隠れた画面を片付ける時間（5 秒）より長く見る
        say(on(() -> MC.player.containerMenu == box.getMenu()), "レシピを見ている間も、コンテナは開いたまま");
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> MC.screen == box, 5000), "Esc でページの画面へ戻る（%s）", MC.screen == null ? "無し" : MC.screen.getClass().getName());
        frames(10);
        say("kept".equals(typed()), "戻ると、ページの欄の文字がそのまま（「%s」）", typed());
        shot("viewer-back");
        byCode(box, true);
    }

    /** コードから開く（{@code showRecipes}。EF14-1）。開いたかどうかの答えも合う。 */
    private static void byCode(Screen screen, boolean opens) {
        boolean said = on(() -> EnderFrameClientAPI.get().showRecipes("minecraft:chest"));
        boolean left = until(() -> MC.screen != screen, opens ? 3000 : 700);
        say(said == opens && left == opens && MC.screen != null, "コードから開くと、%s: %s", opens ? "レシピが開く" : "何も起きない", MC.screen == null ? "無し" : MC.screen.getClass().getName());
        if (!left) return;
        doing(() -> key(InputConstants.KEY_ESCAPE));
        say(until(() -> MC.screen == screen, 5000), "Esc で元の画面へ戻る");
        frames(10);
    }

    private static void typing(SampleContainerScreen box) {
        empty();
        click(at(FIELD));
        move(at(SLOT));
        type("ruaq1f");
        boolean stayed = !until(() -> MC.screen != box, 700);
        ItemStack slot = on(() -> box.getMenu().getSlot(9).getItem().copy());
        say(stayed && slot.getCount() == 40 && "ruaq1f".equals(typed()), "アイテムの枠の上でページの欄に打っても、字を取られず、アイテムも動かない（「%s」、枠 %s、画面 %s）", typed(), slot, MC.screen == null ? "無し" : MC.screen.getClass().getSimpleName());
        if (!stayed) {
            doing(() -> key(InputConstants.KEY_ESCAPE));
            until(() -> MC.screen == box, 5000);
        }
        empty();
    }

    private static void pageItem(SampleContainerScreen box) {
        move(at(LOOKUP));
        frames(5);
        press(InputConstants.KEY_R, (char) 0);
        boolean left = until(() -> MC.screen != box, 2000);
        say(left && MC.screen != null, "ページのアイテムの上で R を押すと、レシピが開く: %s", MC.screen == null ? "無し" : MC.screen.getClass().getName());
        if (left) back(box);
    }

    private static void back(Screen page) {
        frames(5);
        doing(() -> key(InputConstants.KEY_ESCAPE));
        until(() -> MC.screen == page, 5000);
        frames(10);
    }

    /** 一覧のアイテムを、ページのドロップ先へ運ぶ。一覧のアイテムは、ページの右の明るい所を順に試す。 */
    private static void dropping(SampleContainerScreen box) {
        String got = "";
        int tried = 0;
        for (double[] from : on(() -> picturesRightOf(box.getWebViewportBounds()))) {
            if (tried++ == 6) break;
            move(from);
            doing(() -> OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, true));
            sleep(400);
            double[] to = at("#filter-1");
            move(new double[] {(from[0] + to[0]) / 2, (from[1] + to[1]) / 2});
            move(to);
            frames(5);
            shot("viewer-drag");
            doing(() -> OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, false));
            if (until(() -> text("#picked-1").startsWith("minecraft:"), 1000)) got = text("#picked-1");
            if (MC.screen != box) back(box);
            if (!got.isEmpty()) break;
        }
        say(!got.isEmpty(), "一覧からページのドロップ先へアイテムを落とせる（%s、%d 回目）", got, tried);
    }

    /** ページより右の、アイテムの絵がありそうな所（GUI の座標）。 */
    private static List<double[]> picturesRightOf(Rect2i page) {
        double scale = MC.getWindow().getGuiScale();
        List<double[]> found = new ArrayList<>();
        try (var image = Picture.take()) {
            for (double y = image.getHeight() / scale * 0.4; y < image.getHeight() / scale * 0.8; y += 18) {
                for (double x = page.getX() + page.getWidth() + 12; x < image.getWidth() / scale - 8; x += 18) {
                    int bright = 0;
                    for (int i = -4; i <= 4; i++) {
                        for (int j = -4; j <= 4; j++) {
                            int c = Picture.abgr(image, (int) ((x + i) * scale), (int) ((y + j) * scale));
                            if (Math.max(c & 255, Math.max(c >> 8 & 255, c >> 16 & 255)) > 120) bright++;
                        }
                    }
                    if (bright > 30) found.add(new double[] {x, y});
                }
            }
        }
        return found;
    }

    /** ページの欄を編集したまま、相手の検索の欄を押す: 字は検索の欄へ入る。ページの欄を押せば、ページへ戻る。 */
    private static void searching(SampleContainerScreen box, OtherViewer other) {
        click(at(FIELD));
        type("ab");
        click(on(other::searchAt));
        type("red");
        String asked = on(other::searched), kept = typed();
        shot("viewer-search");
        say("red".equals(asked) && "ab".equals(kept) && MC.screen == box, "検索の欄を押せば、字はそちらへ入る（検索「%s」、ページ「%s」）", asked, kept);
        sleep(700); // 同じ所を続けて押すと、2 度押し（字を選ぶ）になる
        click(at(FIELD));
        move(at(SLOT));
        type("ru");
        String after = on(other::searched);
        say("red".equals(after) && typed().length() == 4 && MC.screen == box, "ページの欄を押せば、字はページへ戻る（検索「%s」、ページ「%s」）", after, typed());
        if (MC.screen != box) back(box);
        on(() -> {
            other.search("");
            return "";
        });
        empty();
    }

    private static void fluid(SampleContainerScreen box, OtherViewer other) {
        read(s -> {
            s.element("lookup").setAttribute("data-fluid", "minecraft:water");
            s.element("lookup").removeAttribute("data-item");
            s.element("lookup").removeAttribute("src");
            return "";
        }, "");
        double[] at = at(LOOKUP) != null ? at(LOOKUP) : at("#side");
        move(at);
        String[] got = {""};
        say(until(() -> (got[0] = on(() -> other.under(box, at))).equals("minecraft:water"), 3000), "ページの液体も答える（「%s」）", got[0]);
        double[] target = at("#filter-0");
        boolean taken = on(() -> other.dropWater(box, target));
        say(taken && until(() -> text("#picked-0").equals("minecraft:water"), 2000), "一覧の液体をページのドロップ先へ落とせる（ページ「%s」）", text("#picked-0"));
    }

    /** サーバーが開いたページ（コンテナの無い画面）のアイテムから引く。EMI だけは、コンテナの画面でしか働かない。 */
    private static void serverPage() {
        MC.execute(() -> MC.player.connection.sendCommand("ef open enderframelib:item_block_test"));
        if (!until(() -> MC.screen instanceof UiScreen && at("[data-item]") != null, 10_000)) {
            say(false, "サーバーのページが開かない");
            return;
        }
        frames(30);
        Screen page = MC.screen;
        boolean emi = ModList.get().isLoaded("emi");
        move(at("[data-item]"));
        frames(5);
        press(InputConstants.KEY_R, (char) 0);
        boolean left = until(() -> MC.screen != page, 2000);
        say(left != emi && MC.screen != null, "サーバーが開いたページのアイテムの上で R を押すと、%s: %s", emi ? "何も起きない（EMI）" : "レシピが開く", MC.screen == null ? "無し" : MC.screen.getClass().getName());
        if (left) {
            back(page);
            say(MC.screen == page, "Esc でサーバーのページへ戻る");
        }
        byCode(page, !emi);
        doing(() -> key(InputConstants.KEY_ESCAPE));
        until(() -> MC.screen == null, 5000);
    }

    private static void empty() {
        read(s -> {
            HTMLInputElement field = (HTMLInputElement) s.dom().querySelector(FIELD);
            field.setValue("");
            field.blur();
            return "";
        }, "");
        frames(5);
    }

    private static String typed() { return read(s -> ((HTMLInputElement) s.dom().querySelector(FIELD)).getValue(), "?"); }

    /** Minecraft の持ち物の画面の、左と右に置いたページ。 */
    private static void inventory() {
        Plain[] added = new Plain[2];
        Consumer<ScreenEvent.Init.Post> init = event -> {
            if (!(event.getScreen() instanceof InventoryScreen s)) return;
            event.addListener(added[0] = new Plain(s, "viewer_left", s.getGuiLeft() - 134, 40));
            event.addListener(added[1] = new Plain(s, "viewer_right", s.getGuiLeft() + s.getXSize() + 4, 40));
        };
        int scale = MC.options.guiScale().get();
        doing(() -> {
            MC.options.guiScale().set(2); // 部品と一覧の両方が入る幅にする
            MC.resizeDisplay();
            NeoForge.EVENT_BUS.addListener(ScreenEvent.Init.Post.class, init);
        });
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        until(() -> added[1] != null && ClientWebManager.getSession("viewer_right") != null, 10_000);
        move(new double[] {1, 1});
        frames(120);
        for (int i = 0; i < 2; i++) {
            Plain part = added[i];
            int over = on(() -> covered(new Rect2i(part.getX(), part.getY(), part.getWidth(), part.getHeight())));
            say(over == 0, "持ち物の画面の%sに置いたページに、一覧が重ならない（重なった画素 %d）", i == 0 ? "左" : "右", over);
        }
        shot("viewer-inventory");
        doing(() -> {
            NeoForge.EVENT_BUS.unregister(init);
            MC.setScreen(null);
            MC.options.guiScale().set(scale);
            MC.resizeDisplay();
        });
        frames(10);
    }
}
