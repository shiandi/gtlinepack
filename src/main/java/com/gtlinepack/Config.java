package com.gtlinepack;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

public class Config {

    public static String greeting = "Hello World";

    /** 模块排除清单：填 MTE 类名或配方池 id（全等匹配，忽略大小写）。 */
    public static String[] moduleBlacklist = new String[0];

    /** MetaTileEntity ID 扫描起始值：与占用同段的 mod 冲突时改这里错开。注意：改动后旧机器物品/方块失效。 */
    public static int idRangeStart = 32620;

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

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
