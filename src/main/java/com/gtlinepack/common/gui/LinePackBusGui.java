package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.common.gui.modularui.hatch.MTEHatchInputBusGui;
import gregtech.common.modularui2.widget.builder.ItemSlotGridBuilder;

/**
 * 模块仓 GUI：左侧放机器槽位（2 列 × 4 行），右侧一列滚动显示每个槽的识别结果（等级 + 配方池）。
 * <p>
 * 面板往下加高而不是往右拉宽，避免占屏太大；槽多了右侧列表可滚动。
 */
public class LinePackBusGui extends MTEHatchInputBusGui {

    private static final int COLUMNS = 2;
    private static final int ROWS = MTEHatchLinePackBus.SLOTS / COLUMNS;
    private static final int INFO_WIDTH = 104;
    private static final int INFO_HEIGHT = SLOT_SIZE * ROWS;

    public LinePackBusGui(MTEHatchLinePackBus hatch) {
        super(hatch);
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        Flow row = Flow.row()
            .coverChildren()
            .childPadding(4);

        // 左：机器槽位
        row.child(
            new ItemSlotGridBuilder(machine.inventoryHandler, syncManager).size(COLUMNS, ROWS)
                .build());

        // 右：每个槽的识别信息（滚动列表）
        @SuppressWarnings("rawtypes")
        ListWidget info = new ListWidget();
        info.width(INFO_WIDTH)
            .height(INFO_HEIGHT);
        for (int i = 0; i < MTEHatchLinePackBus.SLOTS; i++) {
            final int slot = i;
            info.child(new TextWidget<>(IKey.dynamic(() -> describeSlot(slot))).height(10));
        }
        row.child(info);

        return content.child(row);
    }

    private String describeSlot(int slot) {
        ItemStack stack = machine.getStackInSlot(slot);
        if (stack == null) return "§8-" + (slot + 1) + " 空";
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        if (!result.ok()) return "§c" + (slot + 1) + " " + result.reason();
        String map = result.recipeMapId == null ? "?" : result.recipeMapId;
        return "§7" + (slot + 1) + " §fT" + result.tier + " §8" + map;
    }

    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + INFO_WIDTH + 8;
    }

    @Override
    protected int getBasePanelHeight() {
        return super.getBasePanelHeight() + INFO_HEIGHT - SLOT_SIZE * 2;
    }
}
