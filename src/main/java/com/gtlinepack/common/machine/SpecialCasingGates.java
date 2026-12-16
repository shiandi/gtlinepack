package com.gtlinepack.common.machine;

import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;

import goodgenerator.loader.Loaders;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.util.GlassTier;
import gtPlusPlus.core.block.ModBlocks;

/**
 * 结构等级门适配（对齐原版 GT5U / GT++ 的 validateRecipe 与结构扫描逻辑）：
 * <ul>
 * <li>MTEChemicalPlant（GT++ 美孚化工厂）：金属机器外壳档 0–7，
 * 原版 {@code recipe.mSpecialValue > mSolidCasingTier} 则不通过。</li>
 * <li>MTEMegaAlloyBlastSmelter（GT++ 巨型合金高炉）：等级玻璃档，
 * 原版 {@code glassTier < GTUtility.getTier(recipe.mEUt)} 则不通过。</li>
 * <li>MTENaquadahFuelRefinery（硅岩燃料精炼厂）：场限制线圈档 1–4，
 * 原版 {@code recipe.mSpecialValue > tier} 则不通过。</li>
 * <li>MTEQuantumForceTransformer（GT++ 量子力场转换器）：操纵器（Resonance Chambers）档 1–4，
 * 原版 {@code recipe.mSpecialValue > getCraftingTier()} 则不通过。</li>
 * </ul>
 * 并行始终由模块手动设置控制，这里不计算并行上限。
 */
public final class SpecialCasingGates {

    private SpecialCasingGates() {}

    /** 按控制器 MTE 类名匹配；未命中返回 null。 */
    public static SpecialMachine match(IMetaTileEntity mte) {
        if (mte == null) return null;
        String cn = mte.getClass()
            .getName();
        if (cn.contains("MTEChemicalPlant")) {
            return SpecialMachine.makeStructural(SpecialMachine.Mode.CASING_TIER);
        }
        if (cn.contains("MTEMegaAlloyBlastSmelter")) {
            return SpecialMachine.makeStructural(SpecialMachine.Mode.GLASS_TIER);
        }
        if (cn.contains("MTENaquadahFuelRefinery")) {
            return SpecialMachine.makeStructural(SpecialMachine.Mode.FIELD_COIL);
        }
        if (cn.contains("MTEQuantumForceTransformer")) {
            return SpecialMachine.makeStructural(SpecialMachine.Mode.QFT_TIER);
        }
        return null;
    }

    /**
     * 美孚化工厂金属机器外壳 → 档 0..7；映射来自 GT++ GregtechAlgaeContent：
     * 0=ModBlocks.blockCustomMachineCasings:0，1=sBlockCasings2:0，
     * 2=ModBlocks.blockCustomMachineCasings:1，3=sBlockCasings4:1，
     * 4=sBlockCasings4:2，5=sBlockCasings4:0，
     * 6=ModBlocks.blockCustomMachineCasings:2，7=ModBlocks.blockCustomMachineCasings:3。
     * 非上述物品返回 -1。
     */
    public static int casingTier(ItemStack st) {
        Block b = blockOf(st);
        if (b == null) return -1;
        int meta = st.getItemDamage();
        try {
            Block custom = ModBlocks.blockCustomMachineCasings;
            if (custom != null && b == custom) {
                switch (meta) {
                    case 0:
                        return 0;
                    case 1:
                        return 2;
                    case 2:
                        return 6;
                    case 3:
                        return 7;
                    default:
                        return -1;
                }
            }
            Block casings2 = GregTechAPI.sBlockCasings2;
            if (casings2 != null && b == casings2) {
                return meta == 0 ? 1 : -1;
            }
            Block casings4 = GregTechAPI.sBlockCasings4;
            if (casings4 != null && b == casings4) {
                switch (meta) {
                    case 0:
                        return 5;
                    case 1:
                        return 3;
                    case 2:
                        return 4;
                    default:
                        return -1;
                }
            }
        } catch (Throwable ignored) {}
        return -1;
    }

    /** 等级玻璃方块 → 玻璃档；原版用 GlassTier.getGlassBlockTier(block, meta)，非玻璃返回 -1。 */
    public static int glassTier(ItemStack st) {
        Block b = blockOf(st);
        if (b == null) return -1;
        try {
            Integer tier = GlassTier.getGlassBlockTier(b, st.getItemDamage());
            return tier == null ? -1 : tier;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 场限制线圈（GoodGenerator FRF_Coil_1..4，meta 0）→ 档 1..4；否则 -1。 */
    public static int fieldCoilTier(ItemStack st) {
        Block b = blockOf(st);
        if (b == null) return -1;
        if (st.getItemDamage() != 0) return -1;
        try {
            if (b == Loaders.FRF_Coil_1) return 1;
            if (b == Loaders.FRF_Coil_2) return 2;
            if (b == Loaders.FRF_Coil_3) return 3;
            if (b == Loaders.FRF_Coil_4) return 4;
        } catch (Throwable ignored) {}
        return -1;
    }

    /** 量子操纵器方块（GT++ blockCasings5Misc meta 7..10，Resonance Chambers）→ 档 1..4；否则 -1。 */
    public static int qftTier(ItemStack st) {
        Block b = blockOf(st);
        if (b == null) return -1;
        try {
            if (b != ModBlocks.blockCasings5Misc) return -1;
            int meta = st.getItemDamage();
            return meta >= 7 && meta <= 10 ? meta - 6 : -1;
        } catch (Throwable ignored) {}
        return -1;
    }

    /** 任意结构档位方块均可放入档位槽。 */
    public static boolean isTierItem(ItemStack st) {
        return casingTier(st) >= 0 || glassTier(st) >= 0 || fieldCoilTier(st) >= 0 || qftTier(st) >= 0;
    }

    private static Block blockOf(ItemStack st) {
        if (st == null || !(st.getItem() instanceof ItemBlock)) return null;
        return Block.getBlockFromItem(st.getItem());
    }
}
