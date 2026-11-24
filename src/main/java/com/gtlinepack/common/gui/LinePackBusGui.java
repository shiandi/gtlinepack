package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;

/**
 * 模块仓 GUI，一行一个机器：
 * 
 * <pre>
 * [机器] [虚拟电路板] [电压等级] [机器标识/配方池 …占满一行]
 * </pre>
 * 
 * 虚拟电路板用来给每台机器单独指定配方（调度器后续读取）。
 */
public class LinePackBusGui extends MTEHatchBaseGui<MTEHatchLinePackBus> {

    private static final int TIER_WIDTH = 30;

    public LinePackBusGui(MTEHatchLinePackBus hatch) {
        super(hatch);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        syncManager.registerSlotGroup("gtlinepack_modules", 1);
        syncManager.registerSlotGroup("gtlinepack_circuits", 1);
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        Flow rows = Flow.column()
            .fullWidth()
            .childPadding(0);

        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            final int slot = i;
            Flow row = Flow.row()
                .fullWidth()
                .height(SLOT_SIZE);

            // 机器槽
            row.child(
                new ItemSlot().size(SLOT_SIZE)
                    .slot(new ModularSlot(machine.inventoryHandler, slot).slotGroup("gtlinepack_modules")));
            // 虚拟电路板槽
            row.child(
                new ItemSlot().size(SLOT_SIZE)
                    .slot(
                        new ModularSlot(machine.inventoryHandler, MTEHatchLinePackBus.MODULE_SLOTS + slot)
                            .slotGroup("gtlinepack_circuits")));
            // 电压等级
            row.child(
                new TextWidget<>(IKey.dynamic(() -> tierText(slot))).width(TIER_WIDTH)
                    .height(SLOT_SIZE)
                    .textAlign(Alignment.CenterLeft));
            // 标识/配方池，占满剩余
            row.child(
                new TextWidget<>(IKey.dynamic(() -> describeSlot(slot))).widthRel(1f)
                    .height(SLOT_SIZE)
                    .textAlign(Alignment.CenterLeft));

            rows.child(row);
        }

        return content.child(rows);
    }

    private String tierText(int slot) {
        ItemStack stack = machine.getStackInSlot(slot);
        if (stack == null) return "§8-";
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        if (!result.ok()) return "§c!";
        return "§e" + result.tierName();
    }

    private String describeSlot(int slot) {
        ItemStack stack = machine.getStackInSlot(slot);
        if (stack == null) return "§8空";
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        if (!result.ok()) return "§c" + result.reason();
        return "§f" + result.identifier;
    }

    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + 96;
    }

    @Override
    protected int getBasePanelHeight() {
        return super.getBasePanelHeight() + (MTEHatchLinePackBus.MODULE_SLOTS - 2) * SLOT_SIZE;
    }
}
