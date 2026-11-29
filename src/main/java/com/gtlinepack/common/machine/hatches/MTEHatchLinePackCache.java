package com.gtlinepack.common.machine.hatches;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.fluid.FluidStackTank;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.gtlinepack.Config;
import com.gtlinepack.GTLinePack;
import com.gtlinepack.common.gui.LinePackCacheGui;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;

/**
 * 缓存仓（阶段八 8-03）：中间产物专用存储，只出不进。
 * <p>
 * 流体模式：N 个罐（默认 T1=8×1M / T2=16×10M / T3=32×100M mB，全部进 config），
 * 同种流体先合并再另起罐；禁止外部注入；GUI 支持空容器接取、管道可抽。
 * 物品模式：N 槽（默认 16/32/32），单格可超原版 64 堆叠（config 开关，实测不兼容可关）。
 * 槽数/容量改动对新放置的仓生效。
 */
public class MTEHatchLinePackCache extends MTEHatch {

    /** [0]=流体缓存 T1-T3，[1]=物品缓存 T1-T3；由 CommonProxy postInit 分配。 */
    public static final int[][] assignedIds = new int[2][3];

    public final int cacheTier;
    public final boolean isFluid;
    public final int slotCount;
    /** 兼容旧引用；运行期一律用 capacityNow()（热重载） */
    public final int capacityPerSlot;

    /** 运行时读取配置 → 改容量无需重启 */
    public int capacityNow() {
        return capacityFor(cacheTier, isFluid);
    }

    private FluidStack[] mStoredFluid;
    private FluidStackTank[] fluidTanks;

    public MTEHatchLinePackCache(int aID, String aName, String aNameRegional, int tier, boolean fluid) {
        super(aID, aName, aNameRegional, 1, slotsFor(tier, fluid), (String[]) null);
        this.cacheTier = tier;
        this.isFluid = fluid;
        this.slotCount = slotsFor(tier, fluid);
        this.capacityPerSlot = capacityFor(tier, fluid);
        initFluid();
    }

    public MTEHatchLinePackCache(String aName, int tier, boolean fluid, String[] aDescription,
        ITexture[][][] aTextures) {
        super(aName, 1, slotsFor(tier, fluid), aDescription, aTextures);
        this.cacheTier = tier;
        this.isFluid = fluid;
        this.slotCount = slotsFor(tier, fluid);
        this.capacityPerSlot = capacityFor(tier, fluid);
        initFluid();
    }

    private void initFluid() {
        if (isFluid) {
            mStoredFluid = new FluidStack[slotCount];
            fluidTanks = new FluidStackTank[slotCount];
            for (int i = 0; i < slotCount; i++) {
                final int index = i;
                // 只出不进：GUI/管道走此 tank 时 fill 一律拒绝
                fluidTanks[i] = new FluidStackTank(
                    () -> mStoredFluid[index],
                    f -> mStoredFluid[index] = f,
                    capacityPerSlot) {

                    @Override
                    public int fill(FluidStack resource, boolean doFill) {
                        return 0;
                    }
                };
            }
        }
    }

    /** tier 从槽数/容量反推（newMetaEntity 之外，NBT 拷贝构造用 name 区分即可）。 */
    public static int slotsFor(int tier, boolean fluid) {
        return fluid ? clamp(Config.cacheFluidSlots[idx(tier)], 1, 64)
            : clamp(Config.cacheItemSlots[idx(tier)], 1, 108);
    }

    public static int capacityFor(int tier, boolean fluid) {
        long raw = fluid ? Config.cacheFluidCapacity[idx(tier)]
            : (Config.cacheItemOversized ? Config.cacheItemStackLimit[idx(tier)] : 64);
        if (raw < 1) raw = 1;
        return (int) Math.min(raw, Integer.MAX_VALUE);
    }

