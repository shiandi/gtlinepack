package com.gtlinepack.common.machine.hatches;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.gtlinepack.common.gui.LinePackAdvBusGui;
import com.gtlinepack.common.machine.MachineRecognition;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTSplit;

/**
 * 高级模块仓（阶段八 8-01，T1/T2/T3）：一台机器挂多条编码样板（配方队列），
 * 同一时刻一机只跑一条（自上而下，有料者跑），其余排队。
 * <p>
 * 槽位几何：机器槽 0..5（最多 6 台）→ 样板槽 6..29（24 行 = 6 机 × 4 配方）→ 辅助槽 30..53 → 54 保留。
 * 档位差异只在可用机器数（T1=2 / T2=4 / T3=6），行数 moduleCount = 机器数 × 4。
 * 每行独立的 电路号 / 启停 / 电压并行（电压并行为整台机器共享，GUI 写满 4 行）。
 */
public class MTEHatchLinePackAdvBus extends MTEHatchLinePackBus {

    public static final int PATTERNS_PER_MACHINE = 4;
    public static final int MAX_MACHINES = 6;
    public static final int PATTERN_BASE = MAX_MACHINES;
    public static final int AUX_BASE = MAX_MACHINES + MAX_MACHINES * PATTERNS_PER_MACHINE;
    public static final int SLOT_COUNT = AUX_BASE + MAX_MACHINES * PATTERNS_PER_MACHINE + 1;
    /** 三档注册 ID（T1/T2/T3），CommonProxy postInit 分配。 */
    public static final int[] assignedIds = { -1, -1, -1 };

    public MTEHatchLinePackAdvBus(int aID, String aName, String aNameRegional, int tier) {
        super(aID, aName, aNameRegional, tier, advCfg(tier));
    }

    public MTEHatchLinePackAdvBus(String aName, int tier, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, tier, aDescription, aTextures, advCfg(tier));
    }

    public static int[] advCfg(int tier) {
        return new int[] { machines(tier) * PATTERNS_PER_MACHINE, PATTERN_BASE, AUX_BASE, SLOT_COUNT };
    }

    public static int machines(int tier) {
        return tier <= 1 ? 2 : tier == 2 ? 4 : 6;
    }

    public int machines() {
        return machines(busTier);
    }

    /** 配方行 → 机器槽（0..5）。 */
    public int machineOf(int line) {
        return line / PATTERNS_PER_MACHINE;
    }

    /** 同机互斥分组键（调度器用）。 */
    public String groupKey(int line) {
        return System.identityHashCode(this) + ":" + machineOf(line);
    }

    @Override
    public int moduleSlot(int line) {
        return line / PATTERNS_PER_MACHINE;
    }

    @Override
    public int patternSlot(int line) {
        return PATTERN_BASE + line;
    }

    @Override
    public int auxSlot(int line) {
        return AUX_BASE + line;
    }

    /** 机器槽只开放到本档可用数量（T1 仅 0..1）。 */
    @Override
    public boolean allowPutStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        if (aIndex < PATTERN_BASE) {
            return aIndex < machines() && MachineRecognition.validate(aStack)
                .ok();
        }
        return super.allowPutStack(aBaseMetaTileEntity, aIndex, side, aStack);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEHatchLinePackAdvBus(mName, busTier, mDescriptionArray, mTextures);
    }

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager syncManager, UISettings uiSettings) {
        try {
            return new LinePackAdvBusGui(this).build(data, syncManager, uiSettings);
        } catch (Throwable t) {
            com.gtlinepack.GTLinePack.LOG.error("GTLinePack: 高级仓 GUI 构建失败，回退标准界面", t);
            return super.buildUI(data, syncManager, uiSettings);
        }
    }

    @Override
    public String[] getDescription() {
        return GTSplit.splitLocalizedFormatted("gt.blockmachines.gtlinepack.advbus.desc");
    }

    /** 右键放行：机器 / 样板 / 辅助物品均可。 */
    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer) {
        return super.onRightclick(aBaseMetaTileEntity, aPlayer);
    }
}
