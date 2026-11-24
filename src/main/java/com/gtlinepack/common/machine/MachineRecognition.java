package com.gtlinepack.common.machine;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

import net.minecraft.item.ItemStack;

import com.gtlinepack.Config;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.recipe.RecipeMap;
import gregtech.common.blocks.ItemMachines;

/**
 * 机器模块识别（M3c）：判断物品能否作为模块、以及识别出的机器名/等级/配方池。
 * <p>
 * 排除规则（M3c）：
 * <ul>
 * <li>不是 GT 机器；</li>
 * <li>不是加工机器（单方块机器 / 多方块控制器）；</li>
 * <li>没有配方池（{@code getRecipeMap() == null}）；</li>
 * <li>带模式切换的机器（暂不支持，需要先选模式）；</li>
 * <li>配置黑名单里的类名 / 配方池 id。</li>
 * </ul>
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
        public final int tier;
        public final String recipeMapId;

        private Result(Status status, String machineName, int tier, String recipeMapId) {
            this.status = status;
            this.machineName = machineName;
            this.tier = tier;
            this.recipeMapId = recipeMapId;
        }

        public boolean ok() {
            return status == Status.OK;
        }

        /** 失败原因（中文，给玩家看）。 */
        public String reason() {
            switch (status) {
                case NOT_GT:
                    return "不是 GT 机器";
                case NOT_PROCESSING:
                    return "不是加工机器（只接受单方块机器 / 多方块控制器）";
                case NO_RECIPE_MAP:
                    return "没有配方池（可能是发电机、仓、特殊机器）";
                case MULTI_MODE:
                    return "多模式机器暂不支持（需要先确定模式）";
                case BLACKLISTED:
                    return "已在排除清单中（config: moduleBlacklist）";
                default:
                    return "";
            }
        }

        public String describe() {
            if (!ok()) return null;
            return machineName + " | T" + tier + " | " + recipeMapId;
        }

        @Override
        public String toString() {
            return ok() ? describe() : "[" + status + "] " + reason();
        }
    }

    public static Result validate(ItemStack stack) {
        IMetaTileEntity mte = ItemMachines.getMetaTileEntity(stack);
        if (mte == null) return new Result(Status.NOT_GT, null, -1, null);

        String cls = mte.getClass()
            .getName();
        String name = stack.getDisplayName();

        // 只接受加工机器
        boolean processing = mte instanceof MTEBasicMachine || mte instanceof MTEMultiBlockBase;
        if (!processing) return new Result(Status.NOT_PROCESSING, name, -1, null);

        RecipeMap<?> map = null;
        int tier = -1;
        if (mte instanceof MTEMultiBlockBase multi) {
            map = multi.getRecipeMap();
        } else {
            MTEBasicMachine basic = (MTEBasicMachine) mte;
            map = basic.getRecipeMap();
            tier = basic.mTier;
        }

        if (map == null) return new Result(Status.NO_RECIPE_MAP, name, tier, null);

        String mapId = map.unlocalizedName;
        if (isBlacklisted(cls, mapId)) return new Result(Status.BLACKLISTED, name, tier, mapId);
        if (hasModeSwitcher(mte.getClass())) return new Result(Status.MULTI_MODE, name, tier, mapId);

        return new Result(Status.OK, name, tier, mapId);
    }

    /** 兼容旧调用：成功返回描述，失败返回 null。 */
    public static String describe(ItemStack stack) {
        return validate(stack).describe();
    }

    private static boolean isBlacklisted(String className, String recipeMapId) {
        String[] list = Config.moduleBlacklist;
        if (list == null) return false;
        for (String raw : list) {
            if (
                raw == null || raw.trim()
                    .isEmpty()
            ) continue;
            String entry = raw.trim();
            if (entry.equalsIgnoreCase(className) || entry.equalsIgnoreCase(recipeMapId)) return true;
        }
        return false;
    }

    /**
     * 多模式机器探测：类里出现 {@code mode}/{@code setMode}/{@code getMode}/{@code getModes} 这类成员即视为
     * "带模式切换"。（不追求完美，宁可少收，前端聊天会提示原因。）
     */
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

    /** 仅供调试：打印等级（可能 -1）。 */
    public static int tierOf(ItemStack stack) {
        IMetaTileEntity mte = ItemMachines.getMetaTileEntity(stack);
        if (mte instanceof MTETieredMachineBlock tiered) return tiered.mTier;
        return -1;
    }
}
