package com.gtlinepack.common.gui;

import java.util.function.Supplier;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.value.IValue;

/**
 * 允许返回 null 的 ItemStack 值，供 {@code ItemDisplayWidget} 显示"空配方格"。
 * <p>
 * 不能用 MUI2 自带的 {@code DynamicValue}：它的 {@code getValueType()} 直接对 supplier 结果调用
 * {@code getClass()}，值为 null 时抛 NPE（实测崩溃点）。
 */
public final class NullableItemValue implements IValue<ItemStack> {

    private final Supplier<ItemStack> supplier;

    public NullableItemValue(Supplier<ItemStack> supplier) {
        this.supplier = supplier;
    }

    @Override
    public ItemStack getValue() {
        return supplier.get();
    }

    @Override
    public void setValue(ItemStack value) {
        // 只读展示
    }

    @Override
    public Class<ItemStack> getValueType() {
        return ItemStack.class;
    }
}
