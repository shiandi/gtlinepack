package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.utils.item.IItemHandlerModifiable;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.util.GTUtility;
import gregtech.common.items.ItemIntegratedCircuit;

/**
 * 模块电路配置的幽灵槽视图：把 {@code bus.moduleCircuit[i]}（int）映射为集成电路物品显示。
 * <p>
 * 仿 GT {@code GhostCircuitItemStackHandler}，但按模块多槽（每模块 1 格），不占真实物品栏。
 * 物品实例带缓存，避免同步器每 tick 检测到"变化"而刷屏同步。
 */
public class CircuitSlotHandler implements IItemHandlerModifiable {

    private final MTEHatchLinePackBus bus;
    private final ItemStack[] cache = new ItemStack[MTEHatchLinePackBus.MODULE_SLOTS];
    private final int[] cacheConfig = new int[MTEHatchLinePackBus.MODULE_SLOTS];

    public CircuitSlotHandler(MTEHatchLinePackBus bus) {
        this.bus = bus;
        for (int i = 0; i < cacheConfig.length; i++) {
            cacheConfig[i] = Integer.MIN_VALUE;
        }
    }

    private void validate(int slot) {
        if (slot < 0 || slot >= MTEHatchLinePackBus.MODULE_SLOTS) {
            throw new IndexOutOfBoundsException("circuit slot out of bounds: " + slot);
        }
    }

    @Override
    public int getSlots() {
        return MTEHatchLinePackBus.MODULE_SLOTS;
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        validate(slot);
        int config = bus.moduleCircuit[slot];
        if (cacheConfig[slot] != config) {
            cacheConfig[slot] = config;
            cache[slot] = config > 0 ? makeStack(config) : null;
        }
        return cache[slot];
    }

    private static ItemStack makeStack(int config) {
        ItemStack stack = GTUtility.getIntegratedCircuit(config);
        if (stack != null) stack.stackSize = 1;
        return stack;
    }

    @Override
    public void setStackInSlot(int slot, ItemStack stack) {
        validate(slot);
        int config = 0;
        if (stack != null && stack.getItem() instanceof ItemIntegratedCircuit) {
            config = Math.max(0, stack.getItemDamage());
        }
        bus.moduleCircuit[slot] = config;
        cacheConfig[slot] = Integer.MIN_VALUE; // 强制重建显示
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        validate(slot);
        return stack;
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        validate(slot);
        return null;
    }

    @Override
    public int getSlotLimit(int slot) {
        validate(slot);
        return 1;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        validate(slot);
        return stack == null || stack.getItem() instanceof ItemIntegratedCircuit;
    }
}
