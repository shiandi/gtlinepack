package com.gtlinepack;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

public class Config {

    public static String greeting = "Hello World";

    /** 模块排除清单：填 MTE 类名或配方池 id（全等匹配，忽略大小写）。 */
    public static String[] moduleBlacklist = new String[0];

    /** MetaTileEntity ID 扫描起始值：与占用同段的 mod 冲突时改这里错开。注意：改动后旧机器物品/方块失效。 */
    public static int idRangeStart = 32620;

    // ── 缓存仓（阶段八 8-03）：槽数/容量全部可配；改后新放置的仓生效 ──
    /** 流体缓存仓每档槽数 T1/T2/T3 */
    public static int[] cacheFluidSlots = { 8, 16, 32 };
    /** 流体缓存仓每槽容量 mB T1/T2/T3 */
    public static long[] cacheFluidCapacity = { 1_000_000L, 10_000_000L, 100_000_000L };
    /** 物品缓存仓每档槽数 T1/T2/T3 */
    public static int[] cacheItemSlots = { 16, 32, 32 };
    /** 物品缓存仓每格堆叠上限 T1/T2/T3（oversized=false 时强制 64） */
    public static int[] cacheItemStackLimit = { 1024, 2048, 4096 };
    /** 物品超单格堆叠（>64）开关；实测不兼容可关为 64/槽 保底 */
    public static boolean cacheItemOversized = true;
    /** 每种缓存仓单结构数量上限（0=不限） */
    public static int cacheMaxPerStructure = 8;

    public static File configFile;
    public static Configuration configuration;

    public static void synchronizeConfiguration(File configFile) {
        Config.configFile = configFile;
        Configuration configuration = new Configuration(configFile);
        Config.configuration = configuration;

        greeting = configuration.getString("greeting", Configuration.CATEGORY_GENERAL, greeting, "How shall I greet?");

        moduleBlacklist = configuration.getStringList(
            "moduleBlacklist",
            "modules",
            new String[0],
            "不接受的模块：MTE 类名或配方池 id（如 gregtech.api.recipe.RecipeMaps.xxx / 类全名），全等匹配");

        idRangeStart = configuration.getInt(
            "idRangeStart",
            "ids",
            32620,
            1,
            32700,
            "本 mod 控制器/模块仓动态分配 MetaTileEntity ID 的起始值（顺序：主机T1→模块仓T1-T3→主机T2/T3）。"
                + "与其他 mod 撞号时改这里错开；改动后旧物品/旧方块需重新 give 放置。");

        String[] cacheCat = { "cache" };
        cacheFluidSlots[0] = configuration.getInt("fluidSlotsT1", "cache", 8, 1, 64, "流体缓存仓 T1 槽数（改动对新放置的仓生效）");
        cacheFluidSlots[1] = configuration.getInt("fluidSlotsT2", "cache", 16, 1, 64, "流体缓存仓 T2 槽数");
        cacheFluidSlots[2] = configuration.getInt("fluidSlotsT3", "cache", 32, 1, 64, "流体缓存仓 T3 槽数");
        cacheFluidCapacity[0] = configuration
            .getInt("fluidCapacityT1", "cache", 1000000, 1, 1000000000, "流体缓存仓 T1 每槽容量 mB");
        cacheFluidCapacity[1] = configuration
            .getInt("fluidCapacityT2", "cache", 10000000, 1, 1000000000, "流体缓存仓 T2 每槽容量 mB");
        cacheFluidCapacity[2] = configuration
            .getInt("fluidCapacityT3", "cache", 100000000, 1, 1000000000, "流体缓存仓 T3 每槽容量 mB");
        cacheItemSlots[0] = configuration.getInt("itemSlotsT1", "cache", 16, 1, 108, "物品缓存仓 T1 槽数");
        cacheItemSlots[1] = configuration.getInt("itemSlotsT2", "cache", 32, 1, 108, "物品缓存仓 T2 槽数");
        cacheItemSlots[2] = configuration.getInt("itemSlotsT3", "cache", 32, 1, 108, "物品缓存仓 T3 槽数");
        cacheItemStackLimit[0] = configuration
            .getInt("itemStackLimitT1", "cache", 1024, 1, 1_000_000, "物品缓存仓 T1 每格堆叠上限");
        cacheItemStackLimit[1] = configuration
            .getInt("itemStackLimitT2", "cache", 2048, 1, 1_000_000, "物品缓存仓 T2 每格堆叠上限");
        cacheItemStackLimit[2] = configuration
            .getInt("itemStackLimitT3", "cache", 4096, 1, 1_000_000, "物品缓存仓 T3 每格堆叠上限");
        cacheItemOversized = configuration
            .getBoolean("itemOversizedStacks", "cache", true, "允许物品缓存仓单格超过原版 64 堆叠；若与渲染/管道不兼容改 false 即回退 64/槽");
        cacheMaxPerStructure = configuration.getInt("maxPerStructure", "cache", 8, 0, 64, "每种缓存仓单结构数量上限，0=不限");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
