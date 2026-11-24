package com.gtlinepack.common.gui;

import java.util.function.Supplier;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;
import gregtech.common.items.ItemIntegratedCircuit;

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
    private final IntSyncValue[] circuitSync = new IntSyncValue[MTEHatchLinePackBus.MODULE_SLOTS];

    public LinePackBusGui(MTEHatchLinePackBus hatch) {
        super(hatch);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        syncManager.registerSlotGroup("gtlinepack_modules", 1);
        syncManager.registerSlotGroup("gtlinepack_aux", 2);

        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            final int index = i;
            StringSyncValue sync = new StringSyncValue(
                () -> machine.moduleRecipeName[index],
                value -> machine.moduleRecipeName[index] = value).allowC2S();
            recipeNameSync[i] = sync;
            syncManager.syncValue("gtlinepack_recipe_" + i, sync);

            StringSyncValue keySync = new StringSyncValue(
                () -> machine.moduleRecipeKey[index] == null ? "" : machine.moduleRecipeKey[index],
                value -> machine.moduleRecipeKey[index] = value.isEmpty() ? null : value).allowC2S();
            syncManager.syncValue("gtlinepack_recipe_key_" + i, keySync);

            IntSyncValue circuit = new IntSyncValue(
                () -> machine.moduleCircuit[index],
                value -> machine.moduleCircuit[index] = value).allowC2S();
            circuitSync[i] = circuit;
            syncManager.syncValue("gtlinepack_circuit_" + i, circuit);
        }
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        @SuppressWarnings("rawtypes")
        ListWidget list = new ListWidget();
        list.scrollDirection(new VerticalScrollData())
            .full();
        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            list.child(createModuleBlock(i));
        }
        return content.child(list);
    }

    private Flow createModuleBlock(int index) {
        Flow block = Flow.column()
            .fullWidth()
            .height(SLOT_SIZE * 2)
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
        // 虚拟电路板：数值选择器（左键 +1，右键 -1），不占物品槽
        line2.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .onMouseTapped(button -> {
                    int step = button == 1 ? -1 : 1;
                    int max = ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER;
                    int current = machine.moduleCircuit[index];
                    int next = current + step;
                    if (next > max) next = 0;
                    if (next < 0) next = max;
                    circuitSync[index].setValue(next);
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> circuitText(index))).textAlign(Alignment.Center)
                        .height(SLOT_SIZE)));
        // 两个"不消耗输入"槽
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
        // 配方预览：输入物品（最多 3）→ 输出物品（最多 2）
        Flow preview = Flow.row()
            .coverChildren()
            .childPadding(0);
        for (int k = 0; k < 3; k++) {
            final int inputIndex = k;
            preview.child(recipeItem(index, true, inputIndex));
        }
        preview.child(
            new TextWidget<>("§7→").width(10)
                .height(SLOT_SIZE)
                .textAlign(Alignment.Center));
        for (int k = 0; k < 2; k++) {
            final int outputIndex = k;
            preview.child(recipeItem(index, false, outputIndex));
        }
        line2.child(preview);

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

    private ItemDisplayWidget recipeItem(int module, boolean input, int position) {
        Supplier<ItemStack> supplier = () -> {
            GTRecipe recipe = resolveRecipe(module);
            if (recipe == null) return null;
            ItemStack[] stacks = input ? recipe.mInputs : recipe.mOutputs;
            if (stacks == null) return null;
            int seen = 0;
            for (ItemStack stack : stacks) {
                if (stack == null) continue;
                if (seen == position) return stack;
                seen++;
            }
            return null;
        };
        return new ItemDisplayWidget().size(SLOT_SIZE, SLOT_SIZE)
            .displayAmount(true)
            .item(new NullableItemValue(supplier));
    }

    /** 从存储的 key（配方池 id#序号）在客户端解析出 GTRecipe。 */
    private GTRecipe resolveRecipe(int module) {
        String key = machine.moduleRecipeKey[module];
        if (key == null) return null;
        int split = key.lastIndexOf('#');
        if (split <= 0) return null;
        String mapId = key.substring(0, split);
        int wanted;
        try {
            wanted = Integer.parseInt(key.substring(split + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        RecipeMap<?> map = RecipeMap.ALL_RECIPE_MAPS.get(mapId);
        if (map == null) return null;
        int index = 0;
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe.mHidden) continue;
            if (index == wanted) return recipe;
            index++;
        }
        return null;
    }

    private String circuitText(int index) {
        int circuit = machine.moduleCircuit[index];
        if (circuit <= 0) return "§8-";
        return "§e" + circuit;
    }

    private static String truncate(String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        return text.substring(0, Math.max(1, max - 1)) + "…";
    }

    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + 110;
    }

    @Override
    protected int getBasePanelHeight() {
        // 只比标准仓高一点，模块块在滚动列表里翻，绝不超出屏幕
        return super.getBasePanelHeight() + 60;
    }
}
