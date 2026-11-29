package com.gtlinepack.common.machine.hatches;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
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

    /** 数组容量：按最大档 T3=32 分配。 */
    public static final int MAX_MODULES = 32;
    /** 三档注册 ID（T1/T2/T3）。 */
    public static final int[] assignedIds = { -1, -1, -1 };
    /** 本仓模块数（T1=8 / T2=16 / T3=32）。 */
    public final int moduleCount;
    /** 样板槽起始下标（T1=10 保持旧存档布局）。 */
    public final int patternBase;
    /** 辅助槽起始下标。 */
    public final int auxBase;
    /** 电路保留槽。 */
    public final int circuitSlotIndex;
    /** 库存总槽数（T1=32 冻结兼容旧存档）。 */
    public final int totalSlots;
    /** 仓档位：T1=8 模块 / T2=16 / T3=32。主机向下兼容。 */
    public final int busTier;

    /** 按档位取 (moduleCount, patternBase, auxBase, total)。 */
    public static int[] tierCfg(int tier) {
        switch (tier) {
            case 2:
                return new int[] { 16, 16, 32, 50 };
            case 3:
                return new int[] { 32, 32, 64, 98 };
            default:
                return new int[] { 8, 10, 20, 32 };
        }
    }

    /** 按总槽数反推档位配置（newMetaEntity 拷贝时用）。 */
    public static int[] cfgFromTotal(int total) {
        if (total == 50 || total == 66) return tierCfg(2);
        if (total == 98 || total == 130) return tierCfg(3);
        return tierCfg(1);
    }

    /** GUI 当前页码（客户端临时状态，不存盘）。 */
    public int clientPage = 0;
    /** 每模块电路配置号（0 = 自动；1..24 指定编程电路配置）。 */
    public final int[] moduleCircuit = new int[MAX_MODULES];
    /** 每模块配方池覆盖（""/null=自动：hint→静态池→全局反查；否则强制该池 id）。 */
    public final String[] modulePool = new String[MAX_MODULES];
    /** 每模块启用状态（false = 停用，调度器跳过，用于防止前线配方抢料）。 */
    public final boolean[] moduleEnabled = new boolean[MAX_MODULES];
    /** 控制器写入的运行状态显示（服务端）：State.ordinal * 100 + 进度百分比。 */
    public final int[] clientRuntimeState = new int[MAX_MODULES];
    /** 每模块电压档（0 = 自动；多方块用主机供电档，单方块用机器自身 mTier）。 */
    public final int[] moduleVoltage = new int[MAX_MODULES];
    /** 每模块并行数（仅多方块主机生效，≥1）。 */
    public final int[] moduleParallel = new int[MAX_MODULES];
    /** 控制器写入的每模块电力显示：EUt（服务端）。 */
    public final long[] clientModuleEUt = new long[MAX_MODULES];
    /** 控制器写入的每模块电力显示文本（电压档/超频/并行/EUt）。 */
    public final String[] clientPowerInfo = new String[MAX_MODULES];
    /** 控制器写入的整机电力汇总文本（本仓口径）。 */
    public String clientPowerSummary = "";
    /** 控制器写入：本仓所有可用配方一起运行的最大耗电 (EU/t)。 */
    public long busPowerMax;
    /** 控制器写入：本仓当前实际耗电 (EU/t)。 */
    public long busPowerCurrent;
    /** 控制器每 tick 刷新：被成型主机托管的心跳时间（worldTime，服务器侧）。 */
    public long lastHostBeat = -100;
    /** 同步到客户端的托管标志（1=被成型主机托管）。 */
    public int clientHosted;
    /** 控制器写入：本仓模块可设的电压档上限（=能源仓等级+1）。 */
    public int clientVoltageCap = 14;
    /** 控制器写入：并行上限（主机档 T1=32 / T2=128 / T3=256）。 */
    public int clientParallelCap = 32;
    /** 控制器写入的每模块完整诊断文本（机器/状态/缺料原因/电力，多行）。 */
    public final String[] clientModuleDiag = new String[MAX_MODULES];

    {
        java.util.Arrays.fill(moduleEnabled, true);
        java.util.Arrays.fill(moduleParallel, 1);
    }

    public MTEHatchLinePackBus(int aID, String aName, String aNameRegional, int tier) {
        this(aID, aName, aNameRegional, tier, tierCfg(tier));
    }

    /** 通用注册构造：高级仓子类传入自定义几何 cfg = (moduleCount, patternBase, auxBase, totalSlots)。 */
    protected MTEHatchLinePackBus(int aID, String aName, String aNameRegional, int tier, int[] cfg) {
        super(aID, aName, aNameRegional, 1, cfg[3] + cfg[0]);
        moduleCount = cfg[0];
        patternBase = cfg[1];
        auxBase = cfg[2];
        totalSlots = cfg[3];
        circuitSlotIndex = cfg[3] - 1;
        busTier = tier;
        // 输入总线默认每 tick 会把物品堆叠并塞到最前面的槽位，导致机器无法按行分开摆放
        disableSort = true;
    }

    /** 通用拷贝构造（newMetaEntity）。 */
    protected MTEHatchLinePackBus(String aName, int tier, String[] aDescription, ITexture[][][] aTextures, int[] cfg) {
        super(aName, 1, cfg[3] + cfg[0], aDescription, aTextures);
        moduleCount = cfg[0];
        patternBase = cfg[1];
        auxBase = cfg[2];
        totalSlots = cfg[3];
        circuitSlotIndex = cfg[3] - 1;
        busTier = tier;
        disableSort = true;
    }

    public MTEHatchLinePackBus(String aName, int aTier, int aSlots, String[] aDescription, ITexture[][][] aTextures) {
        this(aName, aSlots == 50 ? 2 : aSlots == 98 ? 3 : 1, aDescription, aTextures, cfgFromTotal(aSlots));
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setBoolean("disableSort", true);
        NBTTagList poolList = new NBTTagList();
        for (int i = 0; i < MAX_MODULES; i++) {
            NBTTagCompound t = new NBTTagCompound();
            t.setString("P", modulePool[i] == null ? "" : modulePool[i]);
            poolList.appendTag(t);
        }
        aNBT.setTag("GtlpPools", poolList);
        NBTTagCompound circuitTag = new NBTTagCompound();
        for (int i = 0; i < moduleCount; i++) {
            if (moduleCircuit[i] != 0) circuitTag.setInteger("c" + i, moduleCircuit[i]);
            if (!moduleEnabled[i]) circuitTag.setBoolean("off" + i, true);
            if (moduleVoltage[i] != 0) circuitTag.setInteger("v" + i, moduleVoltage[i]);
            if (moduleParallel[i] != 1) circuitTag.setInteger("p" + i, moduleParallel[i]);
        }
        aNBT.setTag("gtlinepack_circuits", circuitTag);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        NBTTagList pools = aNBT.getTagList("GtlpPools", 10);
        for (int i = 0; i < pools.tagCount() && i < MAX_MODULES; i++) {
            String p = pools.getCompoundTagAt(i)
                .getString("P");
            modulePool[i] = p == null || p.isEmpty() ? null : p;
        }
        super.loadNBTData(aNBT);
        // 旧存档里没有 disableSort 字段会被读成 false，这里强制关掉自动整理
        disableSort = true;
        NBTTagCompound circuitTag = aNBT.getCompoundTag("gtlinepack_circuits");
        for (int i = 0; i < moduleCount; i++) {
            moduleCircuit[i] = circuitTag.getInteger("c" + i);
            moduleEnabled[i] = !circuitTag.getBoolean("off" + i);
            moduleVoltage[i] = circuitTag.getInteger("v" + i);
            moduleParallel[i] = circuitTag.hasKey("p" + i) ? Math.max(1, circuitTag.getInteger("p" + i)) : 1;
        }
    }

    /** 机器槽每个只允许放 1 个；样板槽同理。 */
    @Override
    public int getSlotLimit(int slot) {
        if (slot < auxBase + moduleCount) return 1;
        if (slot >= totalSlots) return 1;
        return super.getSlotLimit(slot);
    }

    /** 覆盖输入总线描述：本仓是产线模块仓，不是普通输入总线。 */
    @Override
    public String[] getDescription() {
        return gregtech.api.util.GTSplit.splitLocalizedFormatted("gt.blockmachines.gtlinepack.module_bus.desc");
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
        return circuitSlotIndex;
    }

    /** 0..29（机器/样板/辅助）为有效槽；30/31 保留。 */
    @Override
    public boolean isValidSlot(int aIndex) {
        return aIndex >= 0 && aIndex < auxBase + moduleCount
            || aIndex >= totalSlots && aIndex < totalSlots + moduleCount;
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        if (aIndex < patternBase) {
            return aIndex < moduleCount && MachineRecognition.validate(aStack)
                .ok();
        }
        if (aIndex < auxBase) {
            return aIndex - patternBase < moduleCount && PatternInfo.isEncodedPattern(aStack);
        }
        if (aIndex < auxBase + moduleCount) {
            // 辅助槽：放"不消耗输入"（模具/电路等），用于配方精确匹配
            return aStack != null;
        }
        if (aIndex >= totalSlots) {
            // 档位槽：只收线圈/管道/聚变线圈等档位方块
            return com.gtlinepack.common.machine.SpecialMachine.isTierItem(aStack);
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

    public boolean isHosted() {
        try {
            return getBaseMetaTileEntity() != null && getBaseMetaTileEntity().getWorld() != null
                && getBaseMetaTileEntity().getWorld()
                    .getTotalWorldTime() - lastHostBeat <= 10L;
        } catch (Throwable t) {
            return false;
        }
    }

    public int getInventorySize() {
        return mInventory == null ? 0 : mInventory.length;
    }

    /** 结构失去成型时由控制器调用：清掉推送缓存，界面不再显示旧状态/✓。 */
    public void clearHostSync() {
        java.util.Arrays.fill(clientRuntimeState, 0);
        java.util.Arrays.fill(clientModuleEUt, 0L);
        java.util.Arrays.fill(clientModuleDiag, "");
        java.util.Arrays.fill(clientPowerInfo, "");
        clientPowerSummary = "";
        busPowerMax = 0;
        busPowerCurrent = 0;
    }

    public int patternSlot(int index) {
        return patternBase + index;
    }

    public int auxSlot(int index) {
        return auxBase + index;
    }

    /** 档位槽（阶段九）：每行末尾追加一格，放线圈/管道方块定档。 */
    public int tierSlot(int index) {
        return totalSlots + index;
    }
}
