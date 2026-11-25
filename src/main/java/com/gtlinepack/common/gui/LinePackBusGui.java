package com.gtlinepack.common.gui;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.PatternInfo;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;

/**
 * 模块仓 GUI（AE2 样板方案）：每个模块两行。
 * 
 * <pre>
 * 第 1 行：[机器槽] [等级] [样板槽] [输入] 物品×9 流体×6
 * 第 2 行：                     [输出] 物品×9 流体×6
 * </pre>
 * 
 * 配方由样板决定：样板放槽里，GUI 只解码并显示（不提供配方选择器）。
 * 5 个模块/页，PagedWidget 翻页。
 */
public class LinePackBusGui extends MTEHatchBaseGui<MTEHatchLinePackBus> {

    private static final int SHOWN_PER_PAGE = 5;
    private static final int ROW_HEIGHT = SLOT_SIZE;
    private static final int BLOCK_HEIGHT = SLOT_SIZE * 2;
    private static final int BLOCK_GAP = 4;

    private static final int TIER_X = 18;
    private static final int TIER_WIDTH = 30;
    private static final int PATTERN_X = 48;
    private static final int LABEL_X = 66;
    private static final int LABEL_WIDTH = 24;
    private static final int ITEM_X = LABEL_X + LABEL_WIDTH;
    private static final int MAX_ITEM = 9;
    private static final int MAX_FLUID = 6;
    private static final int FLUID_X = ITEM_X + MAX_ITEM * SLOT_SIZE;
    private static final int BOARD_WIDTH = FLUID_X + MAX_FLUID * SLOT_SIZE;

    /** 样板解码缓存：样板槽物品变化时才重新解码（避免每帧 × 150 次解码卡死）。 */
    private final ItemStack[] cachedPatternStack = new ItemStack[MTEHatchLinePackBus.MODULE_SLOTS];
    private final PatternInfo[] cachedPatternInfo = new PatternInfo[MTEHatchLinePackBus.MODULE_SLOTS];
    private final ItemStack[] cachedMachineStack = new ItemStack[MTEHatchLinePackBus.MODULE_SLOTS];
    private final String[] cachedTierText = new String[MTEHatchLinePackBus.MODULE_SLOTS];

    public LinePackBusGui(MTEHatchLinePackBus hatch) {
        super(hatch);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        syncManager.registerSlotGroup("gtlinepack_modules", 1);
        syncManager.registerSlotGroup("gtlinepack_patterns", 1);
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        int pageHeight = SHOWN_PER_PAGE * (BLOCK_HEIGHT + BLOCK_GAP);
        int pages = (MTEHatchLinePackBus.MODULE_SLOTS + SHOWN_PER_PAGE - 1) / SHOWN_PER_PAGE;

        PagedWidget<?> pager = new PagedWidget<>();
        PagedWidget.Controller controller = new PagedWidget.Controller();
        pager.size(BOARD_WIDTH, pageHeight)
            .controller(controller)
            .initialPage(Math.max(0, Math.min(pages - 1, machine.clientPage)))
            .onPageChange(page -> machine.clientPage = page);

        for (int page = 0; page < pages; page++) {
            ParentWidget<?> pageWidget = new ParentWidget<>().size(BOARD_WIDTH, pageHeight);
            for (int row = 0; row < SHOWN_PER_PAGE; row++) {
                int module = page * SHOWN_PER_PAGE + row;
                if (module >= MTEHatchLinePackBus.MODULE_SLOTS) break;
                pageWidget.child(
                    createModuleBlock(module).left(0)
                        .top(row * (BLOCK_HEIGHT + BLOCK_GAP)));
            }
            pager.addPage(pageWidget);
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
            new TextWidget<>(IKey.dynamic(() -> "§e" + (machine.clientPage + 1) + "§7/" + pages)).width(40)
                .height(SLOT_SIZE)
                .left(SLOT_SIZE + 4)
                .top(pageRowY)
                .textAlign(Alignment.CenterLeft));
        board.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .left(SLOT_SIZE + 30)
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

    private ParentWidget<?> createModuleBlock(int index) {
        ParentWidget<?> block = new ParentWidget<>().width(BOARD_WIDTH)
            .height(BLOCK_HEIGHT);

        // 第 1 行：机器槽 + 等级 + 样板槽
        block.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(0)
                .slot(
                    new ModularSlot(machine.inventoryHandler, machine.moduleSlot(index))
                        .slotGroup("gtlinepack_modules")));
        block.child(
            new TextWidget<>(IKey.dynamic(() -> tierText(index))).width(TIER_WIDTH)
                .height(ROW_HEIGHT)
                .left(TIER_X)
                .top(0)
                .textAlign(Alignment.CenterLeft));
        block.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(PATTERN_X)
                .top(0)
                .slot(
                    new ModularSlot(machine.inventoryHandler, machine.patternSlot(index))
                        .slotGroup("gtlinepack_patterns")));

