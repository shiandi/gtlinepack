package com.gtlinepack.common.machine;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;

import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/**
 * 把"样板解码出的输入/输出"匹配到机器配方池里的某个 {@link GTRecipe}。
 * <p>
 * 用途：确定"这个样板对应哪条配方"、显示配方电压等级（EU/t → 电压档）、给调度器执行用。
 */
public final class RecipeMatch {

    public enum Status {
        NO_PATTERN,
        NO_MAP,
        NO_MATCH,
        MAP_MISMATCH,
        TIER_TOO_HIGH,
        /** 未指定电路且所有候选配方都要求电路：等待玩家指定。 */
        WAITING_CIRCUIT,
        /** 指定了电路号但没有配方匹配该电路。 */
        CIRCUIT_MISMATCH,
        /** 自动模式多个池命中，需手动选池。 */
        POOL_CONFLICT,
        /** 特殊机器需要在档位槽放入线圈/管道方块。 */
        NO_TIER,
        OK
    }

    /** 匹配状态的中文原因（GUI/dump 展示）。 */
    public static String statusReason(Status s) {
        if (s == null) return "未知";
        switch (s) {
            case NO_PATTERN:
                return "无样板";
            case NO_MAP:
                return "无法解析配方池";
            case NO_MATCH:
                return "无匹配配方";
            case MAP_MISMATCH:
                return "机器配方池不一致";
            case TIER_TOO_HIGH:
                return "配方电压超过机器等级";
            case WAITING_CIRCUIT:
                return "等待指定电路板";
            case CIRCUIT_MISMATCH:
                return "电路号与配方不符";
            default:
                return s.toString();
        }
    }

    public final Status status;
    public final GTRecipe recipe;
    public final String mapId;
    public final byte recipeTier;
    public final String recipeName;
    /** true = 样板包含了不消耗输入并严格匹配；false = 样板未包含不消耗输入，仅按消耗输入匹配。 */
    public final boolean exactMatch;
    /** 宽松匹配时的候选配方数量（>1 表示存在歧义，取第一条）。 */
    public final int candidateCount;

    private RecipeMatch(Status status, GTRecipe recipe, String mapId) {
        this(status, recipe, mapId, true, 1);
    }

    private RecipeMatch(Status status, GTRecipe recipe, String mapId, boolean exactMatch, int candidateCount) {
        this.status = status;
        this.recipe = recipe;
        this.mapId = mapId;
        this.exactMatch = exactMatch;
        this.candidateCount = candidateCount;
        if (recipe != null) {
            this.recipeTier = GTUtility.getTier(recipe.mEUt);
            this.recipeName = nameOf(recipe);
        } else {
            this.recipeTier = -1;
            this.recipeName = null;
        }
    }

    public static RecipeMatch match(PatternInfo info, IMetaTileEntity mte, World world) {
        return match(info, mte, world, 0, null);
    }

    public static RecipeMatch match(PatternInfo info, IMetaTileEntity mte, World world, int circuitNumber) {
        return match(info, mte, world, circuitNumber, null);
    }

    /**
     * @param circuitNumber       0=自动；>0 时优先选择"不消耗输入里电路配置号等于它"的配方
     * @param providedNonConsumed 模块辅助槽里提供的"不消耗输入"（模具/电路），非空时用于严格匹配
     */
    public static RecipeMatch match(PatternInfo info, IMetaTileEntity mte, World world, int circuitNumber,
        List<ItemStack> providedNonConsumed) {
        return match(info, mte, world, circuitNumber, providedNonConsumed, SpecialMachine.NONE, -1);
    }

    public static RecipeMatch match(PatternInfo info, IMetaTileEntity mte, World world, int circuitNumber,
        List<ItemStack> providedNonConsumed, SpecialMachine special, int tierValue) {
        return match(info, mte, world, circuitNumber, providedNonConsumed, special, tierValue, null);
    }

