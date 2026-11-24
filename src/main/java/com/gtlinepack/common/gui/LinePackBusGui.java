package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;

/**
 * 模块仓 GUI，一个模块占两行：
 * 
 * <pre>
 * 第 1 行：[机器槽]  [配方等级]  [配方池 / 机器标识]
 * 第 2 行：[虚拟电路板] [不消耗输入1] [不消耗输入2]  [配方（平时留空，NEI 覆盖后显示）]
 * </pre>
 */
public class LinePackBusGui extends MTEHatchBaseGui<MTEHatchLinePackBus> {

    private static final int TIER_WIDTH = 34;

    private final StringSyncValue[] recipeNameSync = new StringSyncValue[MTEHatchLinePackBus.MODULE_SLOTS];

    public LinePackBusGui(MTEHatchLinePackBus hatch) {
        super(hatch);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        syncManager.registerSlotGroup("gtlinepack_modules", 1);
        syncManager.registerSlotGroup("gtlinepack_circuits", 1);
        syncManager.registerSlotGroup("gtlinepack_aux", 2);
        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            final int index = i;
            StringSyncValue sync = new StringSyncValue(
                () -> machine.moduleRecipeName[index],
                value -> machine.moduleRecipeName[index] = value).allowC2S();
            recipeNameSync[i] = sync;
            syncManager.syncValue("gtlinepack_recipe_" + i, sync);
        }
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        Flow modules = Flow.column()
            .fullWidth()
            .childPadding(2);

        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            modules.child(createModuleBlock(i));
        }

        return content.child(modules);
    }

    private Flow createModuleBlock(int index) {
        Flow block = Flow.column()
            .fullWidth()
            .childPadding(0);

        // 第 1 行：机器 + 等级 + 配方池/标识
        Flow line1 = Flow.row()
            .fullWidth()
            .height(SLOT_SIZE);
        line1.child(
            new ItemSlot().size(SLOT_SIZE)
                .slot(
                    new ModularSlot(machine.inventoryHandler, machineSlotIndex(index))
                        .slotGroup("gtlinepack_modules")));
        line1.child(
            new TextWidget<>(IKey.dynamic(() -> tierText(index))).width(TIER_WIDTH)
                .height(SLOT_SIZE)
                .textAlign(Alignment.CenterLeft));
        line1.child(
            new TextWidget<>(IKey.dynamic(() -> poolText(index))).widthRel(1f)
                .height(SLOT_SIZE)
                .textAlign(Alignment.CenterLeft));

        // 第 2 行：电路板 + 两个不消耗输入 + 配方
        Flow line2 = Flow.row()
            .fullWidth()
            .height(SLOT_SIZE);
        line2.child(
            new ItemSlot().size(SLOT_SIZE)
                .slot(
                    new ModularSlot(machine.inventoryHandler, MTEHatchLinePackBus.CIRCUIT_OFFSET + index)
                        .slotGroup("gtlinepack_circuits")));
        line2.child(
            new ItemSlot().size(SLOT_SIZE)
                .slot(
                    new ModularSlot(machine.inventoryHandler, MTEHatchLinePackBus.AUX1_OFFSET + index)
                        .slotGroup("gtlinepack_aux")));
        line2.child(
            new ItemSlot().size(SLOT_SIZE)
                .slot(
                    new ModularSlot(machine.inventoryHandler, MTEHatchLinePackBus.AUX2_OFFSET + index)
                        .slotGroup("gtlinepack_aux")));
        line2.child(
            new TextWidget<>(IKey.dynamic(() -> recipeText(index))).widthRel(1f)
                .height(SLOT_SIZE)
                .textAlign(Alignment.CenterLeft));
        // 选中按钮：高亮本行（后续选中后从 NEI 选择配方）
        line2.child(
            new ButtonWidget<>().size(24, SLOT_SIZE)
                .onMouseTapped(button -> {
                    machine.clientSelectedModule = index;
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> machine.clientSelectedModule == index ? "§e✓" : "§7选"))
                        .textAlign(Alignment.Center)
                        .height(SLOT_SIZE)));

        block.child(line1);
        block.child(line2);
        return block;
    }

    /** 槽位索引：机器槽 = index。 */
    private int machineSlotIndex(int index) {
        return index;
    }

    private String tierText(int index) {
        ItemStack stack = machine.getStackInSlot(machineSlotIndex(index));
        if (stack == null) return "§8-";
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        if (!result.ok()) return "§c!";
        return "§e" + result.tierName();
    }

    private String poolText(int index) {
        ItemStack stack = machine.getStackInSlot(machineSlotIndex(index));
        if (stack == null) return "§8空槽";
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        if (!result.ok()) return "§c" + result.reason();
        return "§f" + result.identifier;
    }

    /** 配方显示：已指定则显示配方摘要，否则提示用命令/选择器指定。 */
    private String recipeText(int index) {
        if (machine.getStackInSlot(machineSlotIndex(index)) == null) return "§8配方：-";
        String name = machine.moduleRecipeName[index];
        if (name != null && !name.isEmpty()) return "§a配方：" + name;
        if (machine.clientSelectedModule == index) {
            return "§e▶ 已选中，配方未指定（/gtlinepack recipes " + (index + 1) + "）";
        }
        return "§8配方：未指定（点右侧『选』高亮）";
    }

    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + 96;
    }

    @Override
    protected int getBasePanelHeight() {
        // 每个模块两行
        return super.getBasePanelHeight() + (MTEHatchLinePackBus.MODULE_SLOTS * 2 - 2) * SLOT_SIZE;
    }
}