        // 第 1 行：输入
        block.child(
            new TextWidget<>("§f输入").width(LABEL_WIDTH)
                .height(ROW_HEIGHT)
                .left(LABEL_X)
                .top(0)
                .textAlign(Alignment.CenterLeft));
        for (int k = 0; k < MAX_ITEM; k++) {
            block.child(
                itemWidget(index, true, k).left(ITEM_X + k * SLOT_SIZE)
                    .top(0));
        }
        for (int k = 0; k < MAX_FLUID; k++) {
            block.child(
                fluidWidget(index, true, k).left(FLUID_X + k * SLOT_SIZE)
                    .top(0));
        }

        // 第 2 行：输出
        block.child(
            new TextWidget<>("§f输出").width(LABEL_WIDTH)
                .height(ROW_HEIGHT)
                .left(LABEL_X)
                .top(SLOT_SIZE)
                .textAlign(Alignment.CenterLeft));
        for (int k = 0; k < MAX_ITEM; k++) {
            block.child(
                itemWidget(index, false, k).left(ITEM_X + k * SLOT_SIZE)
                    .top(SLOT_SIZE));
        }
        for (int k = 0; k < MAX_FLUID; k++) {
            block.child(
                fluidWidget(index, false, k).left(FLUID_X + k * SLOT_SIZE)
                    .top(SLOT_SIZE));
        }

