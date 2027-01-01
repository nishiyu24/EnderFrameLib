package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;

import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.api.client.TooltipPage;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.web.DOMRect;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import net.neoforged.neoforge.common.NeoForge;

/** ページのツールチップ（EF8-7。{@code tips}）: 見た目と行の飾り・初めて出すまでの時間・描く重さ・ページを作れないとき・JEI の一覧。場所は {@link PlaceCheck}。 */
final class TipsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String SAMPLE = "enderframelib:devtest_tooltip";
    /** 1 つ目の入れ物のセッション（{@code ItemTooltips}）。 */
    private static final String SESSION = "enderframelib:tooltip/0";

    /** サンプルの、残りの線の下地。ほかには無い色。 */
    private static final int TRACK = 0x3B4252;
    /** ツールチップを描く番が来たフレーム: Minecraft のものを出した・取り消した（ページを出したか、待った）。 */
    private static int minecraft, cancelled;
    private static long began, spent;
    private static ItemStack last = ItemStack.EMPTY;

    private TipsCheck() {}

    /** ワールドに入る前に登録する（入るときに用意される）。 */
    static void register() {
        Surfaces.tooltip("compat", ItemStack::isDamageableItem, TooltipPage.whole(SAMPLE).withValues(stack ->
                Map.of("percent", Math.round((stack.getMaxDamage() - stack.getDamageValue()) * 100.0 / stack.getMaxDamage()))));
    }

    static void run() {
        command("gamemode survival @a", "clear @a", "item replace entity @a container.9 with minecraft:diamond_pickaxe[damage=1171]",
                "item replace entity @a container.11 with minecraft:cobblestone 40");
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Red").withStyle(ChatFormatting.RED, ChatFormatting.BOLD).append(Component.literal(" Fang").withStyle(ChatFormatting.WHITE)));
        sword.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Sharp <b>").withStyle(ChatFormatting.GREEN))));
        var server = MC.getSingleplayerServer();
        server.submit(() -> server.getPlayerList().getPlayers().getFirst().getInventory().setItem(13, sword)).join();
        doing(() -> NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, true, RenderTooltipEvent.Pre.class, START));
        doing(() -> NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, RenderTooltipEvent.Pre.class, END));
        doing(() -> MC.setScreen(new InventoryScreen(MC.player)));
        frames(60);
        first();
        looks();
        broken();
        if (ModList.get().isLoaded("jei")) jei();
        cost();
        Surfaces.removeTooltip("compat");
        doing(() -> NeoForge.EVENT_BUS.unregister(START));
        doing(() -> NeoForge.EVENT_BUS.unregister(END));
        doing(() -> MC.setScreen(null));
    }

    private static final Consumer<RenderTooltipEvent.Pre> START = event -> began = System.nanoTime();
    private static final Consumer<RenderTooltipEvent.Pre> END = event -> {
        spent += System.nanoTime() - began;
        last = event.getItemStack();
        if (!event.isCanceled()) minecraft++;
        else cancelled++;
    };

    private static void clear() { minecraft = cancelled = 0; spent = 0; }

    /** {@code step} の間に、サンプルが画面に出たフレームの数。 */
    private static int shown(Runnable step) {
        int[] n = new int[1];
        try (Marks marks = new Marks(found -> { if (found[0] != null) n[0]++; }, TRACK)) {
            step.run();
        }
        return n[0];
    }

    /** ワールドに入るときに用意してあるので、起動して初めて指しても、すぐ出る。 */
    private static void first() {
        say(on(() -> ClientWebManager.getSession(SESSION) != null), "ワールドに入るときに、ページの入れ物を用意してある");
        clear();
        CompatCheck.longestGap.set(0);
        int pages = shown(() -> {
            PlaceCheck.hover(9, 0, 0);
            frames(30);
        });
        say(minecraft == 0 && pages > 15, "初めて指したとき: ページ %d フレーム、待った %d、Minecraft の枠 %d、最も長いフレーム %.0f ms", pages, cancelled - pages, minecraft, CompatCheck.longestGap.get() / 1e6);
    }

    private static void looks() {
        frames(20);
        shot("tip-pickaxe");
        DOMRect box = read(s -> s.element("frame").getBoundingClientRect());
        note("つるはし: %.0f×%.0f（GUI の単位）", box.getWidth(), box.getHeight());
        String bar = read(s -> s.element("bar").getStyle().getPropertyValue("width"));
        say("25%".equals(bar), "登録した値が入る（%s）", bar);
        PlaceCheck.hover(13, 0, 0);
        frames(30);
        shot("tip-sword");
        String name = read(s -> s.element("name").getInnerHTML()), lines = read(s -> s.element("lines").getTextContent());
        say(name.contains("bold") && name.contains("#ff5555") && name.contains("Red") && name.contains("Fang"), "名前の色と太字が、行の途中で変わる: %s", name);
        say(lines.contains("Sharp <b>"), "Minecraft の行も入る: %s", lines);
        PlaceCheck.hover(11, 0, 0);
        frames(3);
        clear();
        frames(20);
        say(minecraft > 10 && cancelled == 0, "選んでいないアイテムは、Minecraft のツールチップのまま（%d フレーム）", minecraft);

        Surfaces.tooltip("compat", ItemStack::isDamageableItem, TooltipPage.within(SAMPLE).withValues(stack -> Map.of("percent", 50)));
        PlaceCheck.hover(9, 0, 0);
        frames(30);
        shot("tip-within");
        register();
    }

    /** ページが作れなければ、少し待ってから Minecraft のツールチップを出す。値が変わり続けても、いつまでも待たない。 */
    private static void broken() {
        EnderFrameClientAPI.get().addTemplateSource(id -> id.equals("compat:empty") ? "<style>b{color:{{n}}}</style>" : null);
        for (String template : List.of("compat:empty", "compat:not_there")) {
            int[] n = new int[1];
            Surfaces.tooltip("compat", ItemStack::isDamageableItem, TooltipPage.whole(template).withValues(stack -> Map.of("n", n[0]++)));
            PlaceCheck.hover(11, 0, 0);
            frames(5);
            clear();
            PlaceCheck.hover(9, 0, 0);
            sleep(1000);
            say(minecraft > 10, "%s: Minecraft のツールチップを出す（待った %d フレーム、出た %d）", template.equals("compat:empty") ? "ボックスの無いページ" : "ファイルの無いページ", cancelled, minecraft);
        }
        // 単体試験の JVM では本物のアイテムを作れないので、値を作る所の例外は、ここでも見る（EF1-18）
        Surfaces.tooltip("compat", ItemStack::isDamageableItem, TooltipPage.whole(SAMPLE).withValues(stack -> { throw new IllegalStateException("the values of a mod"); }));
        PlaceCheck.hover(11, 0, 0);
        frames(5);
        clear();
        PlaceCheck.hover(9, 0, 0);
        frames(20);
        say(minecraft > 10 && cancelled == 0, "値を作れないページ: Minecraft のツールチップのまま（%d フレーム）", minecraft);
        register();
    }

    /** JEI の一覧のアイテムでも、同じページが出る。 */
    private static void jei() {
        Surfaces.tooltip("compat", stack -> true, TooltipPage.whole(SAMPLE).withValues(stack -> Map.of("percent", 50)));
        int w = MC.getWindow().getGuiScaledWidth(), h = MC.getWindow().getGuiScaledHeight();
        boolean found = false;
        for (int x = w - 12; x > w / 2 + 100 && !found; x -= 9) {
            last = ItemStack.EMPTY;
            OnPage.move(new double[] {x, h / 2.0});
            frames(6);
            found = !last.isEmpty();
        }
        frames(20);
        shot("tip-jei");
        clear();
        int pages = shown(() -> frames(10));
        say(found && pages > 5 && minecraft == 0, "JEI の一覧のアイテムでも、ページが出る（%s）", last);
        register();
    }

    private static void cost() {
        PlaceCheck.hover(11, 0, 0);
        frames(20);
        PlaceCheck.hover(9, 0, 0);
        frames(60);
        clear();
        frames(240);
        note("動かないサンプルを描く時間（Minecraft のスレッド）: 1 フレーム %.2f ms", spent / 1e6 / Math.max(1, cancelled));
        SessionContext s = on(() -> ClientWebManager.getSession(SESSION));
        PlaceCheck.hover(11, 0, 0);
        sleep(1500);
        long before = s.stats().logicFrames();
        sleep(2000);
        long after = s.stats().logicFrames();
        say(after - before <= 2, "出していない間、ページは休む（2 秒に %d 回）", after - before);
    }

    private static <T> T read(Function<SessionContext, T> logic) {
        SessionContext s = on(() -> ClientWebManager.getSession(SESSION));
        CompletableFuture<T> out = new CompletableFuture<>();
        s.post(() -> {
            try {
                out.complete(logic.apply(s));
            } catch (RuntimeException e) {
                out.completeExceptionally(e);
            }
        });
        return out.orTimeout(5, TimeUnit.SECONDS).join();
    }
}
