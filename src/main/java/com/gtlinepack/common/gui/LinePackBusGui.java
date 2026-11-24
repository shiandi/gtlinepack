package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;

/**
 * 模块仓 GUI（紧凑版）：每个模块一行 18px：
 * 
 * <pre>
 * [机器槽] [电压] [配方池] [配方信息] [选]
 * </pre>
 * 
 * 配方物品/流体通过"配方信息"按钮的悬浮 tooltip 显示（NEI 风格）。
 */
public class LinePackBusGui extends MTEHatchBaseGui<MTEHatchLinePackBus> {

    private static final int ROW_HEIGHT = SLOT_SIZE;
    private static final int BOARD_WIDTH = 160;
    private static final int TIER_X = 18;
    private static final int TIER_WIDTH = 24;
    private static final int POOL_X = 44;
    private static final int POOL_WIDTH = BOARD_WIDTH - POOL_X - 2 * SLOT_SIZE;
    private static final int POOL_MAX_CHARS = 20;

    private final StringSyncValue[] recipeNameSync = new StringSyncValue[MTEHatchLinePackBus.MODULE_SLOTS];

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
        }
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        ParentWidget<?> board = new ParentWidget<>().width(BOARD_WIDTH)
            .height(MTEHatchLinePackBus.MODULE_SLOTS * ROW_HEIGHT)
            .left(0)
            .top(0);

        for (int i = 0; i < MTEHatchLinePackBus.MODULE_SLOTS; i++) {
            board.child(createModuleRow(i));
        }
        return content.child(board);
    }

    private ParentWidget<?> createModuleRow(int index) {
        ParentWidget<?> row = new ParentWidget<>().width(BOARD_WIDTH)
            .height(ROW_HEIGHT)
            .left(0)
            .top(index * ROW_HEIGHT);

        // 机器槽
        row.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(0)
                .slot(new ModularSlot(machine.inventoryHandler, index).slotGroup("gtlinepack_modules")));
        // 电压
        row.child(
            new TextWidget<>(IKey.dynamic(() -> tierText(index))).width(TIER_WIDTH)
                .height(ROW_HEIGHT)
                .left(TIER_X)
                .top(0)
                .textAlign(Alignment.CenterLeft));
        // 配方池
        row.child(
            new TextWidget<>(IKey.dynamic(() -> poolText(index))).width(POOL_WIDTH)
                .height(ROW_HEIGHT)
                .left(POOL_X)
                .top(0)
                .textAlign(Alignment.CenterLeft));
        // 配方信息（悬浮显示物品/流体）
        row.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(BOARD_WIDTH - 2 * SLOT_SIZE)
                .top(0)
                .child(
                    new TextWidget<>("§b?").textAlign(Alignment.Center)
                        .height(ROW_HEIGHT))
                .tooltipDynamic(tooltip -> appendRecipeTooltip(tooltip, index)));
        // 选中
        row.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(BOARD_WIDTH - SLOT_SIZE)
                .top(0)
                .onMouseTapped(button -> {
                    machine.clientSelectedModule = index;
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> machine.clientSelectedModule == index ? "§e✓" : "§7选"))
                        .textAlign(Alignment.Center)
                        .height(ROW_HEIGHT)));

        return row;
    }

    /** 悬浮提示：配方输入（物品/流体）→ 输出（物品/流体）。 */
    private void appendRecipeTooltip(RichTooltip tooltip, int module) {
        if (machine.getStackInSlot(module) == null) {
            tooltip.addLine("§8机器槽为空");
            return;
        }
        GTRecipe recipe = resolveRecipe(module);
        if (recipe == null) {
            tooltip.addLine("§8未指定配方（/gtlinepack recipes " + (module + 1) + "）");
            return;
        }
        tooltip.addLine("§e输入：");
        appendItems(tooltip, recipe.mInputs);
        appendFluids(tooltip, recipe.mFluidInputs);
        tooltip.addLine("§e↓");
        tooltip.addLine("§a输出：");
        appendItems(tooltip, recipe.mOutputs);
        appendFluids(tooltip, recipe.mFluidOutputs);
    }

    private void appendItems(RichTooltip tooltip, ItemStack[] stacks) {
        if (stacks == null) return;
        for (ItemStack stack : stacks) {
            if (stack == null) continue;
            tooltip.addFromItem(stack);
        }
    }

    private void appendFluids(RichTooltip tooltip, FluidStack[] stacks) {
        if (stacks == null) return;
        for (FluidStack stack : stacks) {
            if (stack == null) continue;
            tooltip.addFromFluid(stack);
        }
    }

    private GTRecipe resolveRecipe(int module) {
        if (machine.getStackInSlot(module) == null) return null;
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

    private static String truncate(String text, int max) {
        if (text == null) return "";
        if (text.length() <= max) return text;
        return text.substring(0, Math.max(1, max - 1)) + "…";
    }

    @Override
    protected boolean supportsBottomLeftCornerFlow() {
        return false;
    }

    @Override
    protected boolean supportsBottomRightCornerFlow() {
        return false;
    }

    @Override
    protected int getBasePanelWidth() {
        // 紧凑：只比标准仓略宽
        return super.getBasePanelWidth() + 8;
    }

    @Override
    protected int getBasePanelHeight() {
        // 8 行 × 18px 紧凑行 + 玩家物品栏
        return MTEHatchLinePackBus.MODULE_SLOTS * ROW_HEIGHT + 100;
    }
}
