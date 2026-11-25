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
        OK
    }

    public final Status status;
    public final GTRecipe recipe;
    public final String mapId;
    public final byte recipeTier;
    public final String recipeName;

    private RecipeMatch(Status status, GTRecipe recipe, String mapId) {
        this.status = status;
        this.recipe = recipe;
        this.mapId = mapId;
        if (recipe != null) {
            this.recipeTier = GTUtility.getTier(recipe.mEUt);
            this.recipeName = nameOf(recipe);
        } else {
            this.recipeTier = -1;
            this.recipeName = null;
        }
    }

    public static RecipeMatch match(PatternInfo info, IMetaTileEntity mte, World world) {
        if (info == null) return new RecipeMatch(Status.NO_PATTERN, null, null);
        RecipeMap<?> map = mapOf(info, mte);
        if (map == null) return new RecipeMatch(Status.NO_MAP, null, info.recipeMapHint);

        // 机器类型一致性：单方块机器的配方池必须与解析出的配方池一致
        if (mte instanceof MTEBasicMachine basic) {
            RecipeMap<?> machineMap = basic.getRecipeMap();
            if (machineMap != null && !machineMap.unlocalizedName.equals(map.unlocalizedName)) {
                return new RecipeMatch(Status.MAP_MISMATCH, null, map.unlocalizedName);
            }
        }

        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe == null || recipe.mHidden) continue;
            if (inputsMatch(recipe, info) && outputsMatch(recipe, info)) {
                // 单方块：配方电压不能超过机器等级；多方块等级由控制器能源仓决定，这里不做判断
                if (mte instanceof MTEBasicMachine basic) {
                    byte tier = GTUtility.getTier(recipe.mEUt);
                    if (tier > basic.mTier) {
                        return new RecipeMatch(Status.TIER_TOO_HIGH, recipe, map.unlocalizedName);
                    }
                }
                return new RecipeMatch(Status.OK, recipe, map.unlocalizedName);
            }
        }
        return new RecipeMatch(Status.NO_MATCH, null, map.unlocalizedName);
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

    /** 比较"消耗性输入"（物品 + 流体）；配方里 stackSize<=0 的是不消耗输入，只要求样板里存在同类型。 */
    private static boolean inputsMatch(GTRecipe recipe, PatternInfo info) {
        List<ItemStack> recipeItems = new ArrayList<>();
        List<ItemStack> nonConsumed = new ArrayList<>();
        if (recipe.mInputs != null) {
            for (ItemStack stack : recipe.mInputs) {
                if (stack == null) continue;
                if (stack.stackSize <= 0) nonConsumed.add(stack);
                else recipeItems.add(stack);
            }
        }
        if (!multisetItemsEquals(recipeItems, info.itemInputs)) return false;
        if (!multisetFluidsEquals(recipe.mFluidInputs, info.fluidInputs)) return false;
        // 不消耗输入：样板里应当出现（类型匹配即可；样板里可能被写成 1 个）
        for (ItemStack need : nonConsumed) {
            boolean found = false;
            for (ItemStack have : info.itemInputs) {
                if (sameItem(need, have)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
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
        // 去掉不消耗输入（stackSize<=0）后再比较
        left.removeIf(s -> s.stackSize <= 0);
        right.removeIf(s -> s.stackSize <= 0);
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