    public static RecipeMatch match(PatternInfo info, IMetaTileEntity mte, World world, int circuitNumber,
        List<ItemStack> providedNonConsumed, SpecialMachine special, int tierValue, String poolOverride) {
        if (info == null) return new RecipeMatch(Status.NO_PATTERN, null, null);
        final SpecialMachine spec = special == null ? SpecialMachine.NONE : special;
        if (spec.mode != SpecialMachine.Mode.NONE && tierValue < 0) return new RecipeMatch(Status.NO_TIER, null, null);
        // ① 手动选池优先
        if (poolOverride != null && !poolOverride.isEmpty()) {
            RecipeMap<?> om = RecipeMap.ALL_RECIPE_MAPS.get(poolOverride);
            return om == null ? new RecipeMatch(Status.NO_MAP, null, poolOverride)
                : matchInMap(info, mte, om, circuitNumber, providedNonConsumed, spec, tierValue);
        }
        // ② 机器主池
        RecipeMap<?> own = ownMapOf(mte);
        RecipeMatch ownRes = own == null ? null
            : matchInMap(info, mte, own, circuitNumber, providedNonConsumed, spec, tierValue);
        if (ownRes != null && ownRes.status == Status.OK) return ownRes;
        // ③ 样板声明池
        if (
            info.recipeMapHint != null && RecipeMap.ALL_RECIPE_MAPS.containsKey(info.recipeMapHint)
                && (own == null || !own.unlocalizedName.equals(info.recipeMapHint))
        ) {
            RecipeMatch hr = matchInMap(
                info,
                mte,
                RecipeMap.ALL_RECIPE_MAPS.get(info.recipeMapHint),
                circuitNumber,
                providedNonConsumed,
                spec,
                tierValue);
            if (hr.status == Status.OK) return hr;
        }
        // ④ 自动：遍历全部池收集命中；唯一→采用，多个→冲突需手动
        java.util.List<RecipeMap<?>> hits = globalHits(info, mte, spec, tierValue, providedNonConsumed);
        // 多方块无主池/声明/字段池时（如 simplification 虚拟池），回退扫全部池；单方块不回退（防跨机器）
        if (hits.isEmpty() && mte instanceof MTEMultiBlockBase)
            hits = globalHits(info, mte, spec, tierValue, providedNonConsumed, allPools());
        if (hits.size() == 1)
            return matchInMap(info, mte, hits.get(0), circuitNumber, providedNonConsumed, spec, tierValue);
        if (hits.size() > 1) return new RecipeMatch(Status.POOL_CONFLICT, null, null);
        return ownRes != null ? ownRes : new RecipeMatch(Status.NO_MAP, null, info.recipeMapHint);
    }

