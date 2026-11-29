package com.gtlinepack.common.machine;

import net.minecraft.block.Block;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.enums.HeatingCoilLevel;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.util.GTRecipeConstants;
import gregtech.common.blocks.BlockCasings5;

/**
 * 特殊多方块主机的档位/运行料适配（阶段九）。
 * <p>
 * 口径（用户拍板）：不考虑平衡，只用一个"档位槽"物品确定等级（线圈/管道方块），
 * 外加运行需要消耗的特殊流体（炽焱/凛冰，按配方时长一次性扣除）。
 * 洁净间 / 低重力环境需求在装箱内默认满足（匹配本来就不检查它们，仅提示）。
 */
public final class SpecialMachine {

    public enum Mode {
        /** 无特殊需求。 */
        NONE,
        /** 线圈炉温门（高炉系）：档位槽放加热线圈方块。 */
        COIL_HEAT,
        /** 管道档位门（埃克森美孚化工厂）：档位槽放管道机器方块 (casings2 12..15)。 */
        PIPE_TIER,
        /** 聚变场强门：档位槽放聚变线圈。 */
        FUSION_COIL
    }

    public static final SpecialMachine NONE = new SpecialMachine(Mode.NONE, null, 0);

    public final Mode mode;
    /** 运行流体（可为 null）。 */
    public final Fluid runFluid;
    /** 运行流体消耗 mB/秒（原版为每秒，按配方时长一次性扣）。 */
    public final int runFluidPerSecond;

    private SpecialMachine(Mode mode, Fluid f, int perSec) {
        this.mode = mode;
        this.runFluid = f;
        this.runFluidPerSecond = perSec;
    }

    /** 按控制器 MTE 识别（类名匹配，含 GT++ 并入类，避免直接依赖类存在）。 */
    public static SpecialMachine of(IMetaTileEntity mte) {
        if (mte == null) return NONE;
        String cn = mte.getClass()
            .getName();
        // 炽焱高炉 MTEAdvEBF：线圈 + 烈焰之炽焱 10 mB/s
        if (cn.contains("MTEAdvEBF")) {
            Fluid pyro = FluidRegistry.getFluid("pyrotheum");
            return new SpecialMachine(Mode.COIL_HEAT, pyro, 10);
        }
        // 工业高炉 / 巨型高炉
        if (cn.contains("MTEElectricBlastFurnace") || cn.contains("MTEMegaBlastFurnace")) {
            return new SpecialMachine(Mode.COIL_HEAT, null, 0);
        }
        // 凛冰冷冻机：凛冰 10 mB/s（档位=机器自身固定）
        if (cn.contains("MTECryogenicFreezer")) {
            Fluid cryo = FluidRegistry.getFluid("cryotheum");
            return new SpecialMachine(Mode.NONE, cryo, 10);
        }
        // 埃克森美孚化工厂：管道档位
        if (cn.contains("MTEChemicalPlant")) {
            return new SpecialMachine(Mode.PIPE_TIER, null, 0);
        }
        if (cn.contains("MTEFusionComputer")) {
            return new SpecialMachine(Mode.FUSION_COIL, null, 0);
        }
        return NONE;
    }

    /** 档位槽允许放入的物品（识别出的档位物品都能放）。 */
    public static boolean isTierItem(ItemStack st) {
        return coilHeat(st) >= 0 || pipeTier(st) >= 0 || fusionCoilTier(st) >= 0;
    }

