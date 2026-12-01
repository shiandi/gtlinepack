package com.gtlinepack.common.command;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.MathHelper;

import com.gtlinepack.common.machine.MTELinePackUnit;
import com.gtlinepack.common.machine.PatternInfo;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.GregTechAPI;

/**
 * 调试命令：/gtlinepack give [controller|bus]
 */
public class CommandGTLinePack extends CommandBase {

    @Override
    public String getCommandName() {
        return "gtlinepack";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/gtlinepack give [controller|controller2|controller3|bus|bus2|bus3] | dump";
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
            return getListOfStringsMatchingLastWord(args, "give", "dump");
        }
        if (args.length == 2 && "give".equals(args[0])) {
            return getListOfStringsMatchingLastWord(
                args,
                "controller",
                "controller2",
                "controller3",
                "bus",
                "bus2",
                "bus3",
                "dump");
        }
        return null;
    }

    /** 服务端直出：最近模块仓 30 个槽的真实内容 + 样板解码结果。 */
    private void dumpNearestBus(ICommandSender sender) {
        net.minecraft.entity.player.EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        int px = MathHelper.floor_double(player.posX);
        int py = MathHelper.floor_double(player.posY);
        int pz = MathHelper.floor_double(player.posZ);
        int r = 8;
        java.util.List<MTEHatchLinePackBus> buses = new java.util.ArrayList<>();
        java.util.Map<MTEHatchLinePackBus, Double> dist = new java.util.HashMap<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    net.minecraft.tileentity.TileEntity te = player.worldObj.getTileEntity(px + dx, py + dy, pz + dz);
                    if (!(te instanceof gregtech.api.interfaces.tileentity.IGregTechTileEntity gt)) continue;
                    if (!(gt.getMetaTileEntity() instanceof MTEHatchLinePackBus bus)) continue;
                    double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    if (!dist.containsKey(bus)) {
                        buses.add(bus);
                        dist.put(bus, d);
                    }
                }
            }
        }
        if (buses.isEmpty()) {
            player.addChatMessage(new ChatComponentText("§c附近 8 格内没有模块仓/高级仓"));
            return;
        }
        buses.sort(java.util.Comparator.comparingDouble(dist::get));
        // 附近若有控制器，附带流体侧诊断（每个主机一次）
        java.util.Set<MTELinePackUnit> seenUnits = new java.util.HashSet<>();
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    net.minecraft.tileentity.TileEntity te = player.worldObj.getTileEntity(px + dx, py + dy, pz + dz);
                    if (
                        te instanceof gregtech.api.interfaces.tileentity.IGregTechTileEntity gt
                            && gt.getMetaTileEntity() instanceof MTELinePackUnit unit
                            && seenUnits.add(unit)
                    ) {
                        unit.debugDumpFluid(player);
                    }
                }
            }
        }
        player.addChatMessage(new ChatComponentText("§e[GTLP dump] 共 " + buses.size() + " 个仓"));
        int idx = 0;
        for (MTEHatchLinePackBus best : buses) {
            idx++;
            boolean adv = best instanceof MTEHatchLinePackAdvBus;
            player.addChatMessage(
                new ChatComponentText(
                    "§b[仓" + idx
                        + "] "
                        + (adv ? "高级" : "模块")
                        + " T"
                        + best.busTier
                        + " hosted="
                        + best.isHosted()
                        + " dist="
                        + String.format("%.1f", dist.get(best))
                        + " invLen="
                        + best.getSizeInventory()));
            for (int row = 0; row < best.moduleCount; row++) {
                StringBuilder sb = new StringBuilder("§7行" + (row + 1) + " §f机器:");
                ItemStack m = best.getStackInSlot(best.moduleSlot(row));
                sb.append(m == null ? "无" : (m.getUnlocalizedName() + "@" + m.getItemDamage()));
                sb.append(" §f样板:");
                ItemStack p = best.getStackInSlot(best.patternSlot(row));
                if (p == null) {
                    sb.append("无");
                } else {
                    sb.append(p.getUnlocalizedName())
                        .append("@")
                        .append(p.getItemDamage())
                        .append(" enc:")
                        .append(PatternInfo.isEncodedPattern(p) ? "Y" : "N");
                    PatternInfo info = PatternInfo.decode(
                        p,
                        best.getBaseMetaTileEntity()
                            .getWorld());
                    sb.append(
                        info == null ? " 解码:X"
                            : (" 解码:OK i" + info.itemInputs.size()
                                + "f"
                                + info.fluidInputs.size()
                                + "/o"
                                + info.itemOutputs.size()
                                + "f"
                                + info.fluidOutputs.size()
                                + " map="
                                + (info.recipeMapHint == null ? "-" : info.recipeMapHint)));
                }
                sb.append(" §f辅助:");
                ItemStack a = best.getStackInSlot(best.auxSlot(row));
                sb.append(a == null ? "无" : (a.getUnlocalizedName() + "@" + a.getItemDamage() + "x" + a.stackSize));
                sb.append(" §7电路=")
                    .append(best.moduleCircuit[row]);
                sb.append(" 池=")
                    .append(best.modulePool[row] == null ? "自" : best.modulePool[row]);
                sb.append(" 启用=")
                    .append(best.moduleEnabled[row] ? "Y" : "N");
                player.addChatMessage(new ChatComponentText(sb.toString()));
            }
        }
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 0) {
            sender.addChatMessage(new ChatComponentText("GTLinePack 用法：" + getCommandUsage(sender)));
            return;
        }
        if ("busdiag".equals(args[0])) args = new String[] { "give", "busdiag" };
        if ("dump".equals(args[0])) {
            dumpNearestBus(sender);
            return;
        }
        if ("give".equals(args[0])) {
            EntityPlayerMP player = getCommandSenderAsPlayer(sender);
            String sub = args.length >= 2 ? args[1] : "controller";
            int busTier = 0;
            int hostTier = 1;
            int cacheKind = -1, cacheTier = 0;
            if (sub.equals("bus")) busTier = 1;
            else if (sub.matches("bus[123]")) busTier = sub.charAt(3) - '0';
            else if (sub.matches("controller[123]")) hostTier = sub.charAt(10) - '0';
            else if (sub.matches("cache[if][123]")) {
                cacheKind = sub.charAt(5) == 'f' ? 0 : 1;
                cacheTier = sub.charAt(6) - '0';
            }
            int advTier = 0;
            if (sub.matches("adv[123]")) advTier = sub.charAt(3) - '0';
            if (sub.equals("card")) {
                player.inventory
                    .addItemStackToInventory(new ItemStack(com.gtlinepack.common.item.ItemRecipeCard.instance, 1));
                player.addChatMessage(new ChatComponentText("GTLinePack: 已发放 空白配方卡"));
                return;
            }
            if (sub.equals("encoder")) {
                int eid = com.gtlinepack.common.machine.hatches.MTEPatternEncoder.assignedId;
                if (eid >= 0) player.inventory
                    .addItemStackToInventory(new ItemStack(gregtech.api.GregTechAPI.sBlockMachines, 1, eid));
                player.addChatMessage(new ChatComponentText("GTLinePack: 已发放 样板编码台"));
                return;
            }
            if (sub.equals("busdiag")) {
                net.minecraft.entity.player.EntityPlayerMP pl = player;
                net.minecraft.world.World w = pl.getEntityWorld();
                int bx = MathHelper.floor_double(pl.posX), by = MathHelper.floor_double(pl.posY),
                    bz = MathHelper.floor_double(pl.posZ);
                MTEHatchLinePackBus bus = null;
                outer: for (int dx = -3; dx <= 3; dx++)
                    for (int dy = -3; dy <= 3; dy++) for (int dz = -3; dz <= 3; dz++) {
                        net.minecraft.tileentity.TileEntity t = w.getTileEntity(bx + dx, by + dy, bz + dz);
                        if (
                            t instanceof gregtech.api.interfaces.tileentity.IGregTechTileEntity gte
                                && gte.getMetaTileEntity() instanceof MTEHatchLinePackBus hb
                        ) {
                            bus = hb;
                            break outer;
                        }
                    }
                if (bus == null) {
                    pl.addChatMessage(new ChatComponentText("§c[GTLP busdiag] 附近3格没有模块仓/高级仓"));
                    return;
                }
                pl.addChatMessage(
                    new ChatComponentText(
                        "§e[GTLP busdiag] " + (bus instanceof MTEHatchLinePackAdvBus ? "高级仓" : "模块仓")
                            + " T"
                            + bus.busTier
                            + " hosted="
                            + bus.isHosted()
                            + " rows="
                            + bus.moduleCount
                            + " inv="
                            + bus.getInventorySize()));
                StringBuilder ps = new StringBuilder("§7池:");
                StringBuilder rs = new StringBuilder("§7态:");
                for (int i = 0; i < bus.moduleCount; i++) {
                    ps.append(' ')
                        .append(i + 1)
                        .append(':')
                        .append(bus.modulePool[i] == null ? "自" : bus.modulePool[i]);
                    rs.append(' ')
                        .append(i + 1)
                        .append(':')
                        .append(bus.clientRuntimeState[i]);
                }
                pl.addChatMessage(new ChatComponentText(ps.toString()));
                pl.addChatMessage(new ChatComponentText(rs.toString()));
                return;
            }
            boolean bus = busTier >= 1 && busTier <= 3;
            int id = advTier > 0 ? com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus.assignedIds[advTier - 1]
                : cacheKind >= 0
                    ? com.gtlinepack.common.machine.hatches.MTEHatchLinePackCache.assignedIds[cacheKind][cacheTier - 1]
                    : bus ? MTEHatchLinePackBus.assignedIds[busTier - 1] : MTELinePackUnit.assignedIds[hostTier - 1];
            if (id < 0) {
                player.addChatMessage(new ChatComponentText("GTLinePack: 该机器未注册（ID 分配失败）"));
                return;
            }
            ItemStack stack = new ItemStack(GregTechAPI.sBlockMachines, 1, id);
            if (!player.inventory.addItemStackToInventory(stack)) {
                player.entityDropItem(stack, 0.5F);
            }
            player.addChatMessage(
                new ChatComponentText(
                    "GTLinePack: 已发放 " + (cacheKind >= 0 ? ((cacheKind == 0 ? "流体缓存仓 T" : "物品缓存仓 T") + cacheTier)
                        : bus ? ("模块仓 T" + busTier) : ("产线装箱机 T" + hostTier))));
            return;
        }
        throw new WrongUsageException(getCommandUsage(sender));
    }
}