    private static int idx(int tier) {
        return tier <= 1 ? 0 : tier == 2 ? 1 : 2;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    @Override
    public ITexture[] getTexturesActive(ITexture aBaseTexture) {
        return isFluid
            ? new ITexture[] { aBaseTexture,
                gregtech.api.render.TextureFactory.of(gregtech.api.enums.Textures.BlockIcons.OVERLAY_PIPE_OUT) }
            : new ITexture[] { aBaseTexture };
    }

    @Override
    public ITexture[] getTexturesInactive(ITexture aBaseTexture) {
        return isFluid
            ? new ITexture[] { aBaseTexture,
                gregtech.api.render.TextureFactory.of(gregtech.api.enums.Textures.BlockIcons.OVERLAY_PIPE_OUT) }
            : new ITexture[] { aBaseTexture };
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEHatchLinePackCache(mName, cacheTier, isFluid, mDescriptionArray, mTextures);
    }

    /** MTEHatch 基类右键不开界面（数据棒逻辑在子类），这里显式打开 GUI。 */
    @Override
    public boolean onRightclick(IGregTechTileEntity aBaseMetaTileEntity,
        net.minecraft.entity.player.EntityPlayer aPlayer) {
        openGui(aPlayer);
        return true;
    }

    @Override
    public boolean useMui2() {
        return true;
    }

    /** 不依赖 GT 全局 MUI2 开关，强制走 buildUI（MUI2）。 */
    @Override
    protected boolean forceUseMui2() {
        return true;
    }

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager syncManager, UISettings uiSettings) {
        try {
            return new LinePackCacheGui(this).build(data, syncManager, uiSettings);
        } catch (Throwable t) {
            GTLinePack.LOG.error("GTLinePack: 缓存仓 GUI 构建失败，回退默认界面", t);
            try {
                IGregTechTileEntity b = getBaseMetaTileEntity();
                if (b != null && !b.isClientSide()) {
                    StackTraceElement top = t.getStackTrace().length > 0 ? t.getStackTrace()[0] : null;
                    @SuppressWarnings("unchecked")
                    java.util.List<net.minecraft.entity.player.EntityPlayerMP> pls = cpw.mods.fml.common.FMLCommonHandler
                        .instance()
                        .getMinecraftServerInstance()
                        .getConfigurationManager().playerEntityList;
                    for (net.minecraft.entity.player.EntityPlayerMP p : pls) {
                        p.addChatMessage(
                            new net.minecraft.util.ChatComponentText(
                                "§c[GTLP-DIAG] 缓存仓GUI失败: " + t.getClass()
                                    .getSimpleName() + ": " + t.getMessage() + " @" + top));
                    }
                }
            } catch (Throwable ignored) {}
            return super.buildUI(data, syncManager, uiSettings);
        }
    }

    // ────────────────────────── 权限：只出不进 ──────────────────────────

    @Override
    public boolean isLiquidInput(ForgeDirection side) {
        return false;
    }

    @Override
    public boolean isFluidInputAllowed(FluidStack aFluid) {
        return false;
    }

    @Override
    public boolean canTankBeFilled() {
        return false;
    }

    @Override
    public boolean canTankBeEmptied() {
        return true;
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return false;
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        return true;
    }

    @Override
    public boolean isValidSlot(int aIndex) {
        return !isFluid && aIndex >= 0 && aIndex < slotCount;
    }

    @Override
    public int getSlotLimit(int slot) {
        return isFluid ? 64 : capacityNow();
    }

    @Override
    public int getInventoryStackLimit() {
        return isFluid ? 64 : capacityNow();
    }

    // ────────────────────────── IFluidHandler（多罐聚合） ──────────────────────────

    @Override
    public int fill(ForgeDirection from, FluidStack resource, boolean doFill) {
        return 0; // 外部一律禁入；调度器走 insertFluid
    }

    @Override
    public int fill(FluidStack resource, boolean doFill) {
        return 0;
    }

