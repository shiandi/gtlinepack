package com.gtlinepack.common.machine;

import net.minecraft.item.ItemStack;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.recipe.RecipeMap;
import gregtech.common.blocks.ItemMachines;

/**
 * 机器模块识别（M3c）：把物品栏里的 GT 机器物品识别成"机器名 / 等级 / 配方池"。
 * <p>
 * 单方块：读 {@link MTETieredMachineBlock#mTier} + {@code getRecipeMap()}。
 * 多方块：RecipeMap 可读，等级要等能源仓模块（M3c 后续实现），这里先标"待定"。
 */
public final class MachineRecognition {

    private MachineRecognition() {}

    /** @return 识别结果描述；不是 GT 机器返回 null。 */
    public static String describe(ItemStack stack) {
        IMetaTileEntity mte = ItemMachines.getMetaTileEntity(stack);
        if (mte == null) return null;

        String name = stack.getDisplayName();
        String recipeMap = "无配方池";
        String tier = "未知";

        RecipeMap<?> map = null;
        if (mte instanceof MTEMultiBlockBase multi) {
            map = multi.getRecipeMap();
            tier = "多方块（等级待能源仓）";
        } else if (mte instanceof MTEBasicMachine basic) {
            map = basic.getRecipeMap();
            tier = "T" + basic.mTier;
        } else if (mte instanceof MTETieredMachineBlock tiered) {
            // MTETieredMachineBlock 本身没有 getRecipeMap，只能拿到等级
            tier = "T" + tiered.mTier;
        }

        if (map != null) recipeMap = map.unlocalizedName;
        return name + " | " + tier + " | " + recipeMap;
    }
}
