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
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;
import gregtech.common.items.ItemIntegratedCircuit;

/**
 * 模块仓 GUI：每个模块固定两行，用绝对坐标摆放（不用 Flow 嵌套，避免布局错乱）。
 * 
 * <pre>
 * 第 1 行： [机器槽] [电压] [配方池]
 * 第 2 行： [电路号] [选] [配方预览：输入物品 → 输出物品]
 * </pre>
 * 
 * 不消耗输入（模具/电路）不再占模块槽，由调度器从输入总线自动匹配、不消耗（方案 A）。
 */
public class LinePackBusGui extends MTEHatchBaseGui<MTEHatchLinePackBus> {

    private static final int BLOCK_HEIGHT = SLOT_SIZE * 2;
    private static final int BOARD_WIDTH = 240;
    private static final int TIER_X = 20;
    private static final int TIER_WIDTH = 30;
    private static final int POOL_X = 52;
    private static final int CIRCUIT_X = 0;
    private static final int SELECT_X = 20;
    private static final int PREVIEW_X = 44;
    private static final int ARROW_WIDTH = 10;
    private static final int MAX_INPUTS = 3;
    private static final int MAX_OUTPUTS = 2;
    private static final int POOL_MAX_CHARS = 26;

    private final StringSyncValue[] recipeNameSync = new StringSyncValue[MTEHatchLinePackBus.MODULE_SLOTS];
    private final IntSyncValue[] circuitSync = new IntSyncValue[MTEHatchLinePackBus.MODULE_SLOTS];

    public LinePackBusGui(MTEHatchLinePackBus hatch) {
        super(hatch);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        syncManager.registerSlotGroup("gtlinepack_modules", 1);

        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            final int index = i;

            StringSyncValue nameSync = new StringSyncValue(
                () -> machine.moduleRecipeName[index],
                value -> machine.moduleRecipeName[index] = value).allowC2S();
            recipeNameSync[i] = nameSync;
            syncManager.syncValue("gtlinepack_recipe_" + i, nameSync);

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

        ParentWidget<?> board = new ParentWidget<>().width(BOARD_WIDTH)
            .height(MTEHatchLinePackBus.MODULE_SLOTS * BLOCK_HEIGHT)
            .left(0)
            .top(0);

        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            board.child(createModuleBlock(i));
        }

        return content.child(board);
    }

    private ParentWidget<?> createModuleBlock(int index) {
        ParentWidget<?> block = new ParentWidget<>().width(BOARD_WIDTH)
            .height(BLOCK_HEIGHT)
            .left(0)
            .top(index * BLOCK_HEIGHT);

        // 第 1 行
        block.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(0)
                .slot(new ModularSlot(machine.inventoryHandler, index).slotGroup("gtlinepack_modules")));
        block.child(
            new TextWidget<>(IKey.dynamic(() -> tierText(index))).width(TIER_WIDTH)
                .height(SLOT_SIZE)
                .left(TIER_X)
                .top(0)
                .textAlign(Alignment.CenterLeft));
        block.child(
            new TextWidget<>(IKey.dynamic(() -> poolText(index))).width(BOARD_WIDTH - POOL_X)
                .height(SLOT_SIZE)
                .left(POOL_X)
                .top(0)
                .textAlign(Alignment.CenterLeft));

        // 第 2 行：电路号 + 选 + 配方物品预览
        block.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(CIRCUIT_X)
                .top(SLOT_SIZE)
                .onMouseTapped(button -> {
                    int step = button == 1 ? -1 : 1;
                    int max = ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER;
                    int next = machine.moduleCircuit[index] + step;
                    if (next > max) next = 0;
                    if (next < 0) next = max;
                    circuitSync[index].setValue(next);
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> circuitText(index))).textAlign(Alignment.Center)
                        .height(SLOT_SIZE)));
        block.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(SELECT_X)
                .top(SLOT_SIZE)
                .onMouseTapped(button -> {
                    machine.clientSelectedModule = index;
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> machine.clientSelectedModule == index ? "§e✓" : "§7选"))
                        .textAlign(Alignment.Center)
                        .height(SLOT_SIZE)));

        int x = PREVIEW_X;
        for (int k = 0; k < MAX_INPUTS; k++) {
            block.child(
                recipeItem(index, true, k).left(x)
                    .top(SLOT_SIZE));
            x += SLOT_SIZE;
        }
        block.child(
            new TextWidget<>("§7→").width(ARROW_WIDTH)
                .height(SLOT_SIZE)
                .left(x)
                .top(SLOT_SIZE)
                .textAlign(Alignment.Center));
        x += ARROW_WIDTH;
        for (int k = 0; k < MAX_OUTPUTS; k++) {
            block.child(
                recipeItem(index, false, k).left(x)
                    .top(SLOT_SIZE));
            x += SLOT_SIZE;
        }

        return block;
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

    private GTRecipe resolveRecipe(int module) {
        String key = machine.moduleRecipeKey[module];
        if (key == null) return null;
        int split = key.lastIndexOf('#');
        if (split <= 0) return null;
        RecipeMap<?> map = RecipeMap.ALL_RECIPE_MAPS.get(key.substring(0, split));
        if (map == null) return null;
        int wanted;
        try {
            wanted = Integer.parseInt(key.substring(split + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        int index = 0;
        for (GTRecipe recipe : map.getAllRecipes()) {
            if (recipe.mHidden) continue;
            if (index == wanted) return recipe;
            index++;
        }
        return null;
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

    private String circuitText(int index) {
        int circuit = machine.moduleCircuit[index];
        return circuit <= 0 ? "§8-" : "§e" + circuit;
    }

    private static String truncate(String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        return text.substring(0, Math.max(1, max - 1)) + "…";
    }

    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + 64;
    }

    @Override
    protected int getBasePanelHeight() {
        // 8 行 × 36px 内容 + 玩家物品栏(80) + 边框
        return MTEHatchLinePackBus.MODULE_SLOTS * BLOCK_HEIGHT + 100;
    }
}