        // 整块悬浮：显示机器信息与完整配方（含流体）
        block.tooltipDynamic(tooltip -> appendTooltip(tooltip, index));
        return block;
    }

    private void appendTooltip(RichTooltip tooltip, int index) {
        ItemStack machineStack = machine.getStackInSlot(machine.moduleSlot(index));
        if (machineStack == null) {
            tooltip.addLine("§8机器槽为空");
        } else {
            MachineRecognition.Result result = MachineRecognition.validate(machineStack);
            if (result.ok()) {
                tooltip.addLine("§f" + result.machineName + " §7" + result.tierName());
                if (result.tier < 0) tooltip.addLine("§7多方块等级由能源仓决定");
            } else {
                tooltip.addLine("§c" + result.reason());
            }
        }

        if (machine.getStackInSlot(machine.patternSlot(index)) == null) {
            tooltip.addLine("§8样板槽为空（放 AE2 编码样板）");
            return;
        }
        PatternInfo info = patternInfo(index);
        if (info == null) {
            tooltip.addLine("§c样板无法解析（NBT 格式可能不支持）");
            return;
        }
        tooltip.addLine("§e输入：");
        appendItems(tooltip, info.itemInputs);
        appendFluids(tooltip, info.fluidInputs);
        tooltip.addLine("§e↓");
        tooltip.addLine("§a输出：");
        appendItems(tooltip, info.itemOutputs);
        appendFluids(tooltip, info.fluidOutputs);
    }

    private void appendItems(RichTooltip tooltip, List<ItemStack> stacks) {
        for (ItemStack stack : stacks) {
            tooltip.addLine("§f" + stack.getDisplayName() + " §7×" + stack.stackSize);
        }
    }

    private void appendFluids(RichTooltip tooltip, List<FluidStack> stacks) {
        for (FluidStack stack : stacks) {
            tooltip.addLine("§b" + stack.getLocalizedName() + " §7" + stack.amount + "mB");
        }
    }

    private ItemDisplayWidget itemWidget(int module, boolean input, int position) {
        return new ItemDisplayWidget().size(SLOT_SIZE, SLOT_SIZE)
            .displayAmount(true)
            .item(new NullableItemValue(() -> itemAt(module, input, position)))
            .tooltipDynamic(tooltip -> {
                ItemStack shown = itemAt(module, input, position);
                if (shown != null) tooltip.addFromItem(shown);
            });
    }

    private com.cleanroommc.modularui.widgets.FluidDisplayWidget fluidWidget(int module, boolean input, int position) {
        return new com.cleanroommc.modularui.widgets.FluidDisplayWidget().size(SLOT_SIZE, SLOT_SIZE)
            .displayAmount(true)
            .value(new NullableFluidValue(() -> fluidAt(module, input, position)));
    }

    private ItemStack itemAt(int module, boolean input, int position) {
        PatternInfo info = patternInfo(module);
        if (info == null) return null;
        List<ItemStack> list = input ? info.itemInputs : info.itemOutputs;
        if (position >= list.size()) return null;
        // 克隆成 1，避免 ItemDisplayWidget 对 stackSize<=0 跳过（样板里一般是正数，这里兜底）
        ItemStack stack = list.get(position);
        if (stack.stackSize <= 0) {
            ItemStack copy = stack.copy();
            copy.stackSize = 1;
            return copy;
        }
        return stack;
    }

    private FluidStack fluidAt(int module, boolean input, int position) {
        PatternInfo info = patternInfo(module);
        if (info == null) return null;
        List<FluidStack> list = input ? info.fluidInputs : info.fluidOutputs;
        return position < list.size() ? list.get(position) : null;
    }

    /** 客户端/服务端都可能拿不到 base TE 的 world，统一做空安全。 */
    private net.minecraft.world.World worldSafe() {
        try {
            return machine.getBaseMetaTileEntity() == null ? null
                : machine.getBaseMetaTileEntity()
                    .getWorld();
        } catch (Throwable t) {
            return null;
        }
    }

    private PatternInfo patternInfo(int module) {
        ItemStack pattern = machine.getStackInSlot(machine.patternSlot(module));
        if (pattern == null) {
            cachedPatternStack[module] = null;
            cachedPatternInfo[module] = null;
            return null;
        }
        // 每帧只做引用比较（O(1)）；引用变了才做一次深比较/解码
        if (cachedPatternStack[module] == pattern) return cachedPatternInfo[module];
        boolean same = false;
        try {
            same = ItemStack.areItemStacksEqual(cachedPatternStack[module], pattern);
        } catch (Throwable ignored) {}
        if (!same) {
            cachedPatternInfo[module] = PatternInfo.decode(pattern, worldSafe());
        }
        cachedPatternStack[module] = pattern;
        return cachedPatternInfo[module];
    }

    private String tierText(int index) {
        ItemStack stack = machine.getStackInSlot(machine.moduleSlot(index));
        if (stack == null) return "§8-";
        if (cachedMachineStack[index] == stack) return cachedTierText[index];
        MachineRecognition.Result result = MachineRecognition.validate(stack);
        String text;
        if (!result.ok()) {
            text = "§c!";
        } else if (result.tier < 0) {
            text = "";
        } else {
            text = "§e" + result.tierName();
        }
        cachedMachineStack[index] = stack;
        cachedTierText[index] = text;
        return text;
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
        // 内容宽：机器/等级/样板 + 输入输出各 9 物品 + 6 流体
        return super.getBasePanelWidth() + (BOARD_WIDTH - 176) + 24;
    }

    @Override
    protected int getBasePanelHeight() {
        return SHOWN_PER_PAGE * (BLOCK_HEIGHT + BLOCK_GAP) + SLOT_SIZE + 90;
    }
}
