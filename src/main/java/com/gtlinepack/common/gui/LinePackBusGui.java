package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.layout.Grid;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;
import gregtech.common.modularui2.widget.builder.ItemSlotGridBuilder;

/**
 * 模块仓 GUI：
 * 
 * <pre>
 * [机器槽] [T1 | 配方池 ……占满一行]
 * [机器槽] [T2 | 配方池 ……]
 * ...
 * </pre>
 * 
 * 左边一列机器槽，右边每行显示该机器的等级 + 配方池；面板往下加高，不往右拉宽。
 * 槽位只接受通过 {@link MachineRecognition} 校验的机器。
 */
public class LinePackBusGui extends MTEHatchBaseGui<MTEHatchLinePackBus> {

    public LinePackBusGui(MTEHatchLinePackBus hatch) {
        super(hatch);
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        // 左：一列机器槽（1 列 × N 行）
        Grid slots = new ItemSlotGridBuilder(machine.inventoryHandler, syncManager).size(1, MTEHatchLinePackBus.SLOTS)
            .filter(
                stack -> MachineRecognition.validate(stack)
                    .ok())
            .build();

        // 右：与槽位逐行对齐的说明（等级 + 配方池），宽度占满剩余
        Flow textColumn = Flow.column()
            .widthRel(1f)
            .childPadding(0);
        for (int i = 0; i < MTEHatchLinePackBus.SLOTS; i++) {
            final int slot = i;
            textColumn.child(
                new TextWidget<>(IKey.dynamic(() -> describeSlot(slot))).widthRel(1f)
                    .height(SLOT_SIZE));
        }

        return content.child(
            Flow.row()
                .fullWidth()
                .child(slots)
                .child(textColumn));
    }

    private String describeSlot(int slot) {
        ItemStack stack = machine.getStackInSlot(slot);
        if (stack == null) return "§8" + (slot + 1) + "  空";
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        if (!result.ok()) return "§c" + (slot + 1) + "  " + result.reason();
        String map = result.recipeMapId == null ? "?" : result.recipeMapId;
        return "§7" + (slot + 1) + " §fT" + result.tier + " §8" + map;
    }

    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + 72;
    }

    @Override
    protected int getBasePanelHeight() {
        // 内容区默认只有 2 行槽的高度，按实际槽数往下加高
        return super.getBasePanelHeight() + (MTEHatchLinePackBus.SLOTS - 2) * SLOT_SIZE;
    }
}
