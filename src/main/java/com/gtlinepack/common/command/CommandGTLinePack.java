package com.gtlinepack.common.command;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;

import com.gtlinepack.common.machine.MTELinePackUnit;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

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
        return "/gtlinepack give [controller|bus]";
    }

    /** 不要求 OP：单人测试常用。 */
    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        return true;
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    /** 子命令补全：/gtlinepack <give>，/gtlinepack give <controller|bus>。 */
    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "give");
        }
        if (args.length == 2) {
            return getListOfStringsMatchingLastWord(args, "controller", "bus");
        }
        return null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.addChatMessage(new ChatComponentText("GTLinePack 用法：" + getCommandUsage(sender)));
            return;
        }
        if (args.length >= 1 && "give".equals(args[0])) {
            EntityPlayerMP player = getCommandSenderAsPlayer(sender);
            boolean bus = args.length >= 2 && "bus".equals(args[1]);
            int id = bus ? MTEHatchLinePackBus.assignedId : MTELinePackUnit.assignedId;
            if (id < 0) {
                player.addChatMessage(new ChatComponentText("GTLinePack: 该机器未注册（ID 分配失败）"));
                return;
            }
            ItemStack stack = new ItemStack(GregTechAPI.sBlockMachines, 1, id);
            if (!player.inventory.addItemStackToInventory(stack)) {
                player.entityDropItem(stack, 0.5F);
            }
            player.addChatMessage(new ChatComponentText("GTLinePack: 已发放 " + (bus ? "模块仓" : "产线装箱机控制器")));
            return;
        }
        throw new WrongUsageException(getCommandUsage(sender));
    }
}