    /** casings5 加热线圈方块 → 炉温 K；不是线圈返回 -1。 */
    public static int coilHeat(ItemStack st) {
        if (st == null || !(st.getItem() instanceof ItemBlock)) return -1;
        Block b = Block.getBlockFromItem(st.getItem());
        if (b == null || b != gregtech.api.GregTechAPI.sBlockCasings5) return -1;
        try {
            HeatingCoilLevel lvl = BlockCasings5.getCoilHeatFromDamage(st.getItemDamage());
            return lvl == null || lvl == HeatingCoilLevel.None ? -1 : (int) lvl.getHeat();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** casings2 12..15 管道机器方块 → 档 1..4；否则 -1。 */
    public static int pipeTier(ItemStack st) {
        if (st == null || !(st.getItem() instanceof ItemBlock)) return -1;
        Block b = Block.getBlockFromItem(st.getItem());
        if (b == null || b != gregtech.api.GregTechAPI.sBlockCasings2) return -1;
        int m = st.getItemDamage();
        return m >= 12 && m <= 15 ? m - 11 : -1;
    }

    /** 聚变线圈方块（casings3 0..2）→ 1..3；否则 -1。 */
    public static int fusionCoilTier(ItemStack st) {
        if (st == null || !(st.getItem() instanceof ItemBlock)) return -1;
        Block b = Block.getBlockFromItem(st.getItem());
        if (b == null || b != gregtech.api.GregTechAPI.sBlockCasings3) return -1;
        int m = st.getItemDamage();
        return m <= 2 ? m + 1 : -1;
    }

    /** 从档位槽物品读出该 Mode 关心的数值；不适配返回 -1。 */
    public int readTierValue(ItemStack tierItem) {
        switch (mode) {
            case COIL_HEAT:
                return coilHeat(tierItem);
            case PIPE_TIER:
                return pipeTier(tierItem);
            case FUSION_COIL:
                return fusionCoilTier(tierItem);
            default:
                return -1;
        }
    }

    /** 配方是否被档位放行（仅档位/炉温判定，不做平衡模拟）。 */
    public boolean recipeAllowed(gregtech.api.util.GTRecipe recipe, int tierValue) {
        if (mode == Mode.NONE) return true;
        if (tierValue < 0) return false;
        if (mode == Mode.COIL_HEAT) {
            // 高炉配方 mSpecialValue = 需求炉温；普通(非加热)视为通过
            return recipe.mSpecialValue <= tierValue;
        }
        if (mode == Mode.PIPE_TIER) {
            // 化工厂：配方等级 mSpecialValue+1 ≤ 档位（validateRecipe 同口径的简化）
            return recipe.mSpecialValue + 1 <= tierValue;
        }
        if (mode == Mode.FUSION_COIL) {
            return recipe.mSpecialValue <= tierValue * 2; // 场强近似：线圈 1..3
        }
        return true;
    }

    /** 本配方批次需要的运行流体量 mB（向下取整至少 1，若需要）。 */
    public int runFluidAmountFor(int durationTicks) {
        if (runFluid == null) return 0;
        return Math.max(1, runFluidPerSecond * Math.max(1, durationTicks) / 20);
    }

    /** 本机器并行上限（档位物品决定；无限制返回 Integer.MAX_VALUE）。 */
    public int parallelCap(int tierValue) {
        if (mode == Mode.PIPE_TIER && tierValue >= 0) return 4 * tierValue; // 原版 PARALLELS_PER_PIPE_TIER=4
        return Integer.MAX_VALUE;
    }

    /** 悬停描述（含未放档位提示）。 */
    public String describe(ItemStack tierItem) {
        switch (mode) {
            case COIL_HEAT: {
                int h = coilHeat(tierItem);
                return h >= 0 ? "§f炉温档: §b" + h + "K" : "§c需要加热线圈方块";
            }
            case PIPE_TIER: {
                int t = pipeTier(tierItem);
                return t >= 0 ? "§f管道档: §b" + t + " §f(并行上限 " + (4 * t) + ")" : "§c需要管道机器方块(12-15)";
            }
            case FUSION_COIL: {
                int t = fusionCoilTier(tierItem);
                return t >= 0 ? "§f场强线圈: §bMK" + t : "§c需要聚变线圈方块";
            }
            default:
                return runFluid != null ? "§f运行需: §b" + runFluid.getLocalizedName() + " " + runFluidPerSecond + " mB/s"
                    : "";
        }
    }

    /** 运行流体需求描述（无则 null）。 */
    public String runFluidName() {
        return runFluid == null ? null
            : String.valueOf(runFluidPerSecond) + " mB/s " + new FluidStack(runFluid, 1).getLocalizedName();
    }

    /** 洁净间/低重力提示（装箱内默认满足）。 */
    public static String envNote(gregtech.api.util.GTRecipe r) {
        try {
            Boolean cr = r.getMetadata(GTRecipeConstants.CLEANROOM);
            Boolean lg = r.getMetadata(GTRecipeConstants.LOW_GRAVITY);
            if (Boolean.TRUE.equals(cr) && Boolean.TRUE.equals(lg)) return " §d(超净间+低重力:装箱内默认满足)";
            if (Boolean.TRUE.equals(cr)) return " §d(超净间:装箱内默认满足)";
            if (Boolean.TRUE.equals(lg)) return " §d(低重力:装箱内默认满足)";
        } catch (Throwable ignored) {}
        return "";
    }
}
