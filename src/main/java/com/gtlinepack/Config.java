package com.gtlinepack;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

public class Config {

    public static String greeting = "Hello World";

    /** 模块排除清单：填 MTE 类名或配方池 id（全等匹配，忽略大小写）。 */
    public static String[] moduleBlacklist = new String[0];

    public static void synchronizeConfiguration(File configFile) {
        Configuration configuration = new Configuration(configFile);

        greeting = configuration.getString("greeting", Configuration.CATEGORY_GENERAL, greeting, "How shall I greet?");

        moduleBlacklist = configuration.getStringList(
            "moduleBlacklist",
            "modules",
            new String[0],
            "不接受的模块：MTE 类名或配方池 id（如 gregtech.api.recipe.RecipeMaps.xxx / 类全名），全等匹配");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
