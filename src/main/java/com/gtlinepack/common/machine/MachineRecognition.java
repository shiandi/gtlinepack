package com.gtlinepack.common.machine;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

import com.gtlinepack.Config;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMap;
import gregtech.common.blocks.ItemMachines;

/**
 * 机器模块识别（M3c）。
 * <p>
 * 单方块机器：等级取 {@code mTier}，标识取配方池 id。<br>
 * 多方块控制器：很多没有静态 RecipeMap 登记，等级也由能源仓决定 → 等级显示 "?"，标识取机器 local name。<br>
 * 排除：非 GT 机器、非加工机器、单方块无配方池、多模式（启发式）、配置黑名单。
 */
public final class MachineRecognition {

    private MachineRecognition() {}

    public enum Status {
        OK,
        NOT_GT,
        NOT_PROCESSING,
        NO_RECIPE_MAP,
        MULTI_MODE,
        BLACKLISTED
    }

    public static final class Result {

        public final Status status;
        public final String machineName;
        /** 单方块机器等级；多方块/未知为 -1。 */
        public final int tier;
        /** 单方块：配方池 id；多方块：机器 local name。 */
        public final String identifier;

        private Result(Status status, String machineName, int tier, String identifier) {
            this(status, machineName, tier, identifier, null);
        }

        private Result(Status status, String machineName, int tier, String identifier, String diagOverride) {
            this.status = status;
            this.machineName = machineName;
            this.tier = tier;
            this.identifier = identifier;
            this.diag = diagOverride;
        }

        /** 附加诊断文本（可为 null）。 */
        private final String diag;

        public boolean ok() {
            return status == Status.OK;
        }

        public String reason() {
            if (diag != null) return diag;
            switch (status) {
                case NOT_GT:
                    return "不是 GT 机器";
                case NOT_PROCESSING:
                    return "不是加工机器（只接受单方块机器 / 多方块控制器）";
                case NO_RECIPE_MAP:
                    return "没有配方池（发电机、仓等不能当模块）";
                case MULTI_MODE:
                    return "多模式机器暂不支持";
                case BLACKLISTED:
                    return "在排除清单里（config: moduleBlacklist）";
                default:
                    return "";
            }
        }

        /** 显示的电压等级名，如 LV / EV；未知为 "?"。 */
        public String tierName() {
            if (tier < 0 || tier >= GTValues.VN.length) return "?";
            return GTValues.VN[tier];
        }

        public String describe() {
            if (!ok()) return null;
            return tierName() + " | " + identifier;
        }
    }

