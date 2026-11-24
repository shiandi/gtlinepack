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

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;

/**
 * 模块仓（M3c）：存放"机器模块"。
 * <p>
 * 直接继承 GT 的输入总线：**右键打开标准 GUI，可放入/取出**，不用自绘界面。
 * 放入过滤由 {@link MachineRecognition} 决定（无配方 / 多模式 / 黑名单的机器会被拒绝）。
 */
public class MTEHatchLinePackBus extends MTEHatchInputBus {

    /** 模块（机器）槽位数。 */
    public static final int MODULE_SLOTS = 10;
    /** A 方案：不消耗输入由调度器从输入总线自动匹配，模块仓不再需要辅助物品槽。 */
    public static final int USED_SLOTS = MODULE_SLOTS;
    /** 固定 32 槽（只用前 8 个机器槽，其余保留），避免改槽位数导致旧存档里的仓加载失败。 */
    public static final int TOTAL_SLOTS = 32;
    /** 由注册时动态分配。 */
    public static int assignedId = -1;

    /** GUI 里当前高亮的模块行（客户端临时状态，不存盘）。 */
    public int clientSelectedModule = -1;
    /** GUI 当前页码（客户端临时状态）。 */
    public int clientPage = 0;

    /** 每个模块指定的配方：key（配方池 id + 序号）与显示名。 */
    public final String[] moduleRecipeKey = new String[MODULE_SLOTS];
    public final String[] moduleRecipeName = new String[MODULE_SLOTS];
    /** 每个模块的虚拟电路板数值（0 = 未指定；用于选配方/模式）。 */
    public final int[] moduleCircuit = new int[MODULE_SLOTS];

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
        NBTTagCompound tag = new NBTTagCompound();
        for (int i = 0; i < MODULE_SLOTS; i++) {
            if (moduleRecipeKey[i] != null) {
                tag.setString("key" + i, moduleRecipeKey[i]);
                tag.setString("name" + i, moduleRecipeName[i] == null ? "" : moduleRecipeName[i]);
                tag.setInteger("circuit" + i, moduleCircuit[i]);
            }
        }
        aNBT.setTag("gtlinepack_recipes", tag);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        // 旧存档里没有 disableSort 字段会被读成 false，这里强制关掉自动整理
        disableSort = true;
        NBTTagCompound tag = aNBT.getCompoundTag("gtlinepack_recipes");
        for (int i = 0; i < MODULE_SLOTS; i++) {
            if (tag.hasKey("key" + i)) {
                moduleRecipeKey[i] = tag.getString("key" + i);
                moduleRecipeName[i] = tag.getString("name" + i);
                moduleCircuit[i] = tag.getInteger("circuit" + i);
            }
        }
    }

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager syncManager, UISettings uiSettings) {
        com.gtlinepack.GTLinePack.LOG.info("[GTLinePack] 模块仓 buildUI 入口 (class={})", getClass().getName());
        try {
            ModularPanel panel = new LinePackBusGui(this).build(data, syncManager, uiSettings);
            com.gtlinepack.GTLinePack.LOG.info("[GTLinePack] 模块仓 自绘 GUI 构建成功");
            return panel;
        } catch (Throwable t) {
            com.gtlinepack.GTLinePack.LOG.error("GTLinePack: 模块仓 GUI 构建失败，回退到标准输入总线界面", t);
            try {
                if (data.getPlayer() != null && data.getPlayer().worldObj.isRemote) {
                    StringBuilder sb = new StringBuilder("[GTLinePack-DIAG] 自绘失败: " + t);
                    StackTraceElement[] st = t.getStackTrace();
                    for (int i = 0; i < Math.min(4, st.length); i++) {
                        sb.append(" @ ")
                            .append(st[i].getClassName())
                            .append('.')
                            .append(st[i].getMethodName())
                            .append(':')
                            .append(st[i].getLineNumber());
                    }
                    data.getPlayer()
                        .addChatMessage(new ChatComponentText(sb.toString()));
                }
            } catch (Throwable ignored) {}
            return super.buildUI(data, syncManager, uiSettings);
        }
    }

    /** 机器槽每个只允许放 1 个物品（否则同类机器无法多行摆放）。 */
    @Override
    public int getSlotLimit(int slot) {
        if (slot < MODULE_SLOTS) return 1;
        return super.getSlotLimit(slot);
    }

    public int moduleSlot(int index) {
        return index;
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (aBaseMetaTileEntity.isServerSide() && aTick % 20 == 0) {
            boolean changed = false;
            for (int i = 0; i < MODULE_SLOTS; i++) {
                if (getStackInSlot(i) == null) {
                    if (moduleRecipeKey[i] != null || moduleRecipeName[i] != null || moduleCircuit[i] != 0) {
                        moduleRecipeKey[i] = null;
                        moduleRecipeName[i] = null;
                        moduleCircuit[i] = 0;
                        changed = true;
                    }
                }
            }
            if (changed) markDirty();
        }
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEHatchLinePackBus(mName, mTier, mInventory.length, mDescriptionArray, mTextures);
    }

    @Override
    public boolean useMui2() {
        return true;
    }

    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer) {
        if (!aBaseMetaTileEntity.isClientSide()) {
            ItemStack held = aPlayer.getHeldItem();
            if (held != null) {
                MachineRecognition.Result result = MachineRecognition.validate(held);
                if (!result.ok()) {
                    aPlayer.addChatMessage(
                        new ChatComponentText(
                            EnumChatFormatting.RED + "不能放入模块：" + held.getDisplayName() + " —— " + result.reason()));
                    return true;
                }
            }
        }
        return super.onRightclick(aBaseMetaTileEntity, aPlayer);
    }

    @Override
    public boolean isValidSlot(int aIndex) {
        return true;
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        if (aIndex < MODULE_SLOTS) return MachineRecognition.validate(aStack)
            .ok();
        return aIndex < USED_SLOTS;
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return true;
    }
}