    /** 单池内匹配（电压门+严格+宽松+电路规则）。 */
    private static RecipeMatch matchInMap(PatternInfo info, IMetaTileEntity mte, RecipeMap<?> map, int circuitNumber,
        List<ItemStack> providedNonConsumed, SpecialMachine spec, int tierValue) {
        if (mte instanceof MTEBasicMachine basic) {
            RecipeMap<?> machineMap = basic.getRecipeMap();
            if (machineMap != null && !machineMap.unlocalizedName.equals(map.unlocalizedName)) {
                return new RecipeMatch(Status.MAP_MISMATCH, null, map.unlocalizedName);
            }
        }
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe == null || recipe.mHidden) continue;
            if (!voltageOk(mte, recipe)) continue;
            if (
                inputsMatch(recipe, info, false, providedNonConsumed) && outputsMatch(recipe, info)
                    && spec.recipeAllowed(recipe, tierValue)
            ) {
                if (mte instanceof MTEBasicMachine basic) {
                    if (GTUtility.getTier(recipe.mEUt) > basic.mTier)
                        return new RecipeMatch(Status.TIER_TOO_HIGH, recipe, map.unlocalizedName);
                }
                return new RecipeMatch(Status.OK, recipe, map.unlocalizedName, true, 1);
            }
        }
        java.util.List<GTRecipe> relaxed = new java.util.ArrayList<>();
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe == null || recipe.mHidden) continue;
            if (!voltageOk(mte, recipe)) continue;
            if (
                inputsMatch(recipe, info, true, providedNonConsumed) && outputsMatch(recipe, info)
                    && spec.recipeAllowed(recipe, tierValue)
            ) relaxed.add(recipe);
        }
        if (relaxed.isEmpty()) return new RecipeMatch(Status.NO_MATCH, null, map.unlocalizedName);
        GTRecipe chosen = null;
        if (circuitNumber > 0) {
            for (GTRecipe c : relaxed) if (circuitMatches(c, circuitNumber)) {
                chosen = c;
                break;
            }
            if (chosen == null) return new RecipeMatch(Status.CIRCUIT_MISMATCH, null, map.unlocalizedName);
        } else {
            for (GTRecipe c : relaxed) if (!requiresCircuit(c)) {
                chosen = c;
                break;
            }
            if (chosen == null) return new RecipeMatch(Status.WAITING_CIRCUIT, null, map.unlocalizedName);
        }
        if (mte instanceof MTEBasicMachine basic) {
            if (GTUtility.getTier(chosen.mEUt) > basic.mTier)
                return new RecipeMatch(Status.TIER_TOO_HIGH, chosen, map.unlocalizedName);
        }
        return new RecipeMatch(Status.OK, chosen, map.unlocalizedName, false, relaxed.size());
    }

    /** 自动模式：扫描全部池，返回样板（宽松）命中的池列表，120ms 预算。 */
    private static java.util.List<RecipeMap<?>> globalHits(PatternInfo info, IMetaTileEntity mte, SpecialMachine spec,
        int tierValue, List<ItemStack> provided) {
        return globalHits(info, mte, spec, tierValue, provided, machinePools(info, mte));
    }

    private static java.util.List<RecipeMap<?>> allPools() {
        java.util.List<String> keys = new java.util.ArrayList<>(RecipeMap.ALL_RECIPE_MAPS.keySet());
        java.util.Collections.sort(keys);
        java.util.List<RecipeMap<?>> out = new java.util.ArrayList<>();
        for (String k : keys) {
            RecipeMap<?> m = RecipeMap.ALL_RECIPE_MAPS.get(k);
            if (m != null) out.add(m);
        }
        return out;
    }

    private static java.util.List<RecipeMap<?>> globalHits(PatternInfo info, IMetaTileEntity mte, SpecialMachine spec,
        int tierValue, List<ItemStack> provided, java.util.List<RecipeMap<?>> pools) {
        java.util.List<RecipeMap<?>> hits = new java.util.ArrayList<>();
        long deadline = System.nanoTime() + 120_000_000L;
        for (RecipeMap<?> m : pools) {
            if (System.nanoTime() > deadline) break;
            if (m == null) continue;
            for (GTRecipe recipe : m.getAllRecipes()) {
                if (recipe == null || recipe.mHidden) continue;
                if (!voltageOk(mte, recipe)) continue;
                if (spec.mode != SpecialMachine.Mode.NONE && !spec.recipeAllowed(recipe, tierValue)) continue;
                if (inputsMatch(recipe, info, true, provided) && outputsMatch(recipe, info)) {
                    hits.add(m);
                    break;
                }
            }
        }
        return hits;
    }

    /** 候选池：机器主池 + 样板声明 + 自动扫描命中（冲突时供手动选择）。 */
    public static java.util.List<String> poolCandidates(PatternInfo info, IMetaTileEntity mte,
        List<ItemStack> providedNonConsumed, SpecialMachine spec, int tierValue) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        RecipeMap<?> own = ownMapOf(mte);
        if (own != null) out.add(own.unlocalizedName);
        if (info != null && info.recipeMapHint != null && RecipeMap.ALL_RECIPE_MAPS.containsKey(info.recipeMapHint))
            out.add(info.recipeMapHint);
        if (info != null) {
            java.util.List<RecipeMap<?>> hh = globalHits(info, mte, spec, tierValue, providedNonConsumed);
            if (hh.isEmpty() && mte instanceof MTEMultiBlockBase)
                hh = globalHits(info, mte, spec, tierValue, providedNonConsumed, allPools());
            for (RecipeMap<?> m : hh) out.add(m.unlocalizedName);
        }
        return new java.util.ArrayList<>(out);
    }

    /** 当前机器的全部配方池：主池 + 样板声明 + 反射 MTE 类里的 RecipeMap 字段（不含其他机器）。 */
    public static java.util.List<RecipeMap<?>> machinePools(PatternInfo info, IMetaTileEntity mte) {
        java.util.LinkedHashSet<RecipeMap<?>> set = new java.util.LinkedHashSet<>();
        RecipeMap<?> own = ownMapOf(mte);
        if (own != null) set.add(own);
        if (info != null && info.recipeMapHint != null) {
            RecipeMap<?> h = RecipeMap.ALL_RECIPE_MAPS.get(info.recipeMapHint);
            if (h != null) set.add(h);
        }
        if (mte != null) {
            for (Class<?> c = mte.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (java.lang.reflect.Field f : c.getDeclaredFields()) {
                    if (!RecipeMap.class.isAssignableFrom(f.getType())) continue;
                    try {
                        f.setAccessible(true);
                        Object v = f.get(java.lang.reflect.Modifier.isStatic(f.getModifiers()) ? null : mte);
                        if (v instanceof RecipeMap) set.add((RecipeMap<?>) v);
                    } catch (Throwable ignored) {}
                }
            }
        }
        return new java.util.ArrayList<>(set);
    }

    /** 机器自身登记的配方池（不看样板）。 */
    public static RecipeMap<?> ownMapOf(IMetaTileEntity mte) {
        if (mte instanceof MTEBasicMachine basic) return basic.getRecipeMap();
        if (mte instanceof MTEMultiBlockBase multi) return multi.getRecipeMap();
        return null;
    }

    public static RecipeMap<?> mapOf(PatternInfo info, IMetaTileEntity mte) {
        if (info != null && info.recipeMapHint != null) {
            RecipeMap<?> hinted = RecipeMap.ALL_RECIPE_MAPS.get(info.recipeMapHint);
            if (hinted != null) return hinted;
        }
        if (mte instanceof MTEBasicMachine basic) return basic.getRecipeMap();
        if (mte instanceof MTEMultiBlockBase multi) return multi.getRecipeMap();
        return null;
    }

    /** 比较输入：消耗物品/流体按数量比对；配方里 stackSize<=0 的不消耗输入只要求样板里存在同类型。 */
    private static boolean inputsMatch(GTRecipe recipe, PatternInfo info, boolean ignoreNonConsumed,
        List<ItemStack> providedNonConsumed) {
        List<ItemStack> consumedItems = new ArrayList<>();
        List<ItemStack> nonConsumed = new ArrayList<>();
        if (recipe.mInputs != null) {
            for (ItemStack stack : recipe.mInputs) {
                if (stack == null) continue;
                if (stack.stackSize <= 0) nonConsumed.add(stack);
                else consumedItems.add(stack);
            }
        }

        // 样板物品：先摘掉"不消耗输入"对应的那几项（按类型匹配，数量忽略）
        List<ItemStack> patternItems = new ArrayList<>();
        for (ItemStack stack : info.itemInputs) {
            if (stack != null) patternItems.add(stack.copy());
        }
        for (ItemStack need : nonConsumed) {
            // 1) 样板里带了 → 摘掉
            int idx = indexOfSame(patternItems, need);
            if (idx >= 0) {
                patternItems.remove(idx);
                continue;
            }
            // 2) 模块辅助槽提供了 → 视为满足（不消耗）
            if (providedNonConsumed != null && containsNonConsumed(providedNonConsumed, need)) continue;
            if (ignoreNonConsumed) continue;
            return false;
        }

        if (!multisetItemsEquals(consumedItems, patternItems)) return false;
        if (!multisetFluidsEquals(recipe.mFluidInputs, info.fluidInputs)) return false;
        return true;
    }

    private static boolean containsNonConsumed(List<ItemStack> provided, ItemStack need) {
        for (ItemStack stack : provided) {
            if (stack == null) continue;
            if (isIntegratedCircuit(need)) {
                // 电路按配置号匹配（GT 集成电路 damage = 配置号）
                if (isIntegratedCircuit(stack) && stack.getItemDamage() == need.getItemDamage()) return true;
            } else if (sameItem(stack, need)) {
                return true;
            }
        }
        return false;
    }

    /** 配方的不消耗输入里是否有一个"配置号 == circuitNumber"的电路。 */
    private static boolean circuitMatches(GTRecipe recipe, int circuitNumber) {
        if (recipe.mInputs == null) return false;
        for (ItemStack stack : recipe.mInputs) {
            if (stack == null || stack.stackSize > 0) continue;
            if (isIntegratedCircuit(stack) && stack.getItemDamage() == circuitNumber) return true;
        }
        return false;
    }

    /** 电压门（用户规则：仅单方块按机器电压挡配方；多方块由装箱能源决定）。 */
    private static boolean voltageOk(IMetaTileEntity mte, GTRecipe recipe) {
        if (mte instanceof MTEBasicMachine basic) {
            long maxV = gregtech.api.enums.GTValues.V[Math.min(basic.mTier, gregtech.api.enums.GTValues.V.length - 1)];
            return recipe.mEUt <= maxV;
        }
        return true;
    }

    /** 配方的不消耗输入里是否要求电路（配置号>0）。 */
    private static boolean requiresCircuit(GTRecipe recipe) {
        if (recipe.mInputs == null) return false;
        for (ItemStack stack : recipe.mInputs) {
            if (stack == null || stack.stackSize > 0) continue;
            if (isIntegratedCircuit(stack) && stack.getItemDamage() > 0) return true;
        }
        return false;
    }

    private static boolean isIntegratedCircuit(ItemStack stack) {
        try {
            return stack.getItem() instanceof gregtech.common.items.ItemIntegratedCircuit;
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean outputsMatch(GTRecipe recipe, PatternInfo info) {
        return multisetItemsEquals(toList(recipe.mOutputs), info.itemOutputs)
            && multisetFluidsEquals(recipe.mFluidOutputs, info.fluidOutputs);
    }

    private static List<ItemStack> toList(ItemStack[] stacks) {
        List<ItemStack> list = new ArrayList<>();
        if (stacks == null) return list;
        for (ItemStack stack : stacks) {
            if (stack != null && stack.stackSize > 0) list.add(stack);
        }
        return list;
    }

    private static boolean multisetItemsEquals(List<ItemStack> a, List<ItemStack> b) {
        List<ItemStack> left = copyList(a);
        List<ItemStack> right = copyList(b);
        if (left.size() != right.size()) return false;
        for (ItemStack stack : left) {
            int idx = indexOfSame(right, stack);
            if (idx < 0) return false;
            ItemStack other = right.remove(idx);
            if (other.stackSize != stack.stackSize) return false;
        }
        return right.isEmpty();
    }

    private static boolean multisetFluidsEquals(FluidStack[] a, List<FluidStack> b) {
        List<FluidStack> left = new ArrayList<>();
        if (a != null) for (FluidStack fluid : a) if (fluid != null && fluid.amount > 0) left.add(fluid);
        List<FluidStack> right = copyFluids(b);
        if (left.size() != right.size()) return false;
        for (FluidStack need : left) {
            int idx = indexOfFluid(right, need);
            if (idx < 0) return false;
            FluidStack other = right.remove(idx);
            if (other.amount != need.amount) return false;
        }
        return right.isEmpty();
    }

    private static int indexOfSame(List<ItemStack> list, ItemStack stack) {
        for (int i = 0; i < list.size(); i++) {
            if (sameItem(list.get(i), stack)) return i;
        }
        return -1;
    }

    private static int indexOfFluid(List<FluidStack> list, FluidStack stack) {
        for (int i = 0; i < list.size(); i++) {
            FluidStack other = list.get(i);
            if (other.getFluid() == stack.getFluid()) return i;
        }
        return -1;
    }

    private static boolean sameItem(ItemStack a, ItemStack b) {
        if (a == null || b == null) return false;
        try {
            return GTUtility.areStacksEqual(a, b, false);
        } catch (Throwable t) {
            return a.getItem() == b.getItem() && a.getItemDamage() == b.getItemDamage();
        }
    }

    private static List<ItemStack> copyList(List<ItemStack> list) {
        List<ItemStack> copy = new ArrayList<>();
        for (ItemStack stack : list) {
            if (stack != null) copy.add(stack.copy());
        }
        return copy;
    }

    private static List<FluidStack> copyFluids(List<FluidStack> list) {
        List<FluidStack> copy = new ArrayList<>();
        for (FluidStack stack : list) {
            if (stack != null) copy.add(stack.copy());
        }
        return copy;
    }

    private static String nameOf(GTRecipe recipe) {
        if (recipe.mOutputs != null) {
            for (ItemStack stack : recipe.mOutputs) {
                if (stack != null) return stack.getDisplayName();
            }
        }
        if (recipe.mFluidOutputs != null) {
            for (FluidStack fluid : recipe.mFluidOutputs) {
                if (fluid != null) return fluid.getLocalizedName();
            }
        }
        return "?";
    }

    /** 电压档名（EV/HV…）；未知返回 "?"。 */
    public String tierName() {
        if (recipeTier < 0 || recipeTier >= GTValues.VN.length) return "?";
        return GTValues.VN[recipeTier];
    }
}
