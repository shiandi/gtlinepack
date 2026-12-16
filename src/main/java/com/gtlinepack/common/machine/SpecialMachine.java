package com.gtlinepack.common.machine;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.util.GTRecipeConstants;
import gregtech.api.util.GTUtility;

/**
 * 特殊多方块主机的档位 / 运行料适配（阶段九，v0.2.0-dev 起对齐原版逻辑）。
 * <p>
 * 口径：
 * <ul>
 * <li>配方识别所需的额外信息，按原版 GT5U/GT++ 的 validateRecipe 门逐类拆分：
 * COIL_HEAT（工业高炉系炉温）、CASING_TIER（美孚化工厂金属外壳档）、
 * GLASS_TIER（巨型合金高炉玻璃档）、FIELD_COIL（硅岩燃料精炼厂场限制线圈）、
 * QFT_TIER（量子力场转换器操纵器档）、FUSION（聚变电脑启动阈值 vs MK 理论容量）。</li>
 * <li>并行始终由模块手动设置控制，结构档位不再限制并行。</li>
 * <li>运行所需且被原版强制消耗的流体（炽焱高炉的炽焱、凛冰冷冻机的凛冰）仍按批预扣；
 * 可选增益流体（放热炉炽焱、吸热炉凛冰）不作必需条件。</li>
 * <li>超净间 / 低重力等环境需求在装箱内默认满足（匹配不检查它们，仅提示）。</li>
 * </ul>
 */
public final class SpecialMachine {

    public enum Mode {
        /** 无特殊需求（可能仅带运行液）。 */
        NONE,
        /** 线圈炉温门（高炉系）：档位槽放加热线圈方块，炉温 K 与 recipe.mSpecialValue 比较。 */
        COIL_HEAT,
        /** 美孚化工厂：档位槽放金属机器外壳方块（0–7 档），recipe.mSpecialValue ≤ 外壳档。 */
        CASING_TIER,
        /** 巨型合金高炉：档位槽放等级玻璃方块，glassTier ≥ tier(recipe.mEUt)。 */
        GLASS_TIER,
        /** 硅岩燃料精炼厂：档位槽放场限制线圈方块（1–4 档），recipe.mSpecialValue ≤ 档。 */
        FIELD_COIL,
        /** 量子力场转换器：档位槽放操纵器方块（1–4 档），recipe.mSpecialValue ≤ 档。 */
        QFT_TIER,
        /** 聚变电脑：不需要档位槽物品；按 MK 理论启动容量与 FUSION_THRESHOLD 比较。 */
        FUSION
    }

    public static final SpecialMachine NONE = new SpecialMachine(Mode.NONE, null, 0, 0L);

    public final Mode mode;
    /** 运行流体（可为 null）。 */
    public final Fluid runFluid;
    /** 运行流体消耗 mB/秒（按配方时长一次性扣）。 */
    public final int runFluidPerSecond;
    /** 聚变电脑的理论启动容量（仅 Mode.FUSION 使用）。 */
    public final long fusionCapacity;

    private SpecialMachine(Mode mode, Fluid f, int perSec, long fusionCapacity) {
        this.mode = mode;
        this.runFluid = f;
        this.runFluidPerSecond = perSec;
        this.fusionCapacity = fusionCapacity;
    }

    public static SpecialMachine makeCoilHeat(Fluid runFluid, int perSec) {
        return new SpecialMachine(Mode.COIL_HEAT, runFluid, perSec, 0L);
    }

    public static SpecialMachine makeStructural(Mode mode) {
        return new SpecialMachine(mode, null, 0, 0L);
    }

    public static SpecialMachine makeFusion(long capacity) {
        return new SpecialMachine(Mode.FUSION, null, 0, Math.max(0L, capacity));
    }

    public static SpecialMachine makeRunFluidOnly(Fluid runFluid, int perSec) {
        return new SpecialMachine(Mode.NONE, runFluid, perSec, 0L);
    }

    /** 按控制器 MTE 识别（类名匹配，含 GT++ 并入类，避免直接依赖类存在）。 */
    public static SpecialMachine of(IMetaTileEntity mte) {
        if (mte == null) return NONE;
        String cn = mte.getClass()
            .getName();
        // 凛冰冷冻机：凛冰 10 mB/s（原版必需消耗；档位由机器自身固定）
        if (cn.contains("MTECryogenicFreezer")) {
            return makeRunFluidOnly(FluidRegistry.getFluid("cryotheum"), 10);
        }
        SpecialMachine s = SpecialCoilGates.match(mte);
        if (s != null) return s;
        s = SpecialCasingGates.match(mte);
        if (s != null) return s;
        s = SpecialFusionGate.match(mte);
        if (s != null) return s;
        return NONE;
    }

    /** 是否需要档位槽物品（FUSION 只看控制器 MK，NONE 无档位）。 */
    public boolean requiresTierItem() {
        return mode != Mode.NONE && mode != Mode.FUSION;
    }

