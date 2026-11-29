package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import cpw.mods.fml.common.registry.GameRegistry;

/** 排查用 tooltip：标明流体/物品的 mod 来源与注册名（区分 IC2 蒸汽 / GT 蒸汽等）。 */
public final class TooltipUtil {

    private TooltipUtil() {}

    /** 流体注册名（如 steam / ic2steam），用于区分同名不同 mod。 */
    public static String fluidRegistry(Fluid f) {
        if (f == null) return "?";
        String n = FluidRegistry.getFluidName(f);
        return n == null ? f.getName() : n;
    }

    /** 流体来源 mod 猜测 + 注册名。 */
    public static String fluidOrigin(FluidStack fs) {
        if (fs == null || fs.getFluid() == null) return "?";
        String reg = fluidRegistry(fs.getFluid());
        return modOf(reg) + " §f[" + reg + "]";
    }

    /** 物品 modid:name。 */
    public static String itemOrigin(ItemStack st) {
        if (st == null || st.getItem() == null) return "?";
        Object id = GameRegistry.findUniqueIdentifierFor(st.getItem());
        return id == null ? st.getUnlocalizedName() : id.toString();
    }

    private static String modOf(String reg) {
        if (reg == null) return "§b?";
        String lower = reg.toLowerCase();
        if (lower.startsWith("ic2")) return "§bIC2";
        if (lower.startsWith("gt.") || lower.startsWith("gregtech")) return "§bGT";
        if (lower.startsWith("ae2") || lower.startsWith("applied")) return "§bAE2";
        return "§b" + reg;
    }

    /** 流体存量标注：X mB / Y mB（区分大小写 B/b，统一 mB）。 */
    public static String fluidAmount(long have, long cap) {
        return "§f" + have + " mB / " + cap + " mB";
    }
}
