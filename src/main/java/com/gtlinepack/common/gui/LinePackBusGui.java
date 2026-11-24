package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;

/**
 * 模块仓 GUI：一个模块两行，整体放在滚动列表里（固定面板高度，不往下无限加高）：
 * 
 * <pre>
 * 第 1 行：[机器槽] [电压] [配方池 / 机器标识]
 * 第 2 行：[虚拟电路板] [不消耗输入1] [不消耗输入2] [选] [配方摘要]
 * </pre>
 * 
 * 文本过长的会截断，避免超出面板。
 */
public class LinePackBusGui extends MTEHatchBaseGui<MTEHatchLinePackBus> {

    private static final int TIER_WIDTH = 32;
    private static final int SELECT_WIDTH = 22;
    private static final int POOL_MAX_CHARS = 22;
    private static final int RECIPE_MAX_CHARS = 30;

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

        @SuppressWarnings("rawtypes")
        ListWidget list = new ListWidget();
        list.full();
        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            list.child(createModuleBlock(i));
        }
        return content.child(list);
    }

    private Flow createModuleBlock(int index) {
        Flow block = Flow.column()
            .fullWidth()
            .childPadding(0);

        // 第 1 行：机器 + 电压 + 配方池（放最后，占满剩余）
        Flow line1 = Flow.row()
            .fullWidth()
            .height(SLOT_SIZE);
        line1.child(
            new ItemSlot().size(SLOT_SIZE)
                .slot(new ModularSlot(machine.inventoryHandler, index).slotGroup("gtlinepack_modules")));
        line1.child(
            new TextWidget<>(IKey.dynamic(() -> tierText(index))).width(TIER_WIDTH)
                .height(SLOT_SIZE)
                .textAlign(Alignment.CenterLeft));
        line1.child(
            new TextWidget<>(IKey.dynamic(() -> poolText(index))).widthRel(1f)
                .height(SLOT_SIZE)
                .textAlign(Alignment.CenterLeft));

        // 第 2 行：电路板 + 两个不消耗输入 + 选 + 配方（放最后）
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
            new ButtonWidget<>().size(SELECT_WIDTH, SLOT_SIZE)
                .onMouseTapped(button -> {
                    machine.clientSelectedModule = index;
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> machine.clientSelectedModule == index ? "§e✓" : "§7选"))
                        .textAlign(Alignment.Center)
                        .height(SLOT_SIZE)));
        line2.child(
            new TextWidget<>(IKey.dynamic(() -> recipeText(index))).widthRel(1f)
                .height(SLOT_SIZE)
                .textAlign(Alignment.CenterLeft));

        block.child(line1);
        block.child(line2);
        return block;
    }

    private String tierText(int index) {
        ItemStack stack = machine.getStackInSlot(index);
        if (stack == null) return "§8-";
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        if (!result.ok()) return "§c!";
        return "§e" + result.tierName();
    }

    private String poolText(int index) {
        ItemStack stack = machine.getStackInSlot(index);
        if (stack == null) return "§8空槽";
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        if (!result.ok()) return "§c" + truncate(result.reason(), POOL_MAX_CHARS);
        return "§f" + truncate(result.identifier, POOL_MAX_CHARS);
    }

    private String recipeText(int index) {
        if (machine.getStackInSlot(index) == null) return "§8配方：-";
        String name = machine.moduleRecipeName[index];
        if (name != null && !name.isEmpty()) return "§a" + truncate(name, RECIPE_MAX_CHARS);
        if (machine.clientSelectedModule == index) {
            return "§e已选中，配方未指定";
        }
        return "§8未指定配方";
    }

    private static String truncate(String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        return text.substring(0, Math.max(1, max - 1)) + "…";
    }

    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + 80;
    }
}
