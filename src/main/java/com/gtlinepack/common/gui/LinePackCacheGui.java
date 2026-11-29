package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.FluidSlotSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.FluidDisplayWidget;
import com.cleanroommc.modularui.widgets.layout.Grid;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackCache;

import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;

/**
 * 缓存仓界面（阶段八 8-03）。硬要求：**按配置的槽数自动布局**——
 * 列数=min(ceil(sqrt(n)) 上限 8)，行数随之推导；改 config 槽数后界面自动跟随，无写死网格。
 * 物品：真实槽位，canPut=false / canTake=true（只出不进，手动可取）。
 * 流体：每罐 FluidSlot + NoFill 句柄（空桶/空单元可直接接取，注入被拒）。
 */
public class LinePackCacheGui extends MTEHatchBaseGui<MTEHatchLinePackCache> {

    public LinePackCacheGui(MTEHatchLinePackCache hatch) {
        super(hatch);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        if (!machine.isFluid) {
            syncManager.registerSlotGroup("gtlp_cache_items", gridCols(machine.slotCount));
        }
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);
        int n = machine.slotCount;
        int cols = gridCols(n);
        int rows = (n + cols - 1) / cols;

        if (machine.isFluid) {
            content.child(
                new Grid().coverChildren()
                    .top(14)
                    .size(cols * 18, rows * 18)
                    .gridOfWidthHeight(cols, rows, ($x, $y, index) -> {
                        if (index >= n) return new com.cleanroommc.modularui.widget.ParentWidget<>();
                        final com.cleanroommc.modularui.utils.fluid.FluidStackTank tank = machine
                            .getFluidTanks()[index];
                        // 满图标渲染（不按容量比例），存量/来源靠悬停标注
                        FluidDisplayWidget w = new FluidDisplayWidget() {

                            @Override
                            public int getCapacity() {
                                FluidStack f = tank.getFluid();
                                return f == null ? 1 : Math.max(1, f.amount);
                            }
                        };
                        return w.size(18, 18)
                            .displayAmount(false)
                            .value(new FluidSlotSyncHandler(tank))
                            .fluidTooltip((tt, fs) -> {
                                if (fs != null) {
                                    tt.addLine("§b" + fs.getLocalizedName());
                                    tt.addLine("§f注册名: " + TooltipUtil.fluidRegistry(fs.getFluid()));
                                    tt.addLine(TooltipUtil.fluidAmount(fs.amount, machine.capacityNow()));
                                    tt.addLine("§f来源: " + TooltipUtil.fluidMod(fs));
                                } else {
                                    tt.addLine("§f空罐 / " + machine.capacityNow() + " mB");
                                }
                            });
                    })
                    .center());
        } else {
            content.child(
                new Grid().coverChildren()
                    .top(14)
                    .size(cols * 18, rows * 18)
                    .gridOfWidthHeight(
                        cols,
                        rows,
                        ($x, $y, index) -> index < n ? new ItemSlot().size(18, 18)
                            .slot(
                                new ModularSlot(machine.getInventoryHandler(), index).slotGroup("gtlp_cache_items")
                                    .canPut(false)
                                    .canTake(true))
                            .tooltipDynamic(tt -> {
                                ItemStack st = machine.getStackInSlot(index);
                                if (st != null) tt.addLine("§f来源: " + TooltipUtil.itemOrigin(st));
                            }) : null)
                    .center());
        }
        content.child(
            new com.cleanroommc.modularui.widgets.TextWidget<>(
                IKey.str(
                    (machine.isFluid ? "§b流体缓存 T" : "§6物品缓存 T") + machine.cacheTier
                        + " §f"
                        + n
                        + " 槽 × "
                        + machine.capacityPerSlot
                        + (machine.isFluid ? " mB" : " /格"))).left(0)
                            .top(0)
                            .textAlign(Alignment.TopLeft));
        return content;
    }

    /** 自动布局：从 8 列往下找能整除 n 的列数（保证网格无空洞），n 为素数时退化为 1 列。 */
    private static int gridCols(int n) {
        if (n <= 1) return 1;
        for (int c = Math.min(8, n); c >= 1; c--) {
            if (n % c == 0) return c;
        }
        return 1;
    }
}
