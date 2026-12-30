package com.nishiyu.enderframelib.loader.jei;

import com.nishiyu.enderframelib.api.FluidAmount;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.neoforge.NeoForgeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.neoforged.neoforge.fluids.FluidStack;

/** JEI に渡す液体。JEI が使う液体の型は、ローダーごとに違う（EF10-2）。 */
public record JeiFluid<F>(IIngredientType<F> type, F fluid) {

    public static JeiFluid<?> of(FluidAmount fluid) {
        FluidStack stack = fluid.isEmpty() ? FluidStack.EMPTY
                : new FluidStack(BuiltInRegistries.FLUID.wrapAsHolder(fluid.fluid()), (int) Math.min(Integer.MAX_VALUE, fluid.amount()), fluid.components());
        return new JeiFluid<>(NeoForgeTypes.FLUID_STACK, stack);
    }

    /** JEI の材料を、画面が受ける形に（液体のほかはそのまま）。 */
    public static Object fromJei(Object ingredient) {
        return ingredient instanceof FluidStack f ? new FluidAmount(f.getFluid(), f.getAmount(), f.getComponentsPatch()) : ingredient;
    }
}
