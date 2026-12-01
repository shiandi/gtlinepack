package com.gtlinepack.common.machine;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;

import com.gtlinepack.common.item.ItemRecipeCard;

import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEFluidStack;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;

/**
 * AE2 编码样板（encoded pattern）的解码结果：精确的输入/输出物品与流体。
 * <p>
 * 使用 AE2 的样板物品作为"配方规格"：玩家在 AE2 样板终端（含扩展版/AE2FC 流体）里编码好后放进模块仓，
 * 这里只负责解码并展示（调度器后续按它匹配 GTRecipe）。
 * <p>
 * 流体识别用 AE2FC 的 {@code ItemFluidDrop}（软依赖：按类名判断 + 读 NBT，不硬链接 AE2FC）。
 */
public final class PatternInfo {

    /** AE2FC 流体占位物品的类名。 */
    private static final String FLUID_DROP_CLASS = "com.glodblock.github.common.item.ItemFluidDrop";

    public final List<ItemStack> itemInputs = new ArrayList<>();
    public final List<ItemStack> itemOutputs = new ArrayList<>();
    public final List<FluidStack> fluidInputs = new ArrayList<>();
    public final List<FluidStack> fluidOutputs = new ArrayList<>();
    /** 样板 NBT 里携带的配方池提示（Ultimate Pattern: tenkeitechPatternMode.recipeMap）。 */
    public String recipeMapHint;

    private PatternInfo() {}

    /** 是否为可用配方载体（AE2 编码样板 或 本 mod 已编码配方卡）。 */
    public static boolean isPattern(ItemStack stack) {
        return isEncodedPattern(stack) || ItemRecipeCard.isEncodedCard(stack);
    }

    /** 是否为 AE2 编码样板（不是空白样板）。 */
    public static boolean isEncodedPattern(ItemStack stack) {
        if (stack == null || !(stack.getItem() instanceof ICraftingPatternItem)) return false;
        return stack.hasTagCompound();
    }

