package com.gtlinepack.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiScreen;
import net.minecraftforge.common.config.ConfigElement;
import net.minecraftforge.common.config.Configuration;

import com.gtlinepack.Config;
import com.gtlinepack.GTLinePack;

import cpw.mods.fml.client.config.GuiConfig;
import cpw.mods.fml.client.config.IConfigElement;

/**
 * GTLinePack 游戏内配置界面（模组列表 → GTLinePack → 配置）。
 * 保存后重新读取配置（容量/开关等热值立即生效；槽数/ID 段需重放方块或重启）。
 */
public class ModGuiConfig extends GuiConfig {

    public ModGuiConfig(GuiScreen guiScreen) {
        super(guiScreen, elements(), GTLinePack.MODID, false, false, "GTLinePack 配置");
    }

    private static List<IConfigElement> elements() {
        List<IConfigElement> list = new ArrayList<>();
        if (Config.configuration == null) return list;
        Configuration c = Config.configuration;
        for (String cat : c.getCategoryNames()) {
            if (cat.startsWith("$")) continue;
            list.add(new ConfigElement<>(c.getCategory(cat)));
        }
        return list;
    }

    @Override
    public void onGuiClosed() {
        super.onGuiClosed();
        try {
            if (Config.configFile != null) {
                Config.synchronizeConfiguration(Config.configFile);
                GTLinePack.LOG.info("GTLinePack: 配置已在游戏内保存并重载");
            }
        } catch (Throwable t) {
            GTLinePack.LOG.error("GTLinePack: 游戏内配置重载失败", t);
        }
    }
}
