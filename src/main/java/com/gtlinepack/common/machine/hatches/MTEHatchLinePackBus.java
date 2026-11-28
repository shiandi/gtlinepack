package com.gtlinepack.common.machine.hatches;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.gtlinepack.common.gui.LinePackBusGui;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.PatternInfo;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/**
 * 模块仓（AE2 样板方案）：
 * <ul>
 * <li>机器槽（0..9）：放 GT 机器；</li>
 * <li>样板槽（10..19）：放 AE2 编码样板（encoded pattern），样板内容即"精确配方"。</li>
 * </ul>
 * 玩家在 AE2 样板终端里编码配方（含扩展版/流体），再把样板放进对应模块。
 */
public class MTEHatchLinePackBus extends MTEHatchInputBus {

    /** 模块（机器）槽位数。 */
    public static final int MODULE_SLOTS = 10;
    /** 样板槽起始下标：机器槽 0..9，样板槽 10..19，辅助（不消耗输入）槽 20..29。 */
    public static final int PATTERN_OFFSET = MODULE_SLOTS;
    public static final int AUX_OFFSET = PATTERN_OFFSET + MODULE_SLOTS;
    /** 使用中的槽位（机器 + 样板）；其余保留。 */
    public static final int USED_SLOTS = AUX_OFFSET + MODULE_SLOTS;
    /** 固定 32 槽：机器 10 + 样板 10 + 保留 12，避免改槽位数导致旧存档加载失败。 */
    public static final int TOTAL_SLOTS = 32;
    /** 由注册时动态分配。 */
    public static int assignedId = -1;

    /** GUI 当前页码（客户端临时状态，不存盘）。 */
    public int clientPage = 0;
    /** 每模块电路配置号（0 = 自动；1..24 指定编程电路配置）。 */
    public final int[] moduleCircuit = new int[MODULE_SLOTS];
    /** 每模块启用状态（false = 停用，调度器跳过，用于防止前线配方抢料）。 */
    public final boolean[] moduleEnabled = new boolean[MODULE_SLOTS];
    /** 控制器写入的运行状态显示（服务端）：State.ordinal * 100 + 进度百分比。 */
    public final int[] clientRuntimeState = new int[MODULE_SLOTS];
    /** 每模块电压档（0 = 自动；多方块用主机供电档，单方块用机器自身 mTier）。 */
    public final int[] moduleVoltage = new int[MODULE_SLOTS];
    /** 每模块并行数（仅多方块主机生效，≥1）。 */
    public final int[] moduleParallel = new int[MODULE_SLOTS];
    /** 控制器写入的每模块电力显示：EUt（服务端）。 */
    public final long[] clientModuleEUt = new long[MODULE_SLOTS];
    /** 控制器写入的每模块电力显示文本（电压档/超频/并行/EUt）。 */
    public final String[] clientPowerInfo = new String[MODULE_SLOTS];
    /** 控制器写入的整机电力汇总文本（本仓口径）。 */
    public String clientPowerSummary = "";
    /** 控制器写入：本仓所有可用配方一起运行的最大耗电 (EU/t)。 */
    public long busPowerMax;
    /** 控制器写入：本仓当前实际耗电 (EU/t)。 */
    public long busPowerCurrent;
    /** 控制器写入：本仓模块可设的电压档上限（=能源仓等级+1）。 */
    public int clientVoltageCap = 14;
    /** 控制器写入的每模块完整诊断文本（机器/状态/缺料原因/电力，多行）。 */
    public final String[] clientModuleDiag = new String[MODULE_SLOTS];

    {
        java.util.Arrays.fill(moduleEnabled, true);
        java.util.Arrays.fill(moduleParallel, 1);
    }

