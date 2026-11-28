package com.gtlinepack;

import com.gtlinepack.common.command.CommandGTLinePack;
import com.gtlinepack.common.machine.MTELinePackUnit;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

public class CommonProxy {

    // preInit "Run before anything else. Read your config, create blocks, items, etc, and register them with the
    // GameRegistry." (Remove if not needed)
    public void preInit(FMLPreInitializationEvent event) {
        Config.synchronizeConfiguration(event.getSuggestedConfigurationFile());

        GTLinePack.LOG.info(Config.greeting);
        GTLinePack.LOG.info("I am GTLinePack at version " + Tags.VERSION);
    }

    /**
     * 在 postInit 阶段注册 MTE。
     * <p>
     * 为什么不在 init：FML 的 init 按 mod 顺序执行（gtlinepack 排在 tenkeitech 之前），
     * 我们 init 时扫描不到后面 mod 要占的 ID，实测和 TenkeiTech 抢 32600 导致其崩溃。
     * postInit 时所有 mod 的 init 都已完成，扫描能看到全部已占 ID。
     * <p>
     * GT 的 CommonMetaTileEntity 会用 sPostloadStarted 拒绝 postInit 之后的构造，
     * 所以这里临时把标志置回 false 再构造，构造完恢复。
     */
    public void postInit(FMLPostInitializationEvent event) {
        int id = findFreeMetaTileId();
        if (id < 0) {
            GTLinePack.LOG.error("找不到空闲的 MetaTileEntity ID，GTLinePack 控制器未注册！");
            return;
        }
        boolean savedPostloadStarted = gregtech.api.GregTechAPI.sPostloadStarted;
        gregtech.api.GregTechAPI.sPostloadStarted = false;
        try {
            String[] hostNames = { "GT 产线装箱机 T1", "GT 产线装箱机 T2", "GT 产线装箱机 T3" };
            for (int tier = 1; tier <= 3; tier++) {
                int hid = tier == 1 ? id : findFreeMetaTileId();
                if (hid < 0) {
                    GTLinePack.LOG.error("找不到空闲 ID，主机 T" + tier + " 未注册！");
                    continue;
                }
                MTELinePackUnit.assignedIds[tier - 1] = hid;
                MTELinePackUnit host = new MTELinePackUnit(
                    hid,
                    "gtlinepack.controller_t" + tier,
                    hostNames[tier - 1],
                    tier);
                if (tier == 1) {
                    MTELinePackUnit.assignedId = hid;
                    MTELinePackUnit.PROTOTYPE = host;
                }
                GTLinePack.LOG.info("GTLinePack controller T" + tier + " registered with MetaTileEntity ID " + hid);
            }

            String[] busNames = { "模块仓 T1", "模块仓 T2", "模块仓 T3" };
            for (int tier = 1; tier <= 3; tier++) {
                int busId = findFreeMetaTileId();
                if (busId < 0) {
                    GTLinePack.LOG.error("找不到空闲 ID，模块仓 T" + tier + " 未注册！");
                    continue;
                }
                MTEHatchLinePackBus.assignedIds[tier - 1] = busId;
                new MTEHatchLinePackBus(busId, "gtlinepack.module_bus_t" + tier, busNames[tier - 1], tier);
                GTLinePack.LOG.info("GTLinePack module bus T" + tier + " registered with MetaTileEntity ID " + busId);
            }
            // MTE 注册完成后注册组装机配方（输出引用 assignedIds）
            com.gtlinepack.common.GTLinePackRecipes.register();
        } catch (Throwable t) {
            GTLinePack.LOG.error("GTLinePack 机器注册失败", t);
        } finally {
            gregtech.api.GregTechAPI.sPostloadStarted = savedPostloadStarted;
        }
    }

    public void init(FMLInitializationEvent event) {}

    private int findFreeMetaTileId() {
        for (int candidate = MTELinePackUnit.ID_RANGE_START; candidate <= MTELinePackUnit.ID_RANGE_END; candidate++) {
            if (gregtech.api.GregTechAPI.METATILEENTITIES[candidate] == null) {
                return candidate;
            }
        }
        // 兜底：在 2049..32766 内找，跳过 GT 保留的 frames/pipes 段
        for (int candidate = 2049; candidate < gregtech.api.GregTechAPI.METATILEENTITIES.length; candidate++) {
            if (candidate >= 4096 && candidate <= 6099) continue;
            if (gregtech.api.GregTechAPI.METATILEENTITIES[candidate] == null) {
                return candidate;
            }
        }
        return -1;
    }

    // register server commands in this event handler (Remove if not needed)
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandGTLinePack());
    }
}