    /** 档位槽允许放入的物品（所有结构档位方块都能放）。 */
    public static boolean isTierItem(ItemStack st) {
        return SpecialCoilGates.isCoilItem(st) || SpecialCasingGates.isTierItem(st);
    }

    public static int coilHeat(ItemStack st) {
        return SpecialCoilGates.coilHeat(st);
    }

    public static int chemCasingTier(ItemStack st) {
        return SpecialCasingGates.casingTier(st);
    }

    public static int glassTier(ItemStack st) {
        return SpecialCasingGates.glassTier(st);
    }

    public static int fieldCoilTier(ItemStack st) {
        return SpecialCasingGates.fieldCoilTier(st);
    }

    public static int qftTier(ItemStack st) {
        return SpecialCasingGates.qftTier(st);
    }

    /** 从档位槽物品读出该 Mode 关心的数值；不适配返回 -1。 */
    public int readTierValue(ItemStack tierItem) {
        switch (mode) {
            case COIL_HEAT:
                return coilHeat(tierItem);
            case CASING_TIER:
                return chemCasingTier(tierItem);
            case GLASS_TIER:
                return glassTier(tierItem);
            case FIELD_COIL:
                return fieldCoilTier(tierItem);
            case QFT_TIER:
                return qftTier(tierItem);
            default:
                return -1;
        }
    }

    /** 配方是否被档位 / 门放行（仅原版校验门判定，不做平衡模拟）。 */
    public boolean recipeAllowed(gregtech.api.util.GTRecipe recipe, int tierValue) {
        if (mode == Mode.NONE) return true;
        if (mode == Mode.FUSION) {
            long threshold = 0L;
            try {
                Long v = recipe.getMetadataOrDefault(GTRecipeConstants.FUSION_THRESHOLD, 0L);
                if (v != null) threshold = v;
            } catch (Throwable ignored) {}
            return threshold <= fusionCapacity;
        }
        if (tierValue < 0) return false;
        switch (mode) {
            case COIL_HEAT:
                // 高炉 / 等离子锻炉 / 放热炉 / 炽焱高炉 / 脱水机：需求炉温 ≤ 线圈炉温
                return recipe.mSpecialValue <= tierValue;
            case CASING_TIER:
                // 美孚化工厂：recipe.mSpecialValue ≤ mSolidCasingTier
                return recipe.mSpecialValue <= tierValue;
            case GLASS_TIER:
                // 巨型合金高炉：glassTier ≥ tier(recipe.mEUt)
                return GTUtility.getTier(recipe.mEUt) <= tierValue;
            case FIELD_COIL:
                // 硅岩燃料精炼厂：recipe.mSpecialValue ≤ 场限制线圈档
                return recipe.mSpecialValue <= tierValue;
            case QFT_TIER:
                // 量子力场转换器：recipe.mSpecialValue ≤ 操纵器档
                return recipe.mSpecialValue <= tierValue;
            default:
                return true;
        }
    }

    /** 本配方批次需要的运行流体量 mB（向下取整至少 1，若需要）。 */
    public int runFluidAmountFor(int durationTicks) {
        if (runFluid == null) return 0;
        return Math.max(1, runFluidPerSecond * Math.max(1, durationTicks) / 20);
    }

    /** 悬停描述（含未放档位提示）。 */
    public String describe(ItemStack tierItem) {
        switch (mode) {
            case COIL_HEAT: {
                int h = coilHeat(tierItem);
                return h >= 0 ? "§f炉温档: §b" + h + "K" : "§c需要加热线圈方块";
            }
            case CASING_TIER: {
                int t = chemCasingTier(tierItem);
                return t >= 0 ? "§f金属外壳档: §b" + t + " §f(0-7)" : "§c需要金属机器外壳方块(0-7档)";
            }
            case GLASS_TIER: {
                int t = glassTier(tierItem);
                return t >= 0 ? "§f玻璃档: §b" + tierName(t) : "§c需要等级玻璃方块";
            }
            case FIELD_COIL: {
                int t = fieldCoilTier(tierItem);
                return t >= 0 ? "§f场限制线圈档: §b" + t : "§c需要场限制线圈方块(1-4档)";
            }
            case QFT_TIER: {
                int t = qftTier(tierItem);
                return t >= 0 ? "§f操纵器档: §b" + t : "§c需要量子操纵器方块(1-4档)";
            }
            case FUSION:
                return "§f聚变启动容量: §b≤ " + fusionCapacity + " EU";
            default:
                return runFluid != null ? "§f运行需: §b" + runFluid.getLocalizedName() + " " + runFluidPerSecond + " mB/s"
                    : "";
        }
    }

    private static String tierName(int tier) {
        if (tier >= 0 && tier < GTValues.VN.length) return GTValues.VN[tier];
        return String.valueOf(tier);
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