    public MTEHatchLinePackBus(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional, 1, TOTAL_SLOTS);
        // 输入总线默认每 tick 会把物品堆叠并塞到最前面的槽位，导致机器无法按行分开摆放
        disableSort = true;
    }

    public MTEHatchLinePackBus(String aName, int aTier, int aSlots, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aSlots, aDescription, aTextures);
        disableSort = true;
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setBoolean("disableSort", true);
        NBTTagCompound circuitTag = new NBTTagCompound();
        for (int i = 0; i < MODULE_SLOTS; i++) {
            if (moduleCircuit[i] != 0) circuitTag.setInteger("c" + i, moduleCircuit[i]);
            if (!moduleEnabled[i]) circuitTag.setBoolean("off" + i, true);
            if (moduleVoltage[i] != 0) circuitTag.setInteger("v" + i, moduleVoltage[i]);
            if (moduleParallel[i] != 1) circuitTag.setInteger("p" + i, moduleParallel[i]);
        }
        aNBT.setTag("gtlinepack_circuits", circuitTag);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        // 旧存档里没有 disableSort 字段会被读成 false，这里强制关掉自动整理
        disableSort = true;
        NBTTagCompound circuitTag = aNBT.getCompoundTag("gtlinepack_circuits");
        for (int i = 0; i < MODULE_SLOTS; i++) {
            moduleCircuit[i] = circuitTag.getInteger("c" + i);
            moduleEnabled[i] = !circuitTag.getBoolean("off" + i);
            moduleVoltage[i] = circuitTag.getInteger("v" + i);
            moduleParallel[i] = circuitTag.hasKey("p" + i) ? Math.max(1, circuitTag.getInteger("p" + i)) : 1;
        }
    }

    /** 机器槽每个只允许放 1 个；样板槽同理。 */
    @Override
    public int getSlotLimit(int slot) {
        if (slot < USED_SLOTS) return 1;
        return super.getSlotLimit(slot);
    }

    /** 本仓不使用 GT 原生"总线级电路槽"，电路按模块虚拟化（见 CircuitSelectorWidget）。 */
    @Override
    public boolean allowSelectCircuit() {
        return false;
    }

    /**
     * 父类默认 getCircuitSlot() = getSlots(mTier) = (1+1)^2 = 4，会把机器槽 4 当成幽灵电路槽
     * （isValidSlot=false、自动化拒绝放入）。指到保留槽 31，杜绝冲突。
     */
    @Override
    public int getCircuitSlot() {
        return TOTAL_SLOTS - 1;
    }

    /** 0..29（机器/样板/辅助）为有效槽；30/31 保留。 */
    @Override
    public boolean isValidSlot(int aIndex) {
        return aIndex >= 0 && aIndex < USED_SLOTS;
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        if (aIndex < MODULE_SLOTS) {
            return MachineRecognition.validate(aStack)
                .ok();
        }
        if (aIndex < PATTERN_OFFSET + MODULE_SLOTS) {
            return PatternInfo.isEncodedPattern(aStack);
        }
        if (aIndex < AUX_OFFSET + MODULE_SLOTS) {
            // 辅助槽：放"不消耗输入"（模具/电路等），用于配方精确匹配
            return aStack != null;
        }
        return false;
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return true;
    }

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager syncManager, UISettings uiSettings) {
        try {
            return new LinePackBusGui(this).build(data, syncManager, uiSettings);
        } catch (Throwable t) {
            com.gtlinepack.GTLinePack.LOG.error("GTLinePack: 模块仓 GUI 构建失败，回退到标准输入总线界面", t);
            return super.buildUI(data, syncManager, uiSettings);
        }
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEHatchLinePackBus(mName, mTier, mInventory.length, mDescriptionArray, mTextures);
    }

    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer) {
        if (!aBaseMetaTileEntity.isClientSide()) {
            ItemStack held = aPlayer.getHeldItem();
            if (held != null) {
                boolean machine = MachineRecognition.validate(held)
                    .ok();
                boolean pattern = PatternInfo.isEncodedPattern(held);
                if (!machine && !pattern) {
                    aPlayer.addChatMessage(
                        new ChatComponentText(
                            EnumChatFormatting.RED + "不能放入模块仓：" + held.getDisplayName() + " —— 机器或 AE2 编码样板"));
                    return true;
                }
            }
        }
        return super.onRightclick(aBaseMetaTileEntity, aPlayer);
    }

    public int moduleSlot(int index) {
        return index;
    }

    public int patternSlot(int index) {
        return PATTERN_OFFSET + index;
    }

    public int auxSlot(int index) {
        return AUX_OFFSET + index;
    }
}
