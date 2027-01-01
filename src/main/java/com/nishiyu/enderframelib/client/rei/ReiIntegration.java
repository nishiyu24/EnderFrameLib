package com.nishiyu.enderframelib.client.rei;

import com.nishiyu.enderframelib.api.FluidAmount;
import com.nishiyu.enderframelib.client.boot.ClientSupportImpl;
import com.nishiyu.enderframelib.client.gui.ViewerAnswers;
import com.nishiyu.enderframelib.loader.client.ClientEvents;
import com.nishiyu.enderframelib.loader.client.KeyPress;
import dev.architectury.event.CompoundEventResult;
import dev.architectury.fluid.FluidStack;
import me.shedaniel.clothconfig2.api.ModifierKeyCode;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.config.ConfigObject;
import me.shedaniel.rei.api.client.gui.drag.DraggableStack;
import me.shedaniel.rei.api.client.gui.drag.DraggableStackVisitor;
import me.shedaniel.rei.api.client.gui.drag.DraggedAcceptorResult;
import me.shedaniel.rei.api.client.gui.drag.DraggingContext;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.screen.ExclusionZones;
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry;
import me.shedaniel.rei.api.client.view.ViewSearchBuilder;
import me.shedaniel.rei.api.common.entry.EntryStack;
import me.shedaniel.rei.api.common.util.EntryStacks;
import me.shedaniel.rei.forge.REIPluginClient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.stream.Stream;

/**
 * レシピビューア REI との連携（EF7-5）。使う MOD は何も書かなくてよい: ページの範囲を一覧が避け、ページのアイテムからレシピを引け、一覧のアイテムをページへ落とせる。
 * REI のキーはコンテナの画面でしか効かないので、ほかのページ（サーバーが開いたページなど）では、こちらがキーを見て引く。
 */
@REIPluginClient
public final class ReiIntegration implements REIClientPlugin {

    /** REI が 1 度だけ作る。 */
    public ReiIntegration() {
        new ClientEvents().screenKeyFirst(press -> !(press.screen() instanceof AbstractContainerScreen<?>) && lookUp(press));
        ClientSupportImpl.viewers().set("rei", stack -> ViewSearchBuilder.builder().addRecipesFor(EntryStacks.of(stack)).open());
    }

    @Override
    public void registerExclusionZones(ExclusionZones zones) {
        zones.register(Screen.class, (Screen screen) -> ViewerAnswers.areas(screen).stream().map(ReiIntegration::rectangle).toList());
    }

    @Override
    public void registerScreens(ScreenRegistry registry) {
        registry.registerFocusedStack((screen, mouse) -> focused(ViewerAnswers.under(screen, mouse.x, mouse.y)));
        registry.registerDraggableStackVisitor(new PageDrops());
    }

    static CompoundEventResult<EntryStack<?>> focused(@Nullable Object found) {
        EntryStack<?> stack = stack(found);
        return stack != null ? CompoundEventResult.interruptTrue(stack) : CompoundEventResult.pass();
    }

    private static @Nullable EntryStack<?> stack(@Nullable Object found) {
        if (found instanceof ItemStack item) return EntryStacks.of(item);
        return found instanceof FluidAmount fluid ? EntryStacks.of(FluidStack.create(fluid.fluid(), fluid.amount(), fluid.components())) : null;
    }

    private static boolean lookUp(KeyPress press) {
        ConfigObject keys = ConfigObject.getInstance();
        boolean recipes = matches(keys.getRecipeKeybind(), press), uses = matches(keys.getUsageKeybind(), press);
        EntryStack<?> stack = recipes || uses ? stack(ViewerAnswers.underMouse(press.screen())) : null;
        if (stack == null) return false;
        return recipes ? ViewSearchBuilder.builder().addRecipesFor(stack).open() : ViewSearchBuilder.builder().addUsagesFor(stack).open();
    }

    private static boolean matches(ModifierKeyCode bound, KeyPress press) { return bound.matchesKey(press.code(), press.scanCode()); }

    private static Rectangle rectangle(Rect2i at) { return new Rectangle(at.getX(), at.getY(), at.getWidth(), at.getHeight()); }

    /** 一覧の材料が表すアイテムか液体。どちらでもなければ null。 */
    static @Nullable Object value(EntryStack<?> stack) {
        if (stack.isEmpty()) return null;
        if (stack.getValue() instanceof FluidStack fluid) return new FluidAmount(fluid.getFluid(), Math.max(1, fluid.getAmount()), fluid.getPatch());
        return stack.getValue() instanceof ItemStack item ? item : null;
    }

    /** 一覧から運んでいる物を、ページへ落とす。 */
    static final class PageDrops implements DraggableStackVisitor<Screen> {
        @Override
        public <R extends Screen> boolean isHandingScreen(R screen) { return !ViewerAnswers.targets(screen).isEmpty(); }

        @Override
        public DraggedAcceptorResult acceptDraggedStack(DraggingContext<Screen> context, DraggableStack stack) {
            Point at = context.getCurrentPosition();
            boolean taken = at != null && ViewerAnswers.drop(context.getScreen(), value(stack.getStack()), at.x, at.y);
            return taken ? DraggedAcceptorResult.ACCEPTED : DraggedAcceptorResult.PASS;
        }

        @Override
        public Stream<BoundsProvider> getDraggableAcceptingBounds(DraggingContext<Screen> context, DraggableStack stack) {
            if (value(stack.getStack()) == null) return Stream.empty();
            List<Rectangle> targets = ViewerAnswers.targets(context.getScreen()).stream().map(target -> rectangle(target.screenBounds())).toList();
            return Stream.of(BoundsProvider.ofRectangles(targets));
        }
    }
}
