package com.gtlinepack.common.command;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;

import com.gtlinepack.common.machine.MTELinePackUnit;

import gregtech.api.GregTechAPI;

/**
 * 调试用命令：/gtlinepack give —— 直接给玩家一个产线装箱机控制器（M3b 阶段没有配方/创造标签页）。
 */
public class CommandGTLinePack extends CommandBase {

    @Override
    public String getCommandName() {
        return "gtlinepack";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/gtlinepack give";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 1 && "give".equals(args[0])) {
            EntityPlayerMP player = getCommandSenderAsPlayer(sender);
            ItemStack stack = new ItemStack(GregTechAPI.sBlockMachines, 1, MTELinePackUnit.CONTROLLER_ID);
            if (!player.inventory.addItemStackToInventory(stack)) {
                player.entityDropItem(stack, 0.5F);
            }
            player.addChatMessage(new ChatComponentText("GTLinePack: 已发放产线装箱机控制器"));
            return;
        }
        throw new WrongUsageException(getCommandUsage(sender));
    }
}
