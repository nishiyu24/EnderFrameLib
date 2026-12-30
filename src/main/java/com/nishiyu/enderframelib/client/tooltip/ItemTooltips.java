package com.nishiyu.enderframelib.client.tooltip;

import com.mojang.datafixers.util.Either;
import com.nishiyu.enderframelib.api.client.TooltipPage;
import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.renderer.HostGraphics;
import com.nishiyu.enderframelib.client.renderer.PageCanvas;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.client.tooltip.TipWait.Show;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * 品物のツールチップに出す頁（{@code Surfaces.tooltip}。EF8-7）。Minecraft が行を集めるときに頁を部品として混ぜ、描く直前に、出すか・待つか・
 * Minecraft のツールチップのままにするかを決める。
 */
public final class ItemTooltips {
    /** 1 フレームに出す頁の数の上限（1 つのツールチップに足す頁と、ほかの MOD が並べて出すツールチップの分）。 */
    private static final int MOST = 4;

    private record Entry(Predicate<ItemStack> items, TooltipPage page) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();
    /** 登録した順（MOD の起動の複数のスレッドから替わる）。 */
    private volatile List<Entry> order = List.of();

    private final @Nullable TipPage[] pages = new TipPage[MOST];
    private int used;
    /** ワールドに入ってから、最初のツールチップの前に用意する頁（用意が済めば null）。 */
    private @Nullable TooltipPage preparing;

    public synchronized void show(String id, Predicate<ItemStack> items, TooltipPage page) {
        Entry entry = new Entry(Objects.requireNonNull(items, "items"), Objects.requireNonNull(page, "page"));
        entries.remove(Objects.requireNonNull(id, "id"));
        entries.put(id, entry);
        order = List.copyOf(entries.values());
    }

    public synchronized void remove(String id) {
        entries.remove(id);
        order = List.copyOf(entries.values());
    }

    /** クライアントの起動が 1 度呼ぶ。 */
    public void listen(IEventBus bus, IEventBus modEventBus) {
        modEventBus.addListener((RegisterClientTooltipComponentFactoriesEvent event) -> event.register(TipContent.class, TipPart::new));
        bus.addListener(EventPriority.LOWEST, (RenderTooltipEvent.GatherComponents event) -> { // ほかの MOD が行を足した後
            if (HostGraphics.openGl()) add(event.getItemStack(), event.getTooltipElements());
        });
        bus.addListener(this::beforeTooltip);
        bus.addListener((RenderFrameEvent.Pre event) -> used = 0);
        bus.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> {
            List<Entry> now = order;
            if (!now.isEmpty() && EnderFrameBuiltInConfig.CURRENT.prepareAtStartup && HostGraphics.openGl()) preparing = now.getLast().page();
        });
        bus.addListener((RenderFrameEvent.Post event) -> prepare());
    }

    // ------------------------------------------------------------------ 行を集める

    /** {@code stack} のツールチップの行 {@code rows} に頁を足す。 */
    private void add(ItemStack stack, List<Either<FormattedText, TooltipComponent>> rows) {
        List<TooltipPage> fitting = stack.isEmpty() ? List.of() : fitting(stack);
        if (fitting.isEmpty()) return;
        List<FormattedText> texts = rows.stream().flatMap(row -> row.left().stream()).toList();
        int at = Math.min(1, rows.size()); // 名前の下
        for (TooltipPage page : fitting) rows.add(at++, Either.right(TipContent.of(page, stack, texts)));
    }

    /** {@code stack} に出す頁: 丸ごとの頁があれば、最後に登録したもの 1 つ。無ければ、中に足す頁の全て。 */
    List<TooltipPage> fitting(ItemStack stack) {
        TooltipPage whole = null;
        List<TooltipPage> within = new ArrayList<>();
        for (Entry entry : order) {
            if (!entry.items.test(stack)) continue;
            if (entry.page.whole()) whole = entry.page;
            else within.add(entry.page);
        }
        return whole != null ? List.of(whole) : within;
    }

    // ------------------------------------------------------------------ 描く

    private void beforeTooltip(RenderTooltipEvent.Pre event) {
        TipPart whole = null;
        boolean waiting = false;
        for (ClientTooltipComponent component : event.getComponents()) {
            if (!(component instanceof TipPart part)) continue;
            Show show = look(part, event.getX(), event.getY());
            waiting |= show == Show.NOTHING;
            if (show == Show.PAGE && part.content().page().whole()) whole = part;
        }
        if (waiting || whole != null) event.setCanceled(true);
        if (waiting || whole == null) return;
        var at = event.getTooltipPositioner().positionTooltip(event.getScreenWidth(), event.getScreenHeight(), event.getX(), event.getY(),
                whole.page.width(), whole.page.height());
        whole.drawWhole(event.getGraphics(), at.x(), at.y());
    }

    private Show look(TipPart part, int mouseX, int mouseY) {
        TipContent content = part.content();
        part.page = null;
        ClientTemplate template = ClientTemplateManager.getTemplate(content.page().templateId());
        if (template == null || used >= MOST) return Show.MINECRAFT;
        PageSize size = size(content.page());
        TipPage page = page(used++, size);
        Show show = page.look(new TipPage.Content(template, content.values(), content.lines()), target(content.stack(), mouseX, mouseY), size, ClientFrameClock.now());
        if (show == Show.PAGE) part.page = page;
        return show;
    }

    private TipPage page(int index, PageSize size) {
        TipPage page = pages[index];
        if (page == null || page.closed()) pages[index] = page = new TipPage("enderframelib:tooltip/" + index, size);
        return page;
    }

    private static TipPage.Target target(ItemStack stack, int mouseX, int mouseY) {
        Slot slot = Minecraft.getInstance().screen instanceof AbstractContainerScreen<?> screen ? screen.getSlotUnderMouse() : null;
        return new TipPage.Target(slot, stack.getItem(), stack.getComponents(), mouseX, mouseY);
    }

    /** 頁の大きさの上限（窓より大きくしない）。1 CSS px は GUI の 1 単位。 */
    private static PageSize size(TooltipPage page) {
        var window = Minecraft.getInstance().getWindow();
        return PageSize.of(Math.min(page.maxWidth(), window.getGuiScaledWidth()), Math.min(page.maxHeight(), window.getGuiScaledHeight()), (float) window.getGuiScale());
    }

    // ------------------------------------------------------------------ 用意

    /** 頁の入れ物を作り、見えない所に 1 度描いておく（どちらも、初めて指したときにすると、ゲームが 1 フレーム止まる）。 */
    private void prepare() {
        if (preparing == null) return;
        ClientTemplate template = ClientTemplateManager.getTemplate(preparing.templateId());
        Show show = Show.MINECRAFT;
        if (template != null && used == 0) {
            PageSize size = size(preparing);
            TipPage page = page(0, size);
            show = page.look(new TipPage.Content(template, Map.of(), List.of()), target(ItemStack.EMPTY, 0, 0), size, ClientFrameClock.now());
            if (show == Show.PAGE) page.draw(PageCanvas.offScreen(1f), 0, 0);
        }
        if (show != Show.NOTHING) preparing = null; // 用意できたか、出来ない頁か、もうツールチップが出ている
    }
}
