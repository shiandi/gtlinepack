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

    /** 流体来源 mod：按 Fluid 实现类的根包（ic2.core→ic2, gregtech...→gregtech） */
    public static String fluidMod(FluidStack fs) {
        if (fs == null || fs.getFluid() == null) return "未知";
        String cls = fs.getFluid()
            .getClass()
            .getName();
        if (cls.startsWith("net.minecraft") || cls.startsWith("net.minecraftforge")) return "minecraft/forge";
        int dot = cls.indexOf('.');
        if (dot > 0) {
            String root = cls.substring(0, dot);
            if (root.equals("gregtech")) return "gregtech (GT)";
            if (root.equals("ic2")) return "ic2 (IC2)";
            if (root.equals("appeng")) return "appliedenergistics2";
            return root;
        }
        return cls;
    }

    /** 物品 modid:name。 */
    public static String itemOrigin(ItemStack st) {
        if (st == null || st.getItem() == null) return "?";
        Object id = GameRegistry.findUniqueIdentifierFor(st.getItem());
        return id == null ? st.getUnlocalizedName() : id.toString();
    }

    /** 流体存量标注：X mB / Y mB（区分大小写 B/b，统一 mB）。 */
    public static String fluidAmount(long have, long cap) {
        return "§f" + have + " mB / " + cap + " mB";
    }
}
