package com.gtlinepack.common.machine;

import java.lang.reflect.Method;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

/**
 * 聚变电脑容量门 helper。
 * <p>
 * 对齐 GT5U / GT++：聚变电脑的配方门不是线圈档位，而是
 * {@code recipe FUSION_THRESHOLD > maxEUStore()} 时返回 insufficientStartupPower。
 * 装箱模块机器本身不带能源仓，因此使用该 MK 的理论启动容量
 * {@code capableStartupCanonical()}（反射优先，失败按类名兜底）。
 * FUSION 模式不需要档位槽物品。
 */
public final class SpecialFusionGate {

    private SpecialFusionGate() {}

    /**
     * 识别聚变电脑并返回 FUSION 模式实例；非聚变电脑返回 null。
     */
    public static SpecialMachine match(IMetaTileEntity mte) {
        if (mte == null) return null;
        String cn = mte.getClass()
            .getName();
        boolean isFusion = cn.contains("MTEAdvFusionMk4") || cn.contains("MTEAdvFusionMk5")
            || cn.contains("MTEFusionComputer");
        if (!isFusion) return null;
        return SpecialMachine.makeFusion(capableStartup(mte, cn));
    }

    /**
     * 取该 MK 的理论启动容量：优先反射调用 public {@code long capableStartupCanonical()}，
     * 失败时按类名兜底。
     */
    private static long capableStartup(IMetaTileEntity mte, String cn) {
        try {
            Method m = mte.getClass()
                .getMethod("capableStartupCanonical");
            if (!m.isAccessible()) {
                // public 方法所在类可能非 public（如匿名/内部子类），尽量放开访问；
                // 失败则留给 catch 走类名兜底。
                try {
                    m.setAccessible(true);
                } catch (Throwable ignored) {}
            }
            Object result = m.invoke(mte);
            if (result instanceof Number) return ((Number) result).longValue();
        } catch (Throwable ignored) {}
        return fallbackCapacity(cn);
    }

    /** 反射失败时的类名兜底表（数值来自原版源码 capableStartupCanonical）。 */
    private static long fallbackCapacity(String cn) {
        if (cn.contains("MTEAdvFusionMk5")) return 20_480_000_000L;
        if (cn.contains("MTEAdvFusionMk4")) return 5_120_000_000L;
        if (cn.contains("MTEFusionComputer3")) return 640_000_000L;
        if (cn.contains("MTEFusionComputer2")) return 320_000_000L;
        if (cn.contains("MTEFusionComputer1")) return 160_000_000L;
        return 0L;
    }
}
