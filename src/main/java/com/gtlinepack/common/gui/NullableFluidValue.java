package com.gtlinepack.common.gui;

import java.util.function.Supplier;

import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.value.IValue;

/** 允许返回 null 的 FluidStack 值，供 FluidDisplayWidget 显示"空"槽。 */
public final class NullableFluidValue implements IValue<FluidStack> {

    private final Supplier<FluidStack> supplier;

    public NullableFluidValue(Supplier<FluidStack> supplier) {
        this.supplier = supplier;
    }

    @Override
    public FluidStack getValue() {
        return supplier.get();
    }

    @Override
    public void setValue(FluidStack value) {
        // 只读展示
    }

    @Override
    public Class<FluidStack> getValueType() {
        return FluidStack.class;
    }
}
