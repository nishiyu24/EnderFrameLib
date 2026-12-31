package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.at;
import static com.nishiyu.enderframelib.devtest.compat.OnPage.move;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.devtest.compat.mc.ItemDraw;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.resource.ItemReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * 値で渡したアイテムの絵とツールチップ（{@code -Dcompat.check=items}。EF11-2）。同じ画面に、Minecraft が直に描いた同じアイテムを並べ、画素を比べる。光の
 * 流れる速さは 0 にして比べる（ページの絵は、描いた時のまま動かない）。
 */
final class ItemsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String PAGE = "items:page", HUD = "items:hud";
    /** 比べる絵の 1 辺（窓の画素。ページの絵の画素と同じ大きさ）と、並べる間。 */
    private static final int SIDE = 64, STEP = 80;
    private static final List<String> SPECS = List.of("minecraft:diamond_sword[enchantments={levels:{\"minecraft:sharpness\":5}}]",
            "minecraft:leather_boots[dyed_color={rgb:3368652}]", "minecraft:diamond_pickaxe[damage=1000]",
            "minecraft:crossbow[charged_projectiles=[{id:\"minecraft:arrow\",count:1}]]",
            "minecraft:iron_chestplate[trim={pattern:\"minecraft:coast\",material:\"minecraft:gold\"}]",
            "minecraft:potion[potion_contents={potion:\"minecraft:healing\"}]", "minecraft:bread*42", "minecraft:shield");

    private ItemsCheck() {}

    static void run() {
        double speed = MC.options.glintSpeed().get();
        AtomicReference<ItemTooltipEvent> shown = new AtomicReference<>();
        Consumer<ItemTooltipEvent> tip = shown::set;
        Consumer<ScreenEvent.Render.Post> beside = event -> drawBeside(event.getGuiGraphics());
        try {
            doing(() -> {
                MC.options.glintSpeed().set(0.0);
                NeoForge.EVENT_BUS.addListener(ItemTooltipEvent.class, tip);
                NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, beside);
            });
            PagesCheck.server(p -> {
                var page = EnderFrameAPI.get().open(p, Ui.html(html()).session(PAGE));
                for (int i = 0; i < SPECS.size(); i++) page.set("i" + i, ItemReader.read(SPECS.get(i), Loader.server().registryAccess()));
            });
            until(() -> at("#p0") != null, 10_000);
            move(new double[] {1, 1});
            frames(90);
            pixels();
            shot("items-page");
            tooltip(shown);
            changed();
            doing(() -> OsInput.key(InputConstants.KEY_ESCAPE, InputConstants.PRESS));
            until(() -> on(() -> MC.screen == null), 3000);
            titles();
        } finally {
            doing(() -> {
                MC.options.glintSpeed().set(speed);
                NeoForge.EVENT_BUS.unregister(tip);
                NeoForge.EVENT_BUS.unregister(beside);
            });
        }
    }

    private static double gui() { return MC.getWindow().getGuiScale(); }

    /** ページ: 窓の画素（OS の拡大率が 100% なら 1 CSS px）で {@link #STEP} ごとに、上の段に並べる。下の段は、Minecraft が直に描く。 */
    private static String html() {
        StringBuilder out = new StringBuilder("<body style='margin:0;height:100vh;background:#203040'>");
        for (int i = 0; i < SPECS.size(); i++) {
            out.append("<img id=p").append(i).append(" src='item:{{i").append(i).append("}}' style='position:absolute;top:").append(STEP).append("px;left:")
                    .append(16 + i * STEP).append("px;width:").append(SIDE).append("px;height:").append(SIDE).append("px'>");
        }
        return out.append("</body>").toString();
    }

    private static void drawBeside(GuiGraphics g) {
        if (MC.level == null) return;
        float side = (float) (SIDE / 16.0 / gui());
        for (int i = 0; i < SPECS.size(); i++) {
            ItemDraw.draw(g, ItemReader.read(SPECS.get(i), MC.level.registryAccess()), (16 + i * STEP) / gui(), 2 * STEP / gui(), side);
        }
    }

    private static void pixels() {
        double css = on(() -> ((EnderScreen) MC.screen).getGuiScaleFactor() * gui());
        if (Math.abs(css - 1) > 0.001) CompatCheck.note("ページの 1 CSS px が窓の %.3f 画素なので、下の比べ方は合わない（OS の拡大率を 100%% にする）", css);
        List<String> wrong = on(() -> {
            List<String> found = new ArrayList<>();
            try (var image = Picture.take()) {
                for (int i = 0; i < SPECS.size(); i++) {
                    int differ = 0, item = 0, most = 0;
                    for (int y = 0; y < SIDE; y++) {
                        for (int x = 0; x < SIDE; x++) {
                            int page = Picture.abgr(image, 16 + i * STEP + x, STEP + y), own = Picture.abgr(image, 16 + i * STEP + x, 2 * STEP + y);
                            int apart = 0;
                            for (int bit = 0; bit < 24; bit += 8) apart = Math.max(apart, Math.abs((page >> bit & 255) - (own >> bit & 255)));
                            if (apart > 2) differ++;
                            most = Math.max(most, apart);
                            if ((own & 0xFFFFFF) != 0x403020) item++;
                        }
                    }
                    CompatCheck.note("%s: アイテムの画素 %d、違う画素 %d（一番大きい差 %d）", SPECS.get(i), item, differ, most);
                    if (differ > 0 || item < 200) found.add(SPECS.get(i));
                }
            }
            return found;
        });
        say(wrong.isEmpty(), "値で渡したアイテムの絵が、Minecraft が直に描いた絵と同じ画素（違うもの %s）", wrong);
    }

    private static void tooltip(AtomicReference<ItemTooltipEvent> shown) {
        shown.set(null);
        move(at("#p0"));
        until(() -> shown.get() != null, 2000);
        frames(3);
        ItemTooltipEvent tip = shown.get();
        List<String> lines = tip == null ? List.of() : tip.getToolTip().stream().map(c -> c.getString()).toList();
        say(lines.size() > 1 && lines.getFirst().equals("Diamond Sword") && lines.contains("Sharpness V"), "アイテムの絵を指すと、Minecraft のツールチップが、そのアイテムの中身で出る（%s）", lines);
        say(!attribute(PAGE, "p0", "title").equals("Diamond Sword") && attribute(PAGE, "p0", "alt").equals("Diamond Sword"), "画面の間は、ページの title のツールチップを重ねない（title「%s」、alt「%s」）",
                attribute(PAGE, "p0", "title"), attribute(PAGE, "p0", "alt"));
        shot("items-tooltip");
        shown.set(null);
        move(new double[] {1, 1});
        frames(5);
        shown.set(null);
        frames(5);
        say(shown.get() == null, "絵から離れると、ツールチップが消える");
    }

    private static void changed() {
        PagesCheck.server(p -> EnderFrameAPI.get().findState(PAGE).set("i0", ItemReader.read("minecraft:emerald", Loader.server().registryAccess())));
        say(until(() -> attribute(PAGE, "p0", "alt").equals("Emerald"), 5000), "アイテムを替えると、絵の名前も替わる（%s）", attribute(PAGE, "p0", "alt"));
    }

    private static void titles() {
        PagesCheck.server(p -> EnderFrameAPI.get().hud(p, Ui.html("<img id=h src='item:{{i}}'>").session(HUD)).set("i", ItemReader.read(SPECS.get(1), Loader.server().registryAccess())));
        say(until(() -> attribute(HUD, "h", "title").equals("Leather Boots"), 5000), "画面でないページでは、名前を title で出す（%s）", attribute(HUD, "h", "title"));
        PagesCheck.server(p -> EnderFrameAPI.get().clearHud(p, HUD));
    }

    private static String attribute(String session, String id, String name) {
        return ReloadCheck.read(session, s -> s.element(id) == null || !s.element(id).hasAttribute(name) ? "" : s.element(id).getAttribute(name), "");
    }
}
