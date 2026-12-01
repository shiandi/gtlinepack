package com.gtlinepack.common.machine.hatches;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.gtlinepack.common.gui.PatternEncoderGui;
import com.gtlinepack.common.item.ItemRecipeCard;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.PatternInfo;
import com.gtlinepack.common.machine.RecipeMatch;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.util.GTRecipe;

/**
 * LV 样板/配方卡编码台（阶段10）：解决"机器 LV 能跑但 AE2 样板终端是 EV"的获取门槛。
 * 槽0=机器物品，槽1=空白配方卡；GUI 列出该机器配方池，点选即把配方写入卡。
 */
public class MTEPatternEncoder extends MTEHatchInputBus {

    public static int assignedId = -1;

    public MTEPatternEncoder(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional, 1, 2);
        disableSort = true;
    }

    public MTEPatternEncoder(String aName, int aTier, int aSlots, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aSlots, aDescription, aTextures);
        disableSort = true;
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEPatternEncoder(mName, mTier, mInventory.length, mDescriptionArray, mTextures);
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity aBase, int aIndex, ForgeDirection side, ItemStack aStack) {
        if (aIndex == 0) return MachineRecognition.validate(aStack)
            .ok();
        if (aIndex == 1) return ItemRecipeCard.isCard(aStack) && !ItemRecipeCard.isEncodedCard(aStack);
        return false;
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity aBase, int aIndex, ForgeDirection side, ItemStack aStack) {
        return true;
    }

    @Override
    public int getSlotLimit(int slot) {
        return 1;
    }

    @Override
    public boolean useMui2() {
        return true;
    }

    @Override
    protected boolean forceUseMui2() {
        return true;
    }

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager syncManager, UISettings uiSettings) {
        try {
            return new PatternEncoderGui(this).build(data, syncManager, uiSettings);
        } catch (Throwable t) {
            return super.buildUI(data, syncManager, uiSettings);
        }
    }

    /** 服务端：把第 idx 条配方写入槽1 的空白卡。 */
    public void writeSelected(int idx) {
        ItemStack m = getStackInSlot(0);
        ItemStack card = getStackInSlot(1);
        if (m == null || card == null || !ItemRecipeCard.isCard(card) || ItemRecipeCard.isEncodedCard(card)) return;
        List<String> pools = new ArrayList<>();
        List<GTRecipe> recipes = RecipeMatch.encoderRecipes(MachineRecognition.resolve(m), pools);
        if (idx < 0 || idx >= recipes.size()) return;
        PatternInfo.writeCard(card, recipes.get(idx), pools.get(idx));
        setInventorySlotContents(1, card);
        markDirty();
    }
}