    /** 解码样板；失败/非样板返回 null。 */
    public static PatternInfo decode(ItemStack stack, World world) {
        if (ItemRecipeCard.isEncodedCard(stack)) return readCard(stack);
        if (!isEncodedPattern(stack)) return null;
        try {
            ICraftingPatternDetails details = ((ICraftingPatternItem) stack.getItem()).getPatternForItem(stack, world);
            if (details == null) return null;
            PatternInfo info = new PatternInfo();
            info.recipeMapHint = readMapHint(stack);
            // 优先走 AEStack 通道：Ultimate Pattern（tenkeitechPatternMode）的流体在 IAEStack 里，
            // 只读 IAEItemStack 会丢掉流体（表现为"没有任何显示"）。
            boolean usedAE = collectAE(details.getCondensedAEInputs(), info.itemInputs, info.fluidInputs)
                | collectAE(details.getCondensedAEOutputs(), info.itemOutputs, info.fluidOutputs);
            if (!usedAE) {
                collect(details.getCondensedInputs(), info.itemInputs, info.fluidInputs);
                collect(details.getCondensedOutputs(), info.itemOutputs, info.fluidOutputs);
            }
            return info;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 读取已编码配方卡。 */
    private static PatternInfo readCard(ItemStack stack) {
        try {
            NBTTagCompound tag = stack.getTagCompound()
                .getCompoundTag("gtlpRecipe");
            PatternInfo info = new PatternInfo();
            info.recipeMapHint = tag.hasKey("pool") ? tag.getString("pool") : null;
            readItems(tag.getTagList("inItems", 10), info.itemInputs);
            readItems(tag.getTagList("outItems", 10), info.itemOutputs);
            readFluids(tag.getTagList("inFluids", 10), info.fluidInputs);
            readFluids(tag.getTagList("outFluids", 10), info.fluidOutputs);
            return info;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void readItems(NBTTagList list, List<ItemStack> out) {
        for (int i = 0; i < list.tagCount(); i++) {
            ItemStack st = ItemStack.loadItemStackFromNBT(list.getCompoundTagAt(i));
            if (st != null) out.add(st);
        }
    }

    private static void readFluids(NBTTagList list, List<FluidStack> out) {
        for (int i = 0; i < list.tagCount(); i++) {
            FluidStack fs = FluidStack.loadFluidStackFromNBT(list.getCompoundTagAt(i));
            if (fs != null) out.add(fs);
        }
    }

    /** 编码台用：直接由输入/输出列表写卡。 */
    public static void writeCardFromIO(ItemStack card, List<ItemStack> in, List<ItemStack> out, String pool) {
        NBTTagCompound root = card.hasTagCompound() ? card.getTagCompound() : new NBTTagCompound();
        NBTTagCompound tag = new NBTTagCompound();
        if (pool != null) tag.setString("pool", pool);
        tag.setTag("inItems", writeItemList(in));
        tag.setTag("outItems", writeItemList(out));
        tag.setTag("inFluids", new NBTTagList());
        tag.setTag("outFluids", new NBTTagList());
        root.setTag("gtlpRecipe", tag);
        card.setTagCompound(root);
    }

    private static NBTTagList writeItemList(List<ItemStack> list) {
        NBTTagList l = new NBTTagList();
        for (ItemStack st : list) {
            if (st == null || st.stackSize <= 0) continue;
            NBTTagCompound t = new NBTTagCompound();
            st.writeToNBT(t);
            l.appendTag(t);
        }
        return l;
    }

    /** 把一条 GTRecipe 写入空白配方卡（编码台用）。 */
    public static void writeCard(ItemStack card, gregtech.api.util.GTRecipe recipe, String pool) {
        NBTTagCompound root = card.hasTagCompound() ? card.getTagCompound() : new NBTTagCompound();
        NBTTagCompound tag = new NBTTagCompound();
        if (pool != null) tag.setString("pool", pool);
        tag.setTag("inItems", writeItems(recipe.mInputs, true));
        tag.setTag("outItems", writeItems(recipe.mOutputs, false));
        tag.setTag("inFluids", writeFluids(recipe.mFluidInputs));
        tag.setTag("outFluids", writeFluids(recipe.mFluidOutputs));
        root.setTag("gtlpRecipe", tag);
        card.setTagCompound(root);
    }

    private static NBTTagList writeItems(ItemStack[] arr, boolean consumedOnly) {
        NBTTagList list = new NBTTagList();
        if (arr != null) for (ItemStack st : arr) {
            if (st == null) continue;
            if (consumedOnly && st.stackSize <= 0) continue;
            if (!consumedOnly && st.stackSize <= 0) continue;
            NBTTagCompound t = new NBTTagCompound();
            st.writeToNBT(t);
            list.appendTag(t);
        }
        return list;
    }

    private static NBTTagList writeFluids(FluidStack[] arr) {
        NBTTagList list = new NBTTagList();
        if (arr != null) for (FluidStack fs : arr) {
            if (fs == null || fs.amount <= 0) continue;
            NBTTagCompound t = new NBTTagCompound();
            fs.writeToNBT(t);
            list.appendTag(t);
        }
        return list;
    }

    private static String readMapHint(ItemStack stack) {
        try {
            NBTTagCompound tag = stack.getTagCompound();
            if (tag == null) return null;
            if (tag.hasKey("tenkeitechPatternMode")) {
                NBTTagCompound mode = tag.getCompoundTag("tenkeitechPatternMode");
                if (mode.hasKey("recipeMap")) return mode.getString("recipeMap");
            }
            if (tag.hasKey("recipeMap")) return tag.getString("recipeMap");
        } catch (Throwable ignored) {}
        return null;
    }

    /** 读取 IAEStack 通道（支持物品 + 流体）。返回是否读到任何内容。 */
    private static boolean collectAE(IAEStack<?>[] stacks, List<ItemStack> items, List<FluidStack> fluids) {
        if (stacks == null || stacks.length == 0) return false;
        boolean any = false;
        for (IAEStack<?> ae : stacks) {
            if (ae == null) continue;
            long size = ae.getStackSize();
            if (ae instanceof IAEFluidStack fluidStack) {
                FluidStack fluid = fluidStack.getFluidStack();
                if (fluid == null) continue;
                FluidStack copy = fluid.copy();
                copy.amount = (int) Math.min(Integer.MAX_VALUE, size);
                fluids.add(copy);
                any = true;
            } else if (ae instanceof IAEItemStack itemStack) {
                ItemStack stack = itemStack.getItemStack();
                if (stack == null) continue;
                ItemStack copy = stack.copy();
                copy.stackSize = (int) Math.min(Integer.MAX_VALUE, Math.max(1, size));
                items.add(copy);
                any = true;
            }
        }
        return any;
    }

    private static void collect(IAEItemStack[] stacks, List<ItemStack> items, List<FluidStack> fluids) {
        if (stacks == null) return;
        for (IAEItemStack ae : stacks) {
            if (ae == null) continue;
            ItemStack stack = ae.getItemStack();
            if (stack == null) continue;
            FluidStack fluid = asFluid(stack);
            if (fluid != null) {
                fluid.amount = (int) Math.min(Integer.MAX_VALUE, ae.getStackSize());
                fluids.add(fluid);
            } else {
                ItemStack copy = stack.copy();
                copy.stackSize = (int) Math.min(Integer.MAX_VALUE, Math.max(1, ae.getStackSize()));
                items.add(copy);
            }
        }
    }

    /** AE2FC 流体占位物品 → FluidStack；不是则返回 null。 */
    private static FluidStack asFluid(ItemStack stack) {
        try {
            if (
                !stack.getItem()
                    .getClass()
                    .getName()
                    .equals(FLUID_DROP_CLASS)
            ) {
                return null;
            }
            NBTTagCompound tag = stack.getTagCompound();
            if (tag == null || !tag.hasKey("Fluid")) return null;
            return FluidStack.loadFluidStackFromNBT(tag.getCompoundTag("Fluid"));
        } catch (Throwable t) {
            return null;
        }
    }
}
