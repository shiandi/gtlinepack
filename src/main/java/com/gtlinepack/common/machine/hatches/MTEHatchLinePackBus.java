package com.gtlinepack.common.machine.hatches;

import static gregtech.api.enums.Textures.BlockIcons.ITEM_IN_SIGN;
import static gregtech.api.enums.Textures.BlockIcons.OVERLAY_PIPE_IN;
import static gregtech.api.render.TextureFactory.of;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtlinepack.common.machine.MachineRecognition;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;

/**
 * 模块仓（M3c）：存放"机器模块"。
 * <p>
 * 每个槽放一个 GT 机器物品（单方块机器，或未来的多方块控制器 + 能源仓模块）。
 * M3c 阶段先用右键交互（手持机器 → 放入；空手 → 列出已识别模块），GUI 在 M3e 再做。
 */
public class MTEHatchLinePackBus extends MTEHatch {

    /** 每个模块仓的槽位数（配置化前先用常量）。 */
    public static final int SLOTS = 8;
    /** 由注册时动态分配。 */
    public static int assignedId = -1;

    public static final String LANG_KEY = "gtlinepack.hatch.module_bus";

    public MTEHatchLinePackBus(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional, 1, SLOTS, new String[] { "存放机器模块（单方块/多方块控制器）" });
    }

    public MTEHatchLinePackBus(String aName, int aTier, int aSlots, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aSlots, aDescription, aTextures);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEHatchLinePackBus(mName, mTier, mInventory.length, mDescriptionArray, mTextures);
    }

    @Override
    public ITexture[] getTexturesActive(ITexture aBaseTexture) {
        return new ITexture[] { aBaseTexture, of(OVERLAY_PIPE_IN), of(ITEM_IN_SIGN) };
    }

    @Override
    public ITexture[] getTexturesInactive(ITexture aBaseTexture) {
        return new ITexture[] { aBaseTexture, of(OVERLAY_PIPE_IN), of(ITEM_IN_SIGN) };
    }

    @Override
    public boolean isValidSlot(int aIndex) {
        return true;
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return false;
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return MachineRecognition.describe(aStack) != null;
    }

    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity, EntityPlayer aPlayer) {
        if (aBaseMetaTileEntity.isClientSide()) return true;
        ItemStack held = aPlayer.getHeldItem();

        if (held == null) {
            boolean empty = true;
            for (int i = 0; i < mInventory.length; i++) {
                ItemStack stack = mInventory[i];
                if (stack == null) continue;
                empty = false;
                String desc = MachineRecognition.describe(stack);
                aPlayer.addChatMessage(
                    new ChatComponentText(
                        EnumChatFormatting.AQUA + "[模块槽 "
                            + (i + 1)
                            + "] "
                            + (desc != null ? desc : EnumChatFormatting.RED + "无法识别")));
            }
            if (empty) {
                aPlayer.addChatMessage(new ChatComponentText(EnumChatFormatting.GRAY + "模块仓是空的：手持 GT 机器右键放入"));
            }
            return true;
        }

        String desc = MachineRecognition.describe(held);
        if (desc == null) {
            aPlayer.addChatMessage(
                new ChatComponentText(EnumChatFormatting.RED + "不是可识别的 GT 机器：" + held.getDisplayName()));
            return true;
        }

        for (int i = 0; i < mInventory.length; i++) {
            if (mInventory[i] == null) {
                ItemStack one = held.copy();
                one.stackSize = 1;
                mInventory[i] = one;
                held.stackSize--;
                if (held.stackSize <= 0) {
                    aPlayer.inventory.setInventorySlotContents(aPlayer.inventory.currentItem, null);
                }
                aPlayer.inventory.markDirty();
                aPlayer.addChatMessage(new ChatComponentText(EnumChatFormatting.GREEN + "已放入模块：" + desc));
                return true;
            }
        }

        aPlayer.addChatMessage(new ChatComponentText(EnumChatFormatting.RED + "模块仓已满（" + SLOTS + " 槽）"));
        return true;
    }
}
