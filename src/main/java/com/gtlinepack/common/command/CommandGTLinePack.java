package com.gtlinepack.common.command;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;

import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.common.blocks.ItemMachines;

/**
 * 调试/测试命令：
 * 
 * <pre>
 * /gtlinepack give [controller|bus]
 * /gtlinepack recipes &lt;模块号1-8&gt;          列出该模块机器配方池里的配方
 * /gtlinepack setrecipe &lt;模块号&gt; &lt;配方序号&gt;  给该模块指定配方（会校验配方池与电压等级）
 * /gtlinepack clearrecipe &lt;模块号&gt;
 * </pre>
 */
public class CommandGTLinePack extends CommandBase {

    private static final int SCAN_RADIUS = 8;

    @Override
    public String getCommandName() {
        return "gtlinepack";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/gtlinepack give [controller|bus] | recipes <模块> | setrecipe <模块> <序号> | clearrecipe <模块>";
    }

    @Override
    public boolean canCommandSenderUseCommand(ICommandSender sender) {
        return true;
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "give", "recipes", "setrecipe", "clearrecipe");
        }
        if (args.length == 2 && "give".equals(args[0])) {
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

        if ("give".equals(args[0])) {
            giveMachine(sender, args.length >= 2 && "bus".equals(args[1]));
            return;
        }

        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        MTEHatchLinePackBus bus = findBus(player);

        if ("recipes".equals(args[0])) {
            requireBus(player, bus);
            if (bus == null) return;
            listRecipes(player, bus, parseInt(args[1], 1, MTEHatchLinePackBus.MODULE_SLOTS) - 1);
            return;
        }
        if ("setrecipe".equals(args[0])) {
            requireBus(player, bus);
            if (bus == null) return;
            int module = parseInt(args[1], 1, MTEHatchLinePackBus.MODULE_SLOTS) - 1;
            int recipeIndex = parseInt(args[2], 1, Integer.MAX_VALUE) - 1;
            setRecipe(player, bus, module, recipeIndex);
            return;
        }
        if ("clearrecipe".equals(args[0])) {
            requireBus(player, bus);
            if (bus == null) return;
            int module = parseInt(args[1], 1, MTEHatchLinePackBus.MODULE_SLOTS) - 1;
            bus.moduleRecipeKey[module] = null;
            bus.moduleRecipeName[module] = null;
            bus.markDirty();
            player.addChatMessage(new ChatComponentText("GTLinePack: 已清除模块 " + (module + 1) + " 的配方"));
            return;
        }

        throw new WrongUsageException(getCommandUsage(sender));
    }

    private void giveMachine(ICommandSender sender, boolean bus) {
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        int id = bus ? MTEHatchLinePackBus.assignedId : MTELinePackUnitIds.controllerId();
        if (id < 0) {
            player.addChatMessage(new ChatComponentText("GTLinePack: 该机器未注册（ID 分配失败）"));
            return;
        }
        ItemStack stack = new ItemStack(GregTechAPI.sBlockMachines, 1, id);
        if (!player.inventory.addItemStackToInventory(stack)) {
            player.entityDropItem(stack, 0.5F);
        }
        player.addChatMessage(new ChatComponentText("GTLinePack: 已发放 " + (bus ? "模块仓" : "产线装箱机控制器")));
    }

    private void requireBus(EntityPlayerMP player, MTEHatchLinePackBus bus) {
        if (bus == null) {
            player.addChatMessage(new ChatComponentText(EnumChatFormatting.RED + "附近 " + SCAN_RADIUS + " 格内没找到模块仓"));
        }
    }

    private MTEHatchLinePackBus findBus(EntityPlayerMP player) {
        int px = MathHelper.floor_double(player.posX);
        int py = MathHelper.floor_double(player.posY);
        int pz = MathHelper.floor_double(player.posZ);
        MTEHatchLinePackBus best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
            for (int dy = -SCAN_RADIUS; dy <= SCAN_RADIUS; dy++) {
                for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz++) {
                    TileEntity te = player.worldObj.getTileEntity(px + dx, py + dy, pz + dz);
                    if (!(te instanceof IGregTechTileEntity gt)) continue;
                    IMetaTileEntity mte = gt.getMetaTileEntity();
                    if (!(mte instanceof MTEHatchLinePackBus bus)) continue;
                    double dist = dx * dx + dy * dy + dz * dz;
                    if (dist < bestDist) {
                        bestDist = dist;
                        best = bus;
                    }
                }
            }
        }
        return best;
    }

    private void listRecipes(EntityPlayerMP player, MTEHatchLinePackBus bus, int module) {
        RecipeMap<?> map = recipeMapOf(bus, module);
        if (map == null) {
            player.addChatMessage(new ChatComponentText(EnumChatFormatting.RED + "模块 " + (module + 1) + " 没有可用配方池"));
            return;
        }
        player.addChatMessage(new ChatComponentText("§e模块 " + (module + 1) + " 配方池：" + map.unlocalizedName));
        int index = 1;
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe.mHidden) continue;
            player.addChatMessage(new ChatComponentText("§7[" + index + "] " + describeRecipe(recipe)));
            if (index >= 30) {
                player.addChatMessage(new ChatComponentText("§8……只显示前 30 条"));
                break;
            }
            index++;
        }
    }

    private void setRecipe(EntityPlayerMP player, MTEHatchLinePackBus bus, int module, int recipeIndex) {
        RecipeMap<?> map = recipeMapOf(bus, module);
        if (map == null) {
            player.addChatMessage(new ChatComponentText(EnumChatFormatting.RED + "模块 " + (module + 1) + " 没有可用配方池"));
            return;
        }
        int tier = tierOf(bus, module);
        int index = 0;
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe.mHidden) continue;
            if (index == recipeIndex) {
                if (tier >= 0) {
                    byte recipeTier = GTUtility.getTier(recipe.mEUt);
                    if (recipeTier > tier) {
                        player.addChatMessage(
                            new ChatComponentText(
                                EnumChatFormatting.RED + "配方电压等级 "
                                    + GTUtility.getTierNameWithParentheses(recipe.mEUt)
                                    + " 超过机器等级，不能指定"));
                        return;
                    }
                }
                bus.moduleRecipeKey[module] = map.unlocalizedName + "#" + recipeIndex;
                bus.moduleRecipeName[module] = describeRecipe(recipe);
                bus.markDirty();
                player
                    .addChatMessage(new ChatComponentText("§a模块 " + (module + 1) + " 已指定配方：" + describeRecipe(recipe)));
                return;
            }
            index++;
        }
        player.addChatMessage(new ChatComponentText(EnumChatFormatting.RED + "配方序号超出范围"));
    }

    private RecipeMap<?> recipeMapOf(MTEHatchLinePackBus bus, int module) {
        IMetaTileEntity mte = ItemMachines.getMetaTileEntity(bus.getStackInSlot(module));
        if (mte instanceof MTEBasicMachine basic) return basic.getRecipeMap();
        if (mte instanceof MTEMultiBlockBase multi) return multi.getRecipeMap();
        return null;
    }

    private int tierOf(MTEHatchLinePackBus bus, int module) {
        IMetaTileEntity mte = ItemMachines.getMetaTileEntity(bus.getStackInSlot(module));
        if (mte instanceof MTEBasicMachine basic) return basic.mTier;
        return -1;
    }

    private String describeRecipe(GTRecipe recipe) {
        String in = describeStacks(recipe.mInputs, recipe.mFluidInputs);
        String out = describeStacks(recipe.mOutputs, recipe.mFluidOutputs);
        return in + " -> " + out + " §8(" + recipe.mEUt + " EU/t, " + recipe.mDuration + "t)";
    }

    private String describeStacks(ItemStack[] items, net.minecraftforge.fluids.FluidStack[] fluids) {
        StringBuilder sb = new StringBuilder();
        if (items != null) {
            for (ItemStack stack : items) {
                if (stack == null) continue;
                if (sb.length() > 0) sb.append(" + ");
                sb.append(stack.getDisplayName());
                if (stack.stackSize > 1) sb.append(" x")
                    .append(stack.stackSize);
                if (sb.length() > 48) break;
            }
        }
        if (fluids != null) {
            for (net.minecraftforge.fluids.FluidStack fluid : fluids) {
                if (fluid == null) continue;
                if (sb.length() > 0) sb.append(" + ");
                sb.append(fluid.getLocalizedName())
                    .append(" ")
                    .append(fluid.amount)
                    .append("mB");
                if (sb.length() > 48) break;
            }
        }
        return sb.length() == 0 ? "空" : sb.toString();
    }

    private int parseInt(String raw, int min, int max) {
        int value = Integer.parseInt(raw);
        if (value < min || value > max) throw new NumberFormatException("out of range");
        return value;
    }

    /** 避免命令类直接依赖主类里的控制器 ID 常量。 */
    private static final class MTELinePackUnitIds {

        static int controllerId() {
            return com.gtlinepack.common.machine.MTELinePackUnit.assignedId;
        }
    }
}
