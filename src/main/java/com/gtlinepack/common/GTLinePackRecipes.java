package com.gtlinepack.common;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import com.gtlinepack.common.machine.MTELinePackUnit;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackCache;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.recipe.RecipeMaps;

/**
 * 主机 / 模块仓的组装机配方。
 * <p>
 * 全部配方统一用冷僻的集成电路 #23（GT5U 组装机池仅沙岩磨光一条在用，输入输出不撞车），
 * 配合各自不同的输入集合防串配方；材料按档位阶段可获取：
 * T1=LV（钢+LV电路），T2=HV（不锈钢+HV电路），T3=IV（钨钢+IV电路）。
 * 在 postInit 完成 MTE 注册（拿到 assignedIds）后调用。
 */
public final class GTLinePackRecipes {

    private GTLinePackRecipes() {}

    public static void register() {
        ItemStack busT1 = busStack(1);
        ItemStack busT2 = busStack(2);
        ItemStack busT3 = busStack(3);
        ItemStack hostT1 = hostStack(1);
        ItemStack hostT2 = hostStack(2);
        ItemStack hostT3 = hostStack(3);
        if (busT1 == null || hostT1 == null) return; // ID 未分配成功
        registerCaches();
        registerAdvBuses();
        registerExtendedPatternTerminal();

        ItemStack steelPlate = Materials.Steel.getPlates(1);
        ItemStack stainlessPlate = Materials.StainlessSteel.getPlates(1);
        ItemStack tungstenPlate = Materials.TungstenSteel.getPlates(1);

        // ── 模块仓 T1（LV，电路 1）──
        GTValues.RA.stdBuilder()
            .itemInputs(
                Materials.Steel.getPlates(4),
                ItemList.Hull_LV.get(1),
                ItemList.Circuit_Basic.get(2),
                new ItemStack(Blocks.chest, 1))
            .itemOutputs(busT1)
            .fluidInputs(Materials.Tin.getMolten(144))
            .circuit(23)
            .duration(200)
            .eut(30)
            .addTo(RecipeMaps.assemblerRecipes);

        // ── 模块仓 T2（HV，电路 2，由 T1 升级）──
        if (busT2 != null) {
            GTValues.RA.stdBuilder()
                .itemInputs(
                    Materials.StainlessSteel.getPlates(4),
                    ItemList.Hull_HV.get(1),
                    ItemList.Circuit_Advanced.get(2),
                    busT1)
                .itemOutputs(busT2)
                .fluidInputs(Materials.Aluminium.getMolten(144))
                .circuit(23)
                .duration(400)
                .eut(480)
                .addTo(RecipeMaps.assemblerRecipes);
        }

        // ── 模块仓 T3（IV，电路 3，由 T2 升级）──
        if (busT3 != null) {
            GTValues.RA.stdBuilder()
                .itemInputs(
                    Materials.TungstenSteel.getPlates(4),
                    ItemList.Hull_IV.get(1),
                    ItemList.Circuit_Elite.get(2),
                    busT2)
                .itemOutputs(busT3)
                .fluidInputs(Materials.TungstenSteel.getMolten(144))
                .circuit(23)
                .duration(800)
                .eut(7680)
                .addTo(RecipeMaps.assemblerRecipes);
        }

        // ── 主机 T1（LV，电路 4，钢机壳）──
        GTValues.RA.stdBuilder()
            .itemInputs(
                new ItemStack(GregTechAPI.sBlockCasings2, 4, 0),
                ItemList.Hull_LV.get(1),
                ItemList.Circuit_Basic.get(2),
                steelPlate)
            .itemOutputs(hostT1)
            .fluidInputs(Materials.Tin.getMolten(144))
            .circuit(23)
            .duration(300)
            .eut(30)
            .addTo(RecipeMaps.assemblerRecipes);

        // ── 主机 T2（HV，电路 5，洁净不锈钢机壳，由 T1 升级）──
        if (hostT2 != null) {
            GTValues.RA.stdBuilder()
                .itemInputs(
                    new ItemStack(GregTechAPI.sBlockCasings4, 4, 1),
                    ItemList.Hull_HV.get(1),
                    ItemList.Circuit_Advanced.get(2),
                    hostT1)
                .itemOutputs(hostT2)
                .fluidInputs(Materials.Aluminium.getMolten(144))
                .circuit(23)
                .duration(600)
                .eut(480)
                .addTo(RecipeMaps.assemblerRecipes);
        }

        // ── 主机 T3（IV，电路 6，坚固钨钢机壳，由 T2 升级）──
        if (hostT3 != null) {
            GTValues.RA.stdBuilder()
                .itemInputs(
                    new ItemStack(GregTechAPI.sBlockCasings4, 4, 0),
                    ItemList.Hull_IV.get(1),
                    ItemList.Circuit_Elite.get(2),
                    hostT2)
                .itemOutputs(hostT3)
                .fluidInputs(Materials.TungstenSteel.getMolten(144))
                .circuit(23)
                .duration(1200)
                .eut(7680)
                .addTo(RecipeMaps.assemblerRecipes);
        }
    }

