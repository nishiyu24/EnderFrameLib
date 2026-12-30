package com.nishiyu.enderframelib.api;

import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.ApiStatus;

import java.util.Objects;

/**
 * An amount of a fluid. The library uses it where a mod loader has a type of its own (such as {@code FluidStack}), so that the same code
 * works on every loader.
 *
 * @param fluid      the fluid; {@link Fluids#EMPTY} for none
 * @param amount     how much, in thousandths of a bucket ({@link #BUCKET})
 * @param components the data of the fluid, as on an item stack
 */
@ApiStatus.AvailableSince("2.0")
public record FluidAmount(Fluid fluid, long amount, DataComponentPatch components) {

    /** The amount of one bucket. */
    public static final long BUCKET = 1000;

    public FluidAmount {
        Objects.requireNonNull(fluid, "fluid");
        Objects.requireNonNull(components, "components");
    }

    /** A fluid without data. */
    public FluidAmount(Fluid fluid, long amount) {
        this(fluid, amount, DataComponentPatch.EMPTY);
    }

    public boolean isEmpty() {
        return fluid == Fluids.EMPTY || amount <= 0;
    }
}
