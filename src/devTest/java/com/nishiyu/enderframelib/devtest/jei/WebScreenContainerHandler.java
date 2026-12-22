package com.nishiyu.enderframelib.devtest.jei;

import com.nishiyu.enderframelib.client.gui.AbstractEnderContainerScreen;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * JEI に MOD のコンテナ画面の頁を教える（{@link DevTestJeiPlugin}）: 品物の一覧を置かない領域（頁の {@code aside}・{@code dialog[open]}・
 * {@code data-jei-exclude} ほか）と、ポインターの下の頁の品物（{@code data-item}・{@code data-fluid}・{@code item:} の画像。R/U でレシピ）。
 */
public final class WebScreenContainerHandler implements IGuiContainerHandler<AbstractEnderContainerScreen<?>> {
    /** ポインターの下の品物を JEI が強調する四角の一辺（GUI の座標）。 */
    static final int AREA = 16;

    @Override
    public List<Rect2i> getGuiExtraAreas(AbstractEnderContainerScreen<?> gui) {
        return gui.getWebExclusionZones();
    }

    @Override
    public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(IClickableIngredientFactory factory,
            AbstractEnderContainerScreen<?> gui, double mouseX, double mouseY) {
        Object found = gui.getHoveredWebIngredient(mouseX, mouseY);
        int x = (int) Math.round(mouseX) - AREA / 2, y = (int) Math.round(mouseY) - AREA / 2;
        if (found instanceof ItemStack stack && !stack.isEmpty()) return factory.createBuilder(stack).buildWithArea(x, y, AREA, AREA);
        if (found instanceof FluidStack fluid && !fluid.isEmpty()) {
            return factory.createBuilder(NeoForgeTypes.FLUID_STACK, fluid).buildWithArea(x, y, AREA, AREA);
        }
        return Optional.empty();
    }
}
