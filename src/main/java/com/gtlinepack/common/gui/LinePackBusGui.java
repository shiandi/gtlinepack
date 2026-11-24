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
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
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
    private static final int BOARD_WIDTH = 172;
    private static final int TIER_X = 18;
    private static final int TIER_WIDTH = 30;
    private static final int GLYPH_X = 46;
    private static final int ARROW_X = GLYPH_X + 2 * SLOT_SIZE;
    private static final int OUT_X = ARROW_X + 10;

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
        // NEI 风格：输入图标×2 → 输出图标×2
        for (int k = 0; k < 2; k++) {
            row.child(
                itemWidget(index, true, k).left(GLYPH_X + k * SLOT_SIZE)
                    .top(0));
        }
        row.child(
            new TextWidget<>("§7→").width(10)
                .height(ROW_HEIGHT)
                .left(ARROW_X)
                .top(0)
                .textAlign(Alignment.Center));
        for (int k = 0; k < 2; k++) {
            row.child(
                itemWidget(index, false, k).left(OUT_X + k * SLOT_SIZE)
                    .top(0));
        }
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

        // 悬浮整行都能看到配方（? 只是提示）
        row.tooltipDynamic(tooltip -> {
            appendRecipeTooltip(tooltip, index);
            ItemStack stack = machine.getStackInSlot(index);
            if (stack != null) {
                MachineRecognition.Result result = MachineRecognition.validate(stack);
                if (result.ok() && result.tier < 0) {
                    tooltip.addLine("§7多方块等级由能源仓决定");
                }
            }
        });

        return row;
    }

    /** 行内物品图标（NEI 风格）。 */
    private ItemDisplayWidget itemWidget(int module, boolean input, int position) {
        java.util.function.Supplier<ItemStack> supplier = () -> {
            GTRecipe recipe = resolveRecipe(module);
            if (recipe == null) return null;
            ItemStack[] stacks = input ? recipe.mInputs : recipe.mOutputs;
            if (stacks == null) return null;
            int seen = 0;
            for (ItemStack stack : stacks) {
                if (stack == null) continue;
                if (seen == position) {
                    // 不消耗输入在 GT 里 stackSize=0，ItemDisplayWidget 会按空堆叠跳过，克隆成 1 才显示
                    if (stack.stackSize <= 0) {
                        ItemStack copy = stack.copy();
                        copy.stackSize = 1;
                        return copy;
                    }
                    return stack;
                }
                seen++;
            }
            return null;
        };
        return new ItemDisplayWidget().size(SLOT_SIZE, SLOT_SIZE)
            .displayAmount(true)
            .item(new NullableItemValue(supplier))
            .tooltipDynamic(tooltip -> {
                ItemStack shown = supplier.get();
                if (shown != null) tooltip.addFromItem(shown);
            });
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
            String amount;
            if (stack.stackSize <= 0) {
                amount = "§8×1（不消耗）";
            } else {
                amount = "§7×" + stack.stackSize;
            }
            tooltip.addLine("§f" + stack.getDisplayName() + " " + amount);
        }
    }

    private void appendFluids(RichTooltip tooltip, FluidStack[] stacks) {
        if (stacks == null) return;
        for (FluidStack stack : stacks) {
            if (stack == null) continue;
            tooltip.addLine("§b" + stack.getLocalizedName() + " §7" + stack.amount + "mB");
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
        if (result.tier < 0) return "§8能源";
        return "§e" + result.tierName();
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