    @Override
    public FluidStack drain(ForgeDirection from, FluidStack aFluid, boolean doDrain) {
        if (aFluid == null || !isFluid) return null;
        return drain(aFluid.getFluid(), aFluid.amount, doDrain);
    }

    @Override
    public FluidStack drain(ForgeDirection from, int maxDrain, boolean doDrain) {
        if (!isFluid) return null;
        for (FluidStack t : mStoredFluid) {
            if (t != null && t.amount > 0) return drain(t.getFluid(), maxDrain, doDrain);
        }
        return null;
    }

    @Override
    public FluidTankInfo[] getTankInfo(ForgeDirection from) {
        if (!isFluid) return new FluidTankInfo[0];
        FluidTankInfo[] info = new FluidTankInfo[slotCount];
        for (int i = 0; i < slotCount; i++) {
            info[i] = new FluidTankInfo(mStoredFluid[i], capacityPerSlot);
        }
        return info;
    }

    /** 供 GUI：只出不进的罐句柄 */
    public FluidStackTank[] getFluidTanks() {
        return fluidTanks;
    }

    @Override
    public int getCapacity() {
        long total = (long) capacityPerSlot * slotCount;
        return (int) Math.min(total, Integer.MAX_VALUE);
    }

    /** 该流体现有总量 */
    public int countFluid(Fluid fluid) {
        if (!isFluid || fluid == null) return 0;
        int total = 0;
        for (int i = 0; i < slotCount; i++) {
            FluidStack t = mStoredFluid[i];
            if (
                t != null && t.getFluid() != null
                    && (t.getFluid() == fluid || t.getFluid()
                        .getName()
                        .equals(fluid.getName()))
            ) total += t.amount;
        }
        return total;
    }

    /** 部分抽取（调度器跨罐累计用），返回实际量 */
    public int drainFluid(Fluid fluid, int amount, boolean doDrain) {
        if (!isFluid || fluid == null || amount <= 0) return 0;
        int remaining = amount;
        for (int i = 0; i < slotCount && remaining > 0; i++) {
            FluidStack t = mStoredFluid[i];
            if (
                t == null || t.getFluid() == null
                    || !(t.getFluid() == fluid || t.getFluid()
                        .getName()
                        .equals(fluid.getName()))
            ) continue;
            int take = Math.min(remaining, t.amount);
            if (doDrain) {
                t.amount -= take;
                if (t.amount <= 0) mStoredFluid[i] = null;
            }
            remaining -= take;
        }
        int taken = amount - remaining;
        if (taken > 0 && doDrain) {
            getBaseMetaTileEntity().markDirty();
        }
        return taken;
    }

    private FluidStack drain(Fluid fluid, int amount, boolean doDrain) {
        if (fluid == null || amount <= 0) return null;
        int taken = 0;
        FluidStack out = null;
        for (int i = 0; i < slotCount && taken < amount; i++) {
            FluidStack t = mStoredFluid[i];
            if (t == null || t.getFluid() != fluid || t.amount <= 0) continue;
            int take = Math.min(amount - taken, t.amount);
            if (out == null) {
                out = new FluidStack(fluid, take);
            } else {
                out.amount += take;
            }
            taken += take;
            if (doDrain) {
                t.amount -= take;
                if (t.amount <= 0) mStoredFluid[i] = null;
            }
        }
        if (taken > 0 && doDrain) getBaseMetaTileEntity().markDirty();
        return out;
    }

    // ────────────────────────── 调度器 API（内部写入通道） ──────────────────────────

