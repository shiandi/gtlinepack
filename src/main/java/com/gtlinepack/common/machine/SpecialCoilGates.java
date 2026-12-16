package com.gtlinepack.common.machine;

import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidRegistry;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.HeatingCoilLevel;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.common.blocks.BlockCasings5;

/**
 * 线圈炉温门（COIL_HEAT）识别辅助。
 * <p>
 * 对齐原版 GT5U/GT++ 逻辑：只有高炉系多方块把加热线圈作为炉温门，其余机器不在此列。
 * 并行保持手动控制，不涉及容量推导。
 */
public final class SpecialCoilGates {

    private SpecialCoilGates() {}

    /**
     * 按控制器 MTE 类名识别需要线圈炉温门的机器；不匹配返回 {@code null}。
     * 使用类名字符串匹配以避免对可选 GT++ 类的强依赖。
     */
    public static SpecialMachine match(IMetaTileEntity mte) {
        if (mte == null) return null;
        String cn = mte.getClass()
            .getName();

        // 工业高炉：线圈炉温门
        if (cn.contains("MTEElectricBlastFurnace")) {
            return SpecialMachine.makeCoilHeat(null, 0);
        }
        // 等离子体锻炉：线圈炉温门
        if (cn.contains("MTEPlasmaForge")) {
            return SpecialMachine.makeCoilHeat(null, 0);
        }
        // 炽焱高炉：线圈炉温门（炽焱是可选增益，不是必需料）
        if (cn.contains("MTEExothermicHearth")) {
            return SpecialMachine.makeCoilHeat(null, 0);
        }
        // GT++ 工业脱水机：线圈炉温门
        if (cn.contains("MTEIndustrialDehydrator")) {
            return SpecialMachine.makeCoilHeat(null, 0);
        }
        // GT++ 炽焱高炉：线圈炉温门 + 必需 10 mB/s 炉温流体（pyrotheum）
        if (cn.contains("MTEAdvEBF")) {
            return SpecialMachine.makeCoilHeat(FluidRegistry.getFluid("pyrotheum"), 10);
        }
        return null;
    }

    /**
     * casings5 加热线圈方块 → 炉温 K；不是线圈 / None / 异常返回 -1。
     */
    public static int coilHeat(ItemStack st) {
        if (st == null || !(st.getItem() instanceof ItemBlock)) return -1;
        try {
            Block b = Block.getBlockFromItem(st.getItem());
            if (b == null || b != GregTechAPI.sBlockCasings5) return -1;
            HeatingCoilLevel lvl = BlockCasings5.getCoilHeatFromDamage(st.getItemDamage());
            return lvl == null || lvl == HeatingCoilLevel.None ? -1 : (int) lvl.getHeat();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 档位槽物品是否为线圈方块。 */
    public static boolean isCoilItem(ItemStack st) {
        return coilHeat(st) >= 0;
    }
}