    /**
     * 从物品解析 MTE。依次尝试：
     * 1. GT 官方 ItemMachines 路径；
     * 2. damage 直查 METATILEENTITIES（addon 自带 ItemBlock 但沿用 ID 的情况）；
     * 3. sMachineIDs 表：方块级 ID 偏移 + damage（部分优化 mod 把机器拆成独立方块）；
     * 4. 常见 NBT 键存 ID 的情况。
     */
    public static IMetaTileEntity resolve(ItemStack stack) {
        if (stack == null) return null;
        try {
            IMetaTileEntity mte = ItemMachines.getMetaTileEntity(stack);
            if (mte != null) return mte;
        } catch (Throwable ignored) {}
        int damage = stack.getItemDamage();
        boolean blockItem = Block.getBlockFromItem(stack.getItem()) != null;
        if (blockItem && damage >= 0 && damage < GregTechAPI.METATILEENTITIES.length) {
            IMetaTileEntity direct = GregTechAPI.METATILEENTITIES[damage];
            if (direct != null) return direct;
        }
        try {
            Block block = Block.getBlockFromItem(stack.getItem());
            if (block != null && GregTechAPI.sMachineIDs != null && GregTechAPI.sMachineIDs.containsKey(block)) {
                int id = GregTechAPI.sMachineIDs.get(block)
                    .intValue() + damage;
                if (id >= 0 && id < GregTechAPI.METATILEENTITIES.length) {
                    IMetaTileEntity mte = GregTechAPI.METATILEENTITIES[id];
                    if (mte != null) return mte;
                }
            }
        } catch (Throwable ignored) {}
        try {
            net.minecraft.nbt.NBTTagCompound tag = stack.getTagCompound();
            if (tag != null && Block.getBlockFromItem(stack.getItem()) != null) {
                for (String key : new String[] { "ID", "id", "MachineID", "MetaID", "mteID" }) {
                    if (tag.hasKey(key)) {
                        int id = tag.getInteger(key);
                        if (id >= 0 && id < GregTechAPI.METATILEENTITIES.length) {
                            IMetaTileEntity mte = GregTechAPI.METATILEENTITIES[id];
                            if (mte != null) return mte;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** 类名/包名/继承链任一命中 Steam 即视为蒸汽机器（含 GT++ 蒸汽多方块基类）。 */
    private static boolean isSteamMachine(IMetaTileEntity mte) {
        Class<?> c = mte.getClass();
        while (c != null && c != Object.class) {
            String n = c.getName();
            String sn = c.getSimpleName();
            if (n.contains(".steam.") || sn.startsWith("MTESteam") || sn.startsWith("Steam")) return true;
            c = c.getSuperclass();
        }
        return false;
    }

    public static Result validate(ItemStack stack) {
        IMetaTileEntity mte = resolve(stack);
        if (mte == null) {
            String diag = "不是 GT 机器";
            try {
                diag = diag + "（物品:"
                    + stack.getItem()
                        .getUnlocalizedName()
                    + " meta:"
                    + stack.getItemDamage()
                    + "）";
            } catch (Throwable ignored) {}
            return new Result(Status.NOT_GT, null, -1, null, diag);
        }

        String className = mte.getClass()
            .getName();
        String displayName = stack.getDisplayName();

        // 蒸汽机器不符合本 mod 定位（只收电力机器）
        if (isSteamMachine(mte)) {
            return new Result(Status.NOT_PROCESSING, displayName, -1, className, "蒸汽机器不支持（仅电力机器）");
        }

        // 多方块控制器：优先用 getRecipeMap()（大型化学反应釜等有），没有才退回 local name
        if (mte instanceof MTEMultiBlockBase multi) {
            RecipeMap<?> multiMap = null;
            try {
                multiMap = multi.getRecipeMap();
            } catch (Throwable ignored) {}
            String identifier = multiMap != null ? multiMap.unlocalizedName : multi.getLocalName();
            if (identifier == null || identifier.isEmpty()) {
                identifier = mte.getClass()
                    .getSimpleName();
            }
            if (isBlacklisted(className, identifier)) {
                return new Result(Status.BLACKLISTED, displayName, -1, identifier);
            }
            if (hasModeSwitcher(mte.getClass())) {
                return new Result(Status.MULTI_MODE, displayName, -1, identifier);
            }
            return new Result(Status.OK, displayName, -1, identifier);
        }

        // 单方块机器：必须有配方池
        if (mte instanceof MTEBasicMachine basic) {
            RecipeMap<?> map = basic.getRecipeMap();
            int tier = basic.mTier;
            if (map == null) return new Result(Status.NO_RECIPE_MAP, displayName, tier, null);
            String identifier = map.unlocalizedName;
            if (isBlacklisted(className, identifier)) {
                return new Result(Status.BLACKLISTED, displayName, tier, identifier);
            }
            if (hasModeSwitcher(mte.getClass())) {
                return new Result(Status.MULTI_MODE, displayName, tier, identifier);
            }
            return new Result(Status.OK, displayName, tier, identifier);
        }

        return new Result(Status.NOT_PROCESSING, displayName, -1, null);
    }

    /** 兼容旧调用。 */
    public static String describe(ItemStack stack) {
        return validate(stack).describe();
    }

    /** 是否是可用的"虚拟电路板"物品（GT 集成/可编程电路）。 */
    public static boolean isCircuit(ItemStack stack) {
        if (stack == null) return false;
        String name = stack.getUnlocalizedName();
        return name != null && name.toLowerCase(Locale.ENGLISH)
            .contains("integrated_circuit");
    }

    private static boolean isBlacklisted(String className, String identifier) {
        String[] list = Config.moduleBlacklist;
        if (list == null) return false;
        for (String raw : list) {
            if (
                raw == null || raw.trim()
                    .isEmpty()
            ) continue;
            String entry = raw.trim();
            if (entry.equalsIgnoreCase(className)) return true;
            if (identifier != null && entry.equalsIgnoreCase(identifier)) return true;
        }
        return false;
    }

    /** 多模式探测：类里出现 mode / setMode / getMode / getModes / hasModes 即视为带模式切换。 */
    private static boolean hasModeSwitcher(Class<?> clazz) {
        for (Class<?> c = clazz; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                String n = f.getName()
                    .toLowerCase(Locale.ENGLISH);
                if (n.equals("mode") || n.equals("mmode") || n.equals("modes")) return true;
            }
            for (Method m : c.getDeclaredMethods()) {
                String n = m.getName()
                    .toLowerCase(Locale.ENGLISH);
                if (n.equals("getmode") || n.equals("setmode") || n.equals("getmodes") || n.equals("hasmodes")) {
                    return true;
                }
            }
        }
        return false;
    }
}
