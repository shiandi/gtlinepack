package com.gtlinepack.common.machine.hatches;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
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
    public static final int MODULE_SLOTS = 8;
    /** 每模块：机器 / 虚拟电路板 / 2 个"不消耗输入"槽。 */
    public static final int SLOTS_PER_MODULE = 4;
    public static final int CIRCUIT_OFFSET = MODULE_SLOTS;
    public static final int AUX1_OFFSET = MODULE_SLOTS * 2;
    public static final int AUX2_OFFSET = MODULE_SLOTS * 3;
    public static final int TOTAL_SLOTS = MODULE_SLOTS * SLOTS_PER_MODULE;
    /** 由注册时动态分配。 */
    public static int assignedId = -1;

    /** GUI 里当前高亮的模块行（客户端临时状态，不存盘）。 */
    public int clientSelectedModule = -1;

    public MTEHatchLinePackBus(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional, 1, TOTAL_SLOTS);
    }

    public MTEHatchLinePackBus(String aName, int aTier, int aSlots, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aSlots, aDescription, aTextures);
    }

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager syncManager, UISettings uiSettings) {
        return new LinePackBusGui(this).build(data, syncManager, uiSettings);
    }

    public int moduleSlot(int index) {
        return index;
    }

    public int circuitSlot(int index) {
        return CIRCUIT_OFFSET + index;
    }

    public int aux1Slot(int index) {
        return AUX1_OFFSET + index;
    }

    public int aux2Slot(int index) {
        return AUX2_OFFSET + index;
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
        return MachineRecognition.validate(aStack)
            .ok();
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return true;
    }
}
