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
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.FluidDisplayWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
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

    private static final int SHOWN_PER_PAGE = 5;
    private static final int PAGES = (MTEHatchLinePackBus.MODULE_SLOTS + SHOWN_PER_PAGE - 1) / SHOWN_PER_PAGE;
    private static final int ROW_HEIGHT = SLOT_SIZE;
    private static final int BLOCK_HEIGHT = SLOT_SIZE * 2;
    private static final int BLOCK_GAP = 6;
    private static final int TIER_X = 18;
    private static final int TIER_WIDTH = 30;
    private static final int LABEL_X = 48;
    private static final int LABEL_WIDTH = 24;
    private static final int GLYPH_X = LABEL_X + LABEL_WIDTH;
    private static final int MAX_ITEM_INPUTS = 9;
    private static final int MAX_FLUID_INPUTS = 6;
    private static final int MAX_ITEM_OUTPUTS = 9;
    private static final int MAX_FLUID_OUTPUTS = 6;
    private static final int BOARD_WIDTH = GLYPH_X + (MAX_ITEM_INPUTS + MAX_FLUID_INPUTS) * SLOT_SIZE;

    private final StringSyncValue[] recipeNameSync = new StringSyncValue[MTEHatchLinePackBus.MODULE_SLOTS];
    private final StringSyncValue[] recipeKeySync = new StringSyncValue[MTEHatchLinePackBus.MODULE_SLOTS];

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
            recipeKeySync[i] = keySync;
            syncManager.syncValue("gtlinepack_recipe_key_" + i, keySync);
        }
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        int pageHeight = SHOWN_PER_PAGE * (BLOCK_HEIGHT + BLOCK_GAP);
        int modulePages = (MTEHatchLinePackBus.MODULE_SLOTS + SHOWN_PER_PAGE - 1) / SHOWN_PER_PAGE;

        PagedWidget<?> pager = new PagedWidget<>();
        PagedWidget.Controller controller = new PagedWidget.Controller();
        pager.size(BOARD_WIDTH, pageHeight)
            .controller(controller)
            .initialPage(Math.max(0, Math.min(modulePages + MTEHatchLinePackBus.MODULE_SLOTS - 1, machine.clientPage)))
            .onPageChange(page -> machine.clientPage = page);

        // 前 modulePages 页：模块列表
        for (int page = 0; page < modulePages; page++) {
            ParentWidget<?> pageWidget = new ParentWidget<>().size(BOARD_WIDTH, pageHeight);
            for (int row = 0; row < SHOWN_PER_PAGE; row++) {
                int module = page * SHOWN_PER_PAGE + row;
                if (module >= MTEHatchLinePackBus.MODULE_SLOTS) break;
                pageWidget.child(
                    createModuleBlock(module, controller, modulePages).left(0)
                        .top(row * (BLOCK_HEIGHT + BLOCK_GAP)));
            }
            pager.addPage(pageWidget);
        }
        // 后 10 页：每个模块一个配方选择页
        for (int module = 0; module < MTEHatchLinePackBus.MODULE_SLOTS; module++) {
            pager.addPage(createRecipePage(module, pageHeight, controller, modulePages));
        }

        ParentWidget<?> board = new ParentWidget<>().width(BOARD_WIDTH)
            .height(pageHeight + SLOT_SIZE + 6)
            .left(0)
            .top(0);
        board.child(
            pager.left(0)
                .top(0));

        int pageRowY = pageHeight + 2;
        board.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(pageRowY)
                .onMouseTapped(b -> {
                    controller.previousPage();
                    return true;
                })
                .child(
                    new TextWidget<>("§7◀").width(SLOT_SIZE)
                        .height(SLOT_SIZE)
                        .textAlign(Alignment.Center)));
        board.child(
            new TextWidget<>(IKey.dynamic(() -> pageLabel(modulePages))).width(120)
                .height(SLOT_SIZE)
                .left(SLOT_SIZE + 4)
                .top(pageRowY)
                .textAlign(Alignment.CenterLeft));
        board.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(SLOT_SIZE + 124)
                .top(pageRowY)
                .onMouseTapped(b -> {
                    controller.nextPage();
                    return true;
                })
                .child(
                    new TextWidget<>("§7▶").width(SLOT_SIZE)
                        .height(SLOT_SIZE)
                        .textAlign(Alignment.Center)));

        return content.child(board);
    }

    private String pageLabel(int modulePages) {
        int page = machine.clientPage;
        if (page < modulePages) {
            return "§e" + (page + 1) + "§7/" + modulePages;
        }
        return "§e模块 " + (page - modulePages + 1) + " 配方";
    }

    private ParentWidget<?> createRecipePage(int module, int pageHeight, PagedWidget.Controller controller,
        int modulePages) {
        ParentWidget<?> page = new ParentWidget<>().size(BOARD_WIDTH, pageHeight);

        page.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(0)
                .onMouseTapped(b -> {
                    controller.setPage(modulePages - 1);
                    return true;
                })
                .child(
                    new TextWidget<>("§7←").width(SLOT_SIZE)
                        .height(SLOT_SIZE)
                        .textAlign(Alignment.Center)));
        page.child(
            new TextWidget<>(IKey.dynamic(() -> "§e模块 " + (module + 1) + " §7选中配方")).width(BOARD_WIDTH - 20)
                .height(SLOT_SIZE)
                .left(20)
                .top(0)
                .textAlign(Alignment.CenterLeft));

        ListWidget list = new ListWidget();
        list.scrollDirection(new VerticalScrollData())
            .width(BOARD_WIDTH)
            .height(pageHeight - SLOT_SIZE - 2)
            .left(0)
            .top(SLOT_SIZE + 2);

        RecipeMap<?> map = recipeMapOf(module);
        if (map != null) {
            int index = 0;
            for (GTRecipe recipe : map.getAllRecipes()) {
                if (recipe.mHidden) continue;
                if (index >= 80) break;
                final int recipeIndex = index;
                String label = describeRecipeShort(recipe);
                final String key = map.unlocalizedName + "#" + recipeIndex;
                list.child(
                    new ButtonWidget<>().width(BOARD_WIDTH)
                        .height(SLOT_SIZE)
                        .onMouseTapped(b -> {
                            recipeKeySync[module].setValue(key);
                            recipeNameSync[module].setValue(label);
                            controller.setPage(modulePages - 1);
                            return true;
                        })
                        .child(
                            new TextWidget<>("§7" + label).width(BOARD_WIDTH)
                                .height(SLOT_SIZE)
                                .textAlign(Alignment.CenterLeft)));
                index++;
            }
            if (index == 0) {
                list.child(
                    new TextWidget<>("§8该机器配方池为空").width(BOARD_WIDTH)
                        .height(SLOT_SIZE));
            }
        } else {
            list.child(
                new TextWidget<>("§8没有可用配方池（检查机器）").width(BOARD_WIDTH)
                    .height(SLOT_SIZE));
        }
        page.child(list);
        return page;
    }

    private String describeRecipeShort(GTRecipe recipe) {
        String out = "空";
        if (recipe.mOutputs != null) {
            for (ItemStack stack : recipe.mOutputs) {
                if (stack != null) {
                    out = stack.getDisplayName();
                    break;
                }
            }
        }
        StringBuilder sb = new StringBuilder(out);
        sb.append(" §8")
            .append(recipe.mEUt)
            .append("EU/t");
        String text = sb.toString();
        return text.length() > 34 ? text.substring(0, 33) + "…" : text;
    }

    private ParentWidget<?> createModuleBlock(int index, PagedWidget.Controller controller, int modulePages) {
        ParentWidget<?> block = new ParentWidget<>().width(BOARD_WIDTH)
            .height(BLOCK_HEIGHT)
            .left(0)
            .top((index % SHOWN_PER_PAGE) * (BLOCK_HEIGHT + BLOCK_GAP));

        // 第 1 行：机器槽 + 等级
        block.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(0)
                .slot(new ModularSlot(machine.inventoryHandler, index).slotGroup("gtlinepack_modules")));
        block.child(
            new TextWidget<>(IKey.dynamic(() -> tierText(index))).width(TIER_WIDTH)
                .height(ROW_HEIGHT)
                .left(TIER_X)
                .top(0)
                .textAlign(Alignment.CenterLeft));

        // 第 1 行：输入标签 + 输入物品 + 输入流体
        block.child(
            new TextWidget<>("§7输入").width(LABEL_WIDTH)
                .height(ROW_HEIGHT)
                .left(LABEL_X)
                .top(0)
                .textAlign(Alignment.CenterLeft));
        int x = GLYPH_X;
        for (int k = 0; k < MAX_ITEM_INPUTS; k++) {
            block.child(
                itemWidget(index, true, k).left(x)
                    .top(0));
            x += SLOT_SIZE;
        }
        for (int k = 0; k < MAX_FLUID_INPUTS; k++) {
            block.child(
                fluidWidget(index, true, k).left(x)
                    .top(0));
            x += SLOT_SIZE;
        }

        // 第 2 行：输出标签 + 输出物品 + 输出流体
        block.child(
            new TextWidget<>("§7输出").width(LABEL_WIDTH)
                .height(ROW_HEIGHT)
                .left(LABEL_X)
                .top(SLOT_SIZE)
                .textAlign(Alignment.CenterLeft));
        x = GLYPH_X;
        for (int k = 0; k < MAX_ITEM_OUTPUTS; k++) {
            block.child(
                itemWidget(index, false, k).left(x)
                    .top(SLOT_SIZE));
            x += SLOT_SIZE;
        }
        for (int k = 0; k < MAX_FLUID_OUTPUTS; k++) {
            block.child(
                fluidWidget(index, false, k).left(x)
                    .top(SLOT_SIZE));
            x += SLOT_SIZE;
        }

        // 选中
        block.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(SLOT_SIZE)
                .onMouseTapped(button -> {
                    machine.clientSelectedModule = index;
                    controller.setPage(modulePages + index);
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> machine.clientSelectedModule == index ? "§e✓" : "§7选"))
                        .width(SLOT_SIZE)
                        .height(SLOT_SIZE)
                        .textAlign(Alignment.Center)));

        // 整行悬浮都能看到配方
        block.tooltipDynamic(tooltip -> {
            appendRecipeTooltip(tooltip, index);
            ItemStack stack = machine.getStackInSlot(index);
            if (stack != null) {
                MachineRecognition.Result result = MachineRecognition.validate(stack);
                if (result.ok() && result.tier < 0) {
                    tooltip.addLine("§7多方块等级由能源仓决定");
                }
            }
        });

        return block;
    }

    private RecipeMap<?> recipeMapOf(int module) {
        ItemStack stack = machine.getStackInSlot(module);
        if (stack == null) return null;
        try {
            gregtech.api.interfaces.metatileentity.IMetaTileEntity mte = gregtech.common.blocks.ItemMachines
                .getMetaTileEntity(stack);
            if (mte instanceof gregtech.api.metatileentity.implementations.MTEBasicMachine basic) {
                return basic.getRecipeMap();
            }
            if (mte instanceof gregtech.api.metatileentity.implementations.MTEMultiBlockBase multi) {
                return multi.getRecipeMap();
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** 行内流体图标。 */
    private FluidDisplayWidget fluidWidget(int module, boolean input, int position) {
        java.util.function.Supplier<FluidStack> supplier = () -> {
            GTRecipe recipe = resolveRecipe(module);
            if (recipe == null) return null;
            FluidStack[] stacks = input ? recipe.mFluidInputs : recipe.mFluidOutputs;
            if (stacks == null) return null;
            int seen = 0;
            for (FluidStack stack : stacks) {
                if (stack == null) continue;
                if (seen == position) return stack;
                seen++;
            }
            return null;
        };
        return new FluidDisplayWidget().size(SLOT_SIZE, SLOT_SIZE)
            .displayAmount(true)
            .value(new NullableFluidValue(supplier));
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
        if (result.tier < 0) return "";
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
        return super.getBasePanelWidth() + 170;
    }

    @Override
    protected int getBasePanelHeight() {
        // 8 行 × 18px 紧凑行 + 玩家物品栏
        return SHOWN_PER_PAGE * (BLOCK_HEIGHT + BLOCK_GAP) + SLOT_SIZE + 90;
    }
}