    /** 扩展样板终端：便宜合成（LV 即可获取，替代自建编码台）。 */
    private static void registerExtendedPatternTerminal() {
        if (!cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")) return;
        try {
            ItemStack term = appeng.api.AEApi.instance()
                .definitions()
                .parts()
                .patternTerminalEx()
                .maybeStack(1)
                .orNull();
            if (term == null) return;
            cpw.mods.fml.common.registry.GameRegistry.addShapedRecipe(
                term,
                "iri",
                "rpr",
                "iri",
                'i',
                new ItemStack(net.minecraft.init.Items.iron_ingot),
                'r',
                new ItemStack(net.minecraft.init.Items.redstone),
                'p',
                appeng.api.AEApi.instance()
                    .definitions()
                    .materials()
                    .blankPattern()
                    .maybeStack(1)
                    .orNull());
        } catch (Throwable t) {
            com.gtlinepack.GTLinePack.LOG.warn("GTLinePack: 扩展样板终端便宜配方注册失败", t);
        }
    }

    /** 高级模块仓 3 条（8-01）：同档普通模块仓 + 4 板 + 发射器 + 传感器，电路 #23。 */
    private static void registerAdvBuses() {
        ItemStack[] busTiers = { busStack(1), busStack(2), busStack(3) };
        for (int tier = 1; tier <= 3; tier++) {
            int id = MTEHatchLinePackAdvBus.assignedIds[tier - 1];
            if (id < 0 || busTiers[tier - 1] == null) continue;
            ItemStack out = new ItemStack(gregtech.api.GregTechAPI.sBlockMachines, 1, id);
            Materials plate = tier == 1 ? Materials.Steel
                : tier == 2 ? Materials.StainlessSteel : Materials.TungstenSteel;
            ItemList emitter = tier == 1 ? ItemList.Emitter_LV : tier == 2 ? ItemList.Emitter_HV : ItemList.Emitter_IV;
            ItemList sensor = tier == 1 ? ItemList.Sensor_LV : tier == 2 ? ItemList.Sensor_HV : ItemList.Sensor_IV;
            int eut = tier == 1 ? 30 : tier == 2 ? 480 : 7680;
            int dur = tier == 1 ? 8000 : tier == 2 ? 12000 : 18000;
            GTValues.RA.stdBuilder()
                .itemInputs(busTiers[tier - 1].copy(), plate.getPlates(4), emitter.get(1L), sensor.get(1L))
                .itemOutputs(out)
                .fluidInputs(Materials.SolderingAlloy.getMolten(288 * tier))
                .circuit(23)
                .duration(dur)
                .eut(eut)
                .addTo(RecipeMaps.assemblerRecipes);
        }
    }

    /** 缓存仓 6 条（8-04）：流体/物品 × T1-T3，电路统一 #23。 */
    private static void registerCaches() {
        for (int tier = 1; tier <= 3; tier++) {
            ItemStack fluidOut = cacheStack(true, tier);
            ItemStack itemOut = cacheStack(false, tier);
            Materials plateM = tier == 1 ? Materials.Steel
                : tier == 2 ? Materials.StainlessSteel : Materials.TungstenSteel;
            ItemList sensor = tier == 1 ? ItemList.Sensor_LV : tier == 2 ? ItemList.Sensor_HV : ItemList.Sensor_IV;
            ItemList emitter = tier == 1 ? ItemList.Emitter_LV : tier == 2 ? ItemList.Emitter_HV : ItemList.Emitter_IV;
            ItemList pump = tier == 1 ? ItemList.Electric_Pump_LV
                : tier == 2 ? ItemList.Electric_Pump_MV : ItemList.Electric_Pump_HV;
            int eut = tier == 1 ? 30 : tier == 2 ? 480 : 7680;

            if (fluidOut != null) {
                GTValues.RA.stdBuilder()
                    .itemInputs(plateM.getPlates(4), pump.get(1L), sensor.get(1L))
                    .itemOutputs(fluidOut)
                    .fluidInputs(Materials.Glass.getMolten(1152))
                    .circuit(23)
                    .duration(300 + 150 * tier)
                    .eut(eut)
                    .addTo(RecipeMaps.assemblerRecipes);
            }
            if (itemOut != null) {
                GTValues.RA.stdBuilder()
                    .itemInputs(plateM.getPlates(4), new ItemStack(Blocks.chest, 2), emitter.get(1L))
                    .itemOutputs(itemOut)
                    .fluidInputs(Materials.Tin.getMolten(288 * tier))
                    .circuit(23)
                    .duration(300 + 150 * tier)
                    .eut(eut)
                    .addTo(RecipeMaps.assemblerRecipes);
            }
        }
    }

    private static ItemStack cacheStack(boolean fluid, int tier) {
        int id = MTEHatchLinePackCache.assignedIds[fluid ? 0 : 1][tier - 1];
        return id < 0 ? null : new ItemStack(GregTechAPI.sBlockMachines, 1, id);
    }

    private static ItemStack busStack(int tier) {
        int id = MTEHatchLinePackBus.assignedIds[tier - 1];
        return id < 0 ? null : new ItemStack(GregTechAPI.sBlockMachines, 1, id);
    }

    private static ItemStack hostStack(int tier) {
        int id = MTELinePackUnit.assignedIds[tier - 1];
        return id < 0 ? null : new ItemStack(GregTechAPI.sBlockMachines, 1, id);
    }
}
