package com.gtlinepack;

import com.gtlinepack.common.command.CommandGTLinePack;
import com.gtlinepack.common.machine.MTELinePackUnit;

import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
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
     * 在 LoadComplete 阶段注册 MTE：此时其他 mod 的 preInit/init/postInit 都跑完了，
     * 扫描 GregTechAPI.METATILEENTITIES 找空闲 ID，避免和 addon 撞 ID。
     */
    public void loadComplete(FMLLoadCompleteEvent event) {
        int id = -1;
        for (int candidate = MTELinePackUnit.ID_RANGE_START; candidate <= MTELinePackUnit.ID_RANGE_END; candidate++) {
            if (gregtech.api.GregTechAPI.METATILEENTITIES[candidate] == null) {
                id = candidate;
                break;
            }
        }
        if (id < 0) {
            GTLinePack.LOG.error("找不到空闲的 MetaTileEntity ID，GTLinePack 控制器未注册！");
            return;
        }
        MTELinePackUnit.assignedId = id;
        MTELinePackUnit.PROTOTYPE = new MTELinePackUnit(id, "gtlinepack.controller", "GT 产线装箱机");
        GTLinePack.LOG.info("GTLinePack controller registered with MetaTileEntity ID " + id);
    }

    // load "Do your mod setup. Build whatever data structures you care about. Register recipes." (Remove if not needed)
    public void init(FMLInitializationEvent event) {}

    // postInit "Handle interaction with other mods, complete your setup based on this." (Remove if not needed)
    public void postInit(FMLPostInitializationEvent event) {}

    // register server commands in this event handler (Remove if not needed)
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandGTLinePack());
    }
}
