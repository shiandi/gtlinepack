package com.gtlinepack.common.item;

import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * 低阶配方卡（阶段10）：LV 即可合成的廉价配方载体，与 AE2 编码样板双载体并存。
 * 空白卡无 NBT；经 LV 编码台写入配方后带 {@code gtlpRecipe} NBT，可放进模块仓当样板用。
 */
public class ItemRecipeCard extends Item {

    public static ItemRecipeCard instance;

    public ItemRecipeCard() {
        setUnlocalizedName("gtlinepack.recipe_card");
        setTextureName("paper");
        setCreativeTab(CreativeTabs.tabMisc);
        setMaxStackSize(16);
    }

    /** 是否为本 mod 配方卡（空白或已编码）。 */
    public static boolean isCard(ItemStack stack) {
        return stack != null && stack.getItem() == instance;
    }

    /** 是否为已编码配方卡。 */
    public static boolean isEncodedCard(ItemStack stack) {
        return isCard(stack) && stack.hasTagCompound()
            && stack.getTagCompound()
                .hasKey("gtlpRecipe");
    }
}