    /**
     * 流体入仓（调度器专用，不受"禁入"限制）：同种先合并再空罐，返回实际插入量。
     */
    public long insertFluid(FluidStack stack, boolean simulate) {
        if (!isFluid || stack == null || stack.amount <= 0) return 0;
        int remaining = stack.amount;
        final int cap = capacityNow();
        // 1) 合并同种
        for (int i = 0; i < slotCount && remaining > 0; i++) {
            FluidStack t = mStoredFluid[i];
            if (t == null || t.getFluid() != stack.getFluid() || t.amount >= cap) continue;
            int take = Math.min(remaining, cap - t.amount);
            if (!simulate) t.amount += take;
            remaining -= take;
        }
        // 2) 空罐
        for (int i = 0; i < slotCount && remaining > 0; i++) {
            if (mStoredFluid[i] != null && mStoredFluid[i].amount > 0) continue;
            int take = Math.min(remaining, cap);
            if (!simulate) {
                FluidStack ns = stack.copy();
                ns.amount = take;
                mStoredFluid[i] = ns;
            }
            remaining -= take;
        }
        int inserted = stack.amount - remaining;
        if (inserted > 0 && !simulate) {
            stack.amount = remaining;
            getBaseMetaTileEntity().markDirty();
        }
        return inserted;
    }

    /** 流体取料（调度器）：need.amount 为需求；成功返回 true，模拟/执行一致。 */
    public boolean extractFluid(FluidStack need, boolean simulate) {
        if (!isFluid || need == null || need.amount <= 0) return false;
        int avail = 0;
        for (int i = 0; i < slotCount; i++) {
            FluidStack t = mStoredFluid[i];
            if (t != null && t.getFluid() == need.getFluid() && t.isFluidEqual(need)) avail += t.amount;
        }
        if (avail < need.amount) return false;
        if (simulate) return true;
        int remaining = need.amount;
        for (int i = 0; i < slotCount && remaining > 0; i++) {
            FluidStack t = mStoredFluid[i];
            if (t == null || t.getFluid() != need.getFluid()) continue;
            int take = Math.min(remaining, t.amount);
            t.amount -= take;
            remaining -= take;
            if (t.amount <= 0) mStoredFluid[i] = null;
        }
        getBaseMetaTileEntity().markDirty();
        return true;
    }

    /** 物品入仓（调度器）：同款先合并（可至单格上限），再空槽拆分；返回插入量，stack 扣到余量。 */
    public int insertItem(ItemStack stack, boolean simulate) {
        if (isFluid || stack == null || stack.stackSize <= 0) return 0;
        int remaining = stack.stackSize;
        final int cap = capacityNow();
        for (int i = 0; i < slotCount && remaining > 0; i++) {
            ItemStack slot = mInventory[i];
            if (slot == null || slot.getMaxStackSize() == 0) continue;
            if (!gregtech.api.util.GTUtility.areStacksEqual(stack, slot, false)) continue;
            if (slot.stackSize >= cap) continue;
            int take = Math.min(remaining, cap - slot.stackSize);
            if (!simulate) {
                slot.stackSize += take;
                mInventory[i] = slot;
            }
            remaining -= take;
        }
        for (int i = 0; i < slotCount && remaining > 0; i++) {
            if (mInventory[i] != null && mInventory[i].stackSize > 0) continue;
            int take = Math.min(remaining, cap);
            if (!simulate) {
                ItemStack ns = stack.copy();
                ns.stackSize = take;
                mInventory[i] = ns;
            }
            remaining -= take;
        }
        int inserted = stack.stackSize - remaining;
        if (inserted > 0 && !simulate) {
            stack.stackSize = remaining;
            getBaseMetaTileEntity().markDirty();
        }
        return inserted;
    }

    /** 物品取料（调度器）：跨槽累计，返回实际取出量（≤need.stackSize）。 */
    public int extractItem(ItemStack need, boolean simulate) {
        if (isFluid || need == null || need.stackSize <= 0) return 0;
        int wanted = need.stackSize;
        int avail = 0;
        for (int i = 0; i < slotCount && avail < wanted; i++) {
            ItemStack slot = mInventory[i];
            if (slot != null && gregtech.api.util.GTUtility.areStacksEqual(need, slot, true)) avail += slot.stackSize;
        }
        int extracted = Math.min(avail, wanted);
        if (extracted <= 0 || simulate) return extracted;
        int remaining = extracted;
        for (int i = 0; i < slotCount && remaining > 0; i++) {
            ItemStack slot = mInventory[i];
            if (slot == null || !gregtech.api.util.GTUtility.areStacksEqual(need, slot, true)) continue;
            int take = Math.min(remaining, slot.stackSize);
            slot.stackSize -= take;
            remaining -= take;
            if (slot.stackSize <= 0) mInventory[i] = null;
        }
        getBaseMetaTileEntity().markDirty();
        return extracted;
    }

