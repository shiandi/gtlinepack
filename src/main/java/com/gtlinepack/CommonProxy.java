package com.gtlinepack;

import com.gtlinepack.common.command.CommandGTLinePack;
import com.gtlinepack.common.machine.MTELinePackUnit;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackCache;
import com.gtlinepack.common.machine.hatches.MTEPatternEncoder;

import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

public class CommonProxy {

    // preInit "Run before anything else. Read your config, create blocks, items, etc, and register them with the
    // GameRegistry." (Remove if not needed)
    public void preInit(FMLPreInitializationEvent event) {
        Config.synchronizeConfiguration(event.getSuggestedConfigurationFile());
        com.gtlinepack.common.item.ItemRecipeCard.instance = new com.gtlinepack.common.item.ItemRecipeCard();
        cpw.mods.fml.common.registry.GameRegistry
            .registerItem(com.gtlinepack.common.item.ItemRecipeCard.instance, "gtlp_recipe_card");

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
        // 防御：GregTech 未加载时优雅跳过（不崩服），CI 或误装场景可诊断
        if (!cpw.mods.fml.common.Loader.isModLoaded("gregtech")) {
            GTLinePack.LOG.warn("GTLinePack: 未找到 gregtech，跳过机器注册（本 mod 依赖 GT5U）");
            return;
        }
        boolean savedPostloadStarted = gregtech.api.GregTechAPI.sPostloadStarted;
        gregtech.api.GregTechAPI.sPostloadStarted = false;
        try {
            // 每台机器独立 try：任何一台失败不影响其余注册
            try {
                int host1 = findFreeMetaTileId();
                MTELinePackUnit.assignedId = host1;
                MTELinePackUnit.assignedIds[0] = host1;
                MTELinePackUnit.PROTOTYPE = new MTELinePackUnit(host1, "gtlinepack.controller_t1", "GT 产线装箱机 T1", 1);
            } catch (Throwable t) {
                GTLinePack.LOG.error("GTLinePack 主机 T1 注册失败", t);
            }

            String[] busNames = { "模块仓 T1", "模块仓 T2", "模块仓 T3" };
            for (int tier = 1; tier <= 3; tier++) {
                try {
                    int busId = findFreeMetaTileId();
                    MTEHatchLinePackBus.assignedIds[tier - 1] = busId;
                    new MTEHatchLinePackBus(busId, "gtlinepack.module_bus_t" + tier, busNames[tier - 1], tier);
                } catch (Throwable t) {
                    GTLinePack.LOG.error("GTLinePack 模块仓 T" + tier + " 注册失败", t);
                }
            }

            for (int tier = 2; tier <= 3; tier++) {
                try {
                    int hid = findFreeMetaTileId();
                    MTELinePackUnit.assignedIds[tier - 1] = hid;
                    new MTELinePackUnit(hid, "gtlinepack.controller_t" + tier, "GT 产线装箱机 T" + tier, tier);
                } catch (Throwable t) {
                    GTLinePack.LOG.error("GTLinePack 主机 T" + tier + " 注册失败", t);
                }
            }
            for (int kind = 0; kind < 2; kind++) {
                boolean fluid = kind == 0;
                for (int tier = 1; tier <= 3; tier++) {
                    try {
                        int cid = findFreeMetaTileId();
                        MTEHatchLinePackCache.assignedIds[kind][tier - 1] = cid;
                        new MTEHatchLinePackCache(
                            cid,
                            "gtlinepack.cache_" + (fluid ? "fluid" : "item") + "_t" + tier,
                            (fluid ? "流体缓存仓 T" : "物品缓存仓 T") + tier,
                            tier,
                            fluid);
                        GTLinePack.LOG
                            .info("GTLinePack cache hatch " + (fluid ? "fluid" : "item") + " T" + tier + " id " + cid);
                    } catch (Throwable t) {
                        GTLinePack.LOG.error("GTLinePack 缓存仓 " + (fluid ? "流体" : "物品") + " T" + tier + " 注册失败", t);
                    }
                }
            }
            String[] advNames = { "高级模块仓 T1", "高级模块仓 T2", "高级模块仓 T3" };
            for (int tier = 1; tier <= 3; tier++) {
                try {
                    int aid = findFreeMetaTileId();
                    MTEHatchLinePackAdvBus.assignedIds[tier - 1] = aid;
                    new MTEHatchLinePackAdvBus(aid, "gtlinepack.advbus_t" + tier, advNames[tier - 1], tier);
                    GTLinePack.LOG.info("GTLinePack adv bus T" + tier + " id " + aid);
                } catch (Throwable t) {
                    GTLinePack.LOG.error("GTLinePack 高级模块仓 T" + tier + " 注册失败", t);
                }
            }
            try {
                int encId = findFreeMetaTileId();
                MTEPatternEncoder.assignedId = encId;
                new MTEPatternEncoder(encId, "gtlinepack.pattern_encoder", "样板编码台");
                GTLinePack.LOG.info("GTLinePack pattern encoder id " + encId);
            } catch (Throwable t) {
                GTLinePack.LOG.error("GTLinePack 编码台注册失败", t);
            }
        } finally {
            gregtech.api.GregTechAPI.sPostloadStarted = savedPostloadStarted;
        }

        GTLinePack.LOG.info(
            "GTLinePack IDs: hostT1={} hostT2={} hostT3={} busT1={} busT2={} busT3={} (idRangeStart={})",
            MTELinePackUnit.assignedIds[0],
            MTELinePackUnit.assignedIds[1],
            MTELinePackUnit.assignedIds[2],
            MTEHatchLinePackBus.assignedIds[0],
            MTEHatchLinePackBus.assignedIds[1],
            MTEHatchLinePackBus.assignedIds[2],
            com.gtlinepack.Config.idRangeStart);

        try {
            com.gtlinepack.common.GTLinePackRecipes.register();
        } catch (Throwable t) {
            GTLinePack.LOG.error("GTLinePack 配方注册失败", t);
        }
    }

    public void init(FMLInitializationEvent event) {}

    private int findFreeMetaTileId() {
        int start = com.gtlinepack.Config.idRangeStart;
        int end = Math.min(start + 140, gregtech.api.GregTechAPI.METATILEENTITIES.length - 2);
        for (int candidate = start; candidate <= end; candidate++) {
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