    /** 存量统计（通配匹配，不消耗）。 */
    public int countItem(ItemStack like) {
        if (isFluid || like == null) return 0;
        int total = 0;
        for (int i = 0; i < slotCount; i++) {
            ItemStack slot = mInventory[i];
            if (slot != null && gregtech.api.util.GTUtility.areStacksEqual(like, slot, true)) total += slot.stackSize;
        }
        return total;
    }

    /** 存在性检查（不消耗输入用）。 */
    public boolean hasItem(ItemStack like) {
        if (isFluid || like == null) return false;
        for (int i = 0; i < slotCount; i++) {
            ItemStack slot = mInventory[i];
            if (slot != null && com.gtlinepack.common.machine.LineModule.itemMatches(slot, like)) return true;
        }
        return false;
    }

    /** 遍历内容（拓扑/存在性检查用） */
    public java.util.List<ItemStack> itemContents() {
        java.util.List<ItemStack> list = new java.util.ArrayList<>();
        if (isFluid) return list;
        for (int i = 0; i < slotCount; i++) {
            if (mInventory[i] != null) list.add(mInventory[i]);
        }
        return list;
    }

    public java.util.List<FluidStack> fluidContents() {
        java.util.List<FluidStack> list = new java.util.ArrayList<>();
        if (!isFluid) return list;
        for (int i = 0; i < slotCount; i++) {
            if (mStoredFluid[i] != null && mStoredFluid[i].amount > 0) list.add(mStoredFluid[i]);
        }
        return list;
    }

    // ────────────────────────── NBT ──────────────────────────

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setInteger("GtlpCacheTier", cacheTier);
        aNBT.setBoolean("GtlpCacheFluid", isFluid);
        if (isFluid) {
            NBTTagList tanks = new NBTTagList();
            for (int i = 0; i < slotCount; i++) {
                NBTTagCompound tank = new NBTTagCompound();
                tank.setInteger("Slot", i);
                if (mStoredFluid[i] != null && mStoredFluid[i].amount > 0) mStoredFluid[i].writeToNBT(tank);
                tanks.appendTag(tank);
            }
            aNBT.setTag("GtlpTanks", tanks);
        }
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        if (isFluid) {
            NBTTagList tanks = aNBT.getTagList("GtlpTanks", Constants.NBT.TAG_COMPOUND);
            for (int i = 0; i < tanks.tagCount(); i++) {
                NBTTagCompound tank = tanks.getCompoundTagAt(i);
                int slot = tank.getInteger("Slot");
                if (slot >= 0 && slot < slotCount) mStoredFluid[slot] = FluidStack.loadFluidStackFromNBT(tank);
            }
        }
    }

    @Override
    public String[] getDescription() {
        return isFluid
            ? new String[] { "§b流体缓存仓 T" + cacheTier, "§f" + slotCount + " 罐 × " + formatNumber(capacityNow()) + " mB",
                "§e只出不进：中间产物专用", "§f空桶/空单元右键方块接取，管道可抽" }
            : new String[] { "§6物品缓存仓 T" + cacheTier, "§f" + slotCount + " 槽 × " + capacityNow() + "/格",
                "§e只出不进：中间产物专用", "§f手动/管道取出" };
    }

    private static String formatNumber(long n) {
        return n >= 1_000_000 ? (n / 1_000_000) + "M" : n >= 1_000 ? (n / 1_000) + "k" : String.valueOf(n);
    }
}
