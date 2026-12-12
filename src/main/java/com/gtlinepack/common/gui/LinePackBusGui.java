package com.gtlinepack.common.gui;

import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.PatternInfo;
import com.gtlinepack.common.machine.RecipeMatch;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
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

    private static final int SHOWN_PER_PAGE = 4;
    private static final int ROW_HEIGHT = SLOT_SIZE;
    private static final int BLOCK_HEIGHT = SLOT_SIZE * 3;
    private static final int BLOCK_GAP = 4;

    private static final int TIER_X = 18;
    private static final int TIER_WIDTH = 30;
    private static final int PATTERN_X = 48;
    private static final int LABEL_X = 66;
    private static final int LABEL_WIDTH = 24;
    private static final int ITEM_X = LABEL_X + LABEL_WIDTH;
    private static final int MAX_ITEM = 6;
    private static final int MAX_FLUID = 6; // 显示前6，存储见 PatternInfo.MAX_IO=20
    private static final int FLUID_X = ITEM_X + MAX_ITEM * SLOT_SIZE;
    private static final int BOARD_WIDTH = FLUID_X + MAX_FLUID * SLOT_SIZE;

    /** 样板解码缓存：样板槽物品变化时才重新解码（避免每帧 × 150 次解码卡死）。 */
    private final ItemStack[] cachedPatternStack = new ItemStack[MTEHatchLinePackBus.MAX_MODULES];
    private final PatternInfo[] cachedPatternInfo = new PatternInfo[MTEHatchLinePackBus.MAX_MODULES];
    private final ItemStack[] cachedMachineStack = new ItemStack[MTEHatchLinePackBus.MAX_MODULES];
    private final String[] cachedTierText = new String[MTEHatchLinePackBus.MAX_MODULES];
    private final PatternInfo[] cachedMatchBase = new PatternInfo[MTEHatchLinePackBus.MAX_MODULES];
    private final RecipeMatch[] cachedMatch = new RecipeMatch[MTEHatchLinePackBus.MAX_MODULES];
    private final int[] cachedCircuitForMatch = new int[MTEHatchLinePackBus.MAX_MODULES];
    private final ItemStack[] cachedAuxForMatch = new ItemStack[MTEHatchLinePackBus.MAX_MODULES];
    private final ItemStack[] cachedMachineForMatch = new ItemStack[MTEHatchLinePackBus.MAX_MODULES];
    private final String[] cachedPoolForMatch = new String[MTEHatchLinePackBus.MAX_MODULES];
    private final ItemStack[] cachedTierForMatch = new ItemStack[MTEHatchLinePackBus.MAX_MODULES];
    private final CircuitSlotHandler circuitHandler;
    private final IntSyncValue[] enabledSync = new IntSyncValue[MTEHatchLinePackBus.MAX_MODULES];
    private final StringSyncValue[] poolSync = new StringSyncValue[MTEHatchLinePackBus.MAX_MODULES];
    private final ButtonWidget<?>[] poolButtons = new ButtonWidget<?>[MTEHatchLinePackBus.MAX_MODULES];
    private final String[] poolTextKey = new String[MTEHatchLinePackBus.MAX_MODULES];
    private final String[] poolTextVal = new String[MTEHatchLinePackBus.MAX_MODULES];
    private final java.util.List<String>[] poolOptions = new java.util.List[MTEHatchLinePackBus.MAX_MODULES];
    private final IntSyncValue[] voltageSync = new IntSyncValue[MTEHatchLinePackBus.MAX_MODULES];
    private final IntSyncValue[] parallelSync = new IntSyncValue[MTEHatchLinePackBus.MAX_MODULES];
    private final String[] pushedPowerInfo = new String[MTEHatchLinePackBus.MAX_MODULES];
    private final String[] pushedDiag = new String[MTEHatchLinePackBus.MAX_MODULES];
    /** 主机推送：电压档设置上限（能源仓等级+1）。 */
    private int clientVoltCap = 14;
    private int clientHostedLocal;
    private int clientParallelCap = 1024;
    private final String[] pushedSummary = new String[1];

    /** 服务端推送的槽位内容（客户端用）：机器 / 样板 / 辅助。 */
    private final ItemStack[] pushedMachine = new ItemStack[MTEHatchLinePackBus.MAX_MODULES];
    private final ItemStack[] pushedPattern = new ItemStack[MTEHatchLinePackBus.MAX_MODULES];
    private final ItemStack[] pushedAux = new ItemStack[MTEHatchLinePackBus.MAX_MODULES];
    private final String[] clientStr = new String[MTEHatchLinePackBus.MAX_MODULES * 3];
    /** 控制器运行状态（同步到客户端）。 */
    private final int[] pushedRuntime = new int[MTEHatchLinePackBus.MAX_MODULES];
    /** 服务端编码缓存：栈引用不变就不重新压缩编码。 */
    private final ItemStack[] serverStackCache = new ItemStack[MTEHatchLinePackBus.MAX_MODULES * 3];
    private final String[] serverStrCache = new String[MTEHatchLinePackBus.MAX_MODULES * 3];

    public LinePackBusGui(MTEHatchLinePackBus hatch) {
        super(hatch);
        this.circuitHandler = new CircuitSlotHandler(hatch);
        java.util.Arrays.fill(clientStr, "");
        java.util.Arrays.fill(serverStrCache, "");
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        syncManager.registerSlotGroup("gtlinepack_modules", 1);
        syncManager.registerSlotGroup("gtlinepack_patterns", 1);
        syncManager.registerSlotGroup("gtlinepack_aux", 1);
        syncManager.registerSlotGroup("gtlinepack_tiers", 1);
        for (int i = 0; i < machine.moduleCount; i++) {
            final int index = i;
            IntSyncValue en = new IntSyncValue(() -> machine.moduleEnabled[index] ? 1 : 0, value -> {
                machine.moduleEnabled[index] = value != 0;
                if (
                    !machine.getBaseMetaTileEntity()
                        .isClientSide()
                ) {
                    machine.getBaseMetaTileEntity()
                        .markDirty();
                }
            }).allowC2S();
            enabledSync[i] = en;
            syncManager.syncValue("gtlinepack_enabled_" + i, en);

            IntSyncValue volt = new IntSyncValue(() -> machine.moduleVoltage[index], value -> {
                machine.moduleVoltage[index] = value;
                if (
                    !machine.getBaseMetaTileEntity()
                        .isClientSide()
                ) machine.getBaseMetaTileEntity()
                    .markDirty();
            }).allowC2S();
            voltageSync[i] = volt;
            syncManager.syncValue("gtlinepack_volt_" + i, volt);

            IntSyncValue para = new IntSyncValue(() -> machine.moduleParallel[index], value -> {
                machine.moduleParallel[index] = Math.min(Math.max(1, machine.clientParallelCap), Math.max(1, value));
                if (
                    !machine.getBaseMetaTileEntity()
                        .isClientSide()
                ) machine.getBaseMetaTileEntity()
                    .markDirty();
            }).allowC2S();
            parallelSync[i] = para;
            syncManager.syncValue("gtlinepack_para_" + i, para);

            StringSyncValue pi = new StringSyncValue(
                () -> pushedPowerInfo[index] == null ? "" : pushedPowerInfo[index],
                v -> pushedPowerInfo[index] = v,
                () -> machine.clientPowerInfo[index] == null ? "" : machine.clientPowerInfo[index],
                v -> {});
            syncManager.syncValue("gtlinepack_power_" + i, pi);
            StringSyncValue pool = new StringSyncValue(
                () -> machine.modulePool[index] == null ? "" : machine.modulePool[index],
                v -> {
                    machine.modulePool[index] = v == null || v.isEmpty() ? null : v;
                    if (
                        !machine.getBaseMetaTileEntity()
                            .isClientSide()
                    ) machine.getBaseMetaTileEntity()
                        .markDirty();
                }).allowC2S();
            poolSync[index] = pool;
            syncManager.syncValue("gtlinepack_pool_" + i, pool);

        }
        StringSyncValue ps = new StringSyncValue(
            () -> pushedSummary[0] == null ? "" : pushedSummary[0],
            v -> pushedSummary[0] = v,
            () -> machine.clientPowerSummary == null ? "" : machine.clientPowerSummary,
            v -> {});
        syncManager.syncValue("gtlinepack_power_summary", ps);
        IntSyncValue cap = new IntSyncValue(
            () -> clientVoltCap,
            v -> clientVoltCap = v,
            () -> machine.clientVoltageCap,
            v -> {});
        syncManager.syncValue("gtlinepack_voltcap", cap);
        IntSyncValue hosted = new IntSyncValue(
            () -> clientHostedLocal,
            v -> clientHostedLocal = v,
            () -> machine.clientHosted,
            v -> {});
        syncManager.syncValue("gtlinepack_hosted", hosted);
        IntSyncValue pcap = new IntSyncValue(
            () -> clientParallelCap,
            v -> clientParallelCap = v,
            () -> machine.clientParallelCap,
            v -> {});
        syncManager.syncValue("gtlinepack_paracap", pcap);
        for (int i = 0; i < machine.moduleCount; i++) {
            final int row = i;
            registerPush(
                syncManager,
                "gtlinepack_push_m_" + i,
                i * 3,
                () -> machine.getStackInSlot(machine.moduleSlot(row)));
            registerPush(
                syncManager,
                "gtlinepack_push_p_" + i,
                i * 3 + 1,
                () -> machine.getStackInSlot(machine.patternSlot(row)));
            registerPush(
                syncManager,
                "gtlinepack_push_a_" + i,
                i * 3 + 2,
                () -> machine.getStackInSlot(machine.auxSlot(row)));

            IntSyncValue rt = new IntSyncValue(
                () -> pushedRuntime[row],
                value -> pushedRuntime[row] = value,
                () -> machine.clientRuntimeState[row],
                value -> {});
            syncManager.syncValue("gtlinepack_runtime_" + i, rt);

            StringSyncValue di = new StringSyncValue(
                () -> pushedDiag[row] == null ? "" : pushedDiag[row],
                v -> pushedDiag[row] = v,
                () -> machine.clientModuleDiag[row] == null ? "" : machine.clientModuleDiag[row],
                v -> {});
            syncManager.syncValue("gtlinepack_diag_" + i, di);
        }
    }

    /** 服务端→客户端推送槽位内容；客户端缓存到 pushed* 供识别/解码/预览。 */
    private void registerPush(PanelSyncManager syncManager, String key, int slotIdx,
        java.util.function.Supplier<ItemStack> liveStack) {
        ItemStack[] pushed = slotIdx % 3 == 0 ? pushedMachine : slotIdx % 3 == 1 ? pushedPattern : pushedAux;
        final int idx = slotIdx;
        StringSyncValue push = new StringSyncValue(() -> clientStr[idx], v -> {
            clientStr[idx] = v == null ? "" : v;
            pushed[idx / 3] = ItemCodecs.decode(clientStr[idx]);
        }, () -> {
            ItemStack cur = liveStack.get();
            if (serverStackCache[idx] == cur) return serverStrCache[idx];
            serverStackCache[idx] = cur;
            serverStrCache[idx] = ItemCodecs.encode(cur);
            return serverStrCache[idx];
        }, v -> {});
        syncManager.syncValue(key, push);
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);

        int pageHeight = SHOWN_PER_PAGE * (BLOCK_HEIGHT + BLOCK_GAP);
        int pages = (machine.moduleCount + SHOWN_PER_PAGE - 1) / SHOWN_PER_PAGE;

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
                if (module >= machine.moduleCount) break;
                pageWidget.child(
                    createModuleBlock(module, syncManager).left(0)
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
        // 翻页控件用横向 Flow，保证 ◀ 页码 ▶ 始终同一行
        Flow pageRow = Flow.row()
            .coverChildrenHeight()
            .width(72)
            .left(0)
            .top(pageRowY);
        pageRow.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .onMouseTapped(b -> {
                    controller.previousPage();
                    return true;
                })
                .child(
                    new TextWidget<>("§f◀").width(SLOT_SIZE)
                        .height(SLOT_SIZE)
                        .textAlign(Alignment.Center)));
        pageRow.child(
            new TextWidget<>(IKey.dynamic(() -> "§f" + (machine.clientPage + 1) + "§f/§f" + pages)).width(24)
                .height(SLOT_SIZE)
                .textAlign(Alignment.Center));
        pageRow.child(
            new ButtonWidget<>().size(SLOT_SIZE, SLOT_SIZE)
                .onMouseTapped(b -> {
                    controller.nextPage();
                    return true;
                })
                .child(
                    new TextWidget<>("§f▶").width(SLOT_SIZE)
                        .height(SLOT_SIZE)
                        .textAlign(Alignment.Center)));
        board.child(pageRow);

        board.child(
            new TextWidget<>(IKey.dynamic(() -> pushedSummary[0] == null ? "" : pushedSummary[0]))
                .width(BOARD_WIDTH - 80)
                .height(SLOT_SIZE)
                .left(80)
                .top(pageRowY)
                .textAlign(Alignment.CenterLeft));

        return content.child(board);
    }

    private ParentWidget<?> createModuleBlock(int index, PanelSyncManager syncManager) {
        ParentWidget<?> block = new ParentWidget<>().width(BOARD_WIDTH)
            .height(BLOCK_HEIGHT);

        // 第 1 行：机器槽 + 等级 + 样板槽
        block.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(0)
                .slot(
                    new ModularSlot(machine.inventoryHandler, machine.moduleSlot(index))
                        .slotGroup("gtlinepack_modules"))
                .tooltipDynamic(tooltip -> appendDiagTooltip(tooltip, index)));
        block.child(
            new TextWidget<>(IKey.dynamic(() -> matchStatusText(index))).width(TIER_WIDTH)
                .height(ROW_HEIGHT)
                .left(TIER_X)
                .top(0)
                .textAlign(Alignment.CenterLeft)
                .tooltipDynamic(tooltip -> appendPowerTooltip(tooltip, index)));
        // 第 2 行等级列：配方匹配状态（✓/✗）
        block.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(PATTERN_X)
                .top(0)
                .slot(
                    new ModularSlot(machine.inventoryHandler, machine.patternSlot(index))
                        .slotGroup("gtlinepack_patterns"))
                .tooltipDynamic(tooltip -> appendPatternDiag(tooltip, index)));

        // 第 2 行等级列下方：启停按钮（停用 = 调度器跳过这条配方，防止抢料）
        block.child(
            new ButtonWidget<>().size(TIER_WIDTH, SLOT_SIZE)
                .left(TIER_X)
                .top(SLOT_SIZE)
                .onMouseTapped(button -> {
                    enabledSync[index].setValue(machine.moduleEnabled[index] ? 0 : 1);
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> machine.moduleEnabled[index] ? "§a运行中" : "§f已停用"))
                        .width(TIER_WIDTH)
                        .height(SLOT_SIZE)
                        .textAlign(Alignment.Center)));

        // 第 2 行最左：不消耗输入（模具/电路）辅助槽——只用于配方匹配，不被消耗
        block.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(0)
                .top(SLOT_SIZE)
                .slot(new ModularSlot(machine.inventoryHandler, machine.auxSlot(index)).slotGroup("gtlinepack_aux")));

        // 第 2 行：电路选择器（GT 原生幽灵电路槽管线：滚轮/点击/Shift+左键面板）
        block.child(
            new CircuitSelectorWidget(machine, index, circuitHandler, syncManager).left(PATTERN_X)
                .top(SLOT_SIZE));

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

        addPowerRow(block, index);
        return block;
    }

    private ItemDisplayWidget itemWidget(int module, boolean input, int position) {
        return new ItemDisplayWidget().size(SLOT_SIZE, SLOT_SIZE)
            .displayAmount(true)
            .item(new NullableItemValue(() -> itemAt(module, input, position)))
            .tooltipDynamic(tooltip -> {
                ItemStack shown = itemAt(module, input, position);
                if (shown == null) {
                    tooltip.addLine("§f空");
                } else {
                    tooltip.addFromItem(shown);
                    tooltip.addLine("§f来源: " + TooltipUtil.itemOrigin(shown));
                }
            });
    }

    private com.cleanroommc.modularui.widgets.FluidDisplayWidget fluidWidget(int module, boolean input, int position) {
        return new com.cleanroommc.modularui.widgets.FluidDisplayWidget().size(SLOT_SIZE, SLOT_SIZE)
            .displayAmount(true)
            .value(new NullableFluidValue(() -> fluidAt(module, input, position)))
            .fluidTooltip((tooltip, fluid) -> {
                if (fluid == null) {
                    tooltip.addLine("§f空");
                    return;
                }
                tooltip.addLine("§b" + fluid.getLocalizedName());
                tooltip.addLine("§f注册名: " + TooltipUtil.fluidRegistry(fluid.getFluid()));
                tooltip.addLine("§f" + fluid.amount + " mB");
                if (fluid.getFluid() != null) {
                    tooltip.addLine(
                        "§f温度: " + fluid.getFluid()
                            .getTemperature(fluid) + "K");
                }
                tooltip.addLine("§f来源: " + TooltipUtil.fluidMod(fluid));
            });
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

    /** 配方匹配结果（按样板缓存，只在样板变化时重算一次）。 */
    /** 临时诊断：样板槽客户端状态与解码结果。 */
    private void appendPatternDiag(RichTooltip tooltip, int index) {
        tooltip.clearText();
        tooltip.addLine("§e样板槽诊断 #" + (index + 1));
        ItemStack stack = null;
        try {
            stack = machine.getStackInSlot(machine.patternSlot(index));
        } catch (Throwable t) {
            tooltip.addLine("§c读取异常: " + t);
        }
        if (stack == null) {
            tooltip.addLine("§f客户端: 空 (槽位" + machine.patternSlot(index) + ")");
            appendClientInvMap(tooltip);
            return;
        }
        tooltip.addLine(
            "§f客户端: " + stack
                .getDisplayName() + " meta:" + stack.getItemDamage() + " tag:" + (stack.hasTagCompound() ? "Y" : "N"));
        tooltip.addLine("§fisEncoded: " + PatternInfo.isEncodedPattern(stack));
        PatternInfo info = patternInfo(index);
        if (info == null) {
            tooltip.addLine("§c解码: 失败(null)");
        } else {
            tooltip.addLine(
                "§a解码: in=" + info.itemInputs.size()
                    + "/"
                    + info.fluidInputs.size()
                    + " out="
                    + info.itemOutputs.size()
                    + "/"
                    + info.fluidOutputs.size());
            tooltip.addLine("§fmap提示: " + (info.recipeMapHint == null ? "无" : info.recipeMapHint));
        }
    }

    /** 临时诊断：客户端视角的全部 32 格内容（定位索引错位/同步缺口）。 */
    private void appendClientInvMap(RichTooltip tooltip) {
        StringBuilder map = new StringBuilder("§f全栏:");
        int len = 32;
        try {
            len = machine.getSizeInventory();
        } catch (Throwable ignored) {}
        map.append("(len=")
            .append(len)
            .append(")");
        boolean any = false;
        for (int i = 0; i < len && i < 32; i++) {
            ItemStack st = null;
            try {
                st = machine.getStackInSlot(i);
            } catch (Throwable ignored) {}
            if (st != null) {
                any = true;
                String name = st.getUnlocalizedName();
                name = name.replace("tile.gt.", "")
                    .replace("item.", "")
                    .replace("gregtech.", "");
                map.append(" §f")
                    .append(i)
                    .append("=")
                    .append(name)
                    .append("@")
                    .append(st.getItemDamage());
            }
        }
        if (!any) map.append(" §c全空");
        tooltip.addLine(map.toString());
    }

    private RecipeMatch recipeMatch(int module) {
        PatternInfo info = patternInfo(module);
        if (info == null) {
            cachedMatchBase[module] = null;
            cachedMatch[module] = null;
            return null;
        }
        ItemStack auxNow = machine.getStackInSlot(machine.auxSlot(module));
        ItemStack machineStack = machine.getStackInSlot(machine.moduleSlot(module));
        ItemStack tierNow = machine.getStackInSlot(machine.tierSlot(module));
        String poolNow = machine.modulePool[module];
        if (
            cachedMatchBase[module] == info && cachedCircuitForMatch[module] == machine.moduleCircuit[module]
                && cachedAuxForMatch[module] == auxNow
                && cachedMachineForMatch[module] == machineStack
                && cachedTierForMatch[module] == tierNow
                && java.util.Objects.equals(cachedPoolForMatch[module], poolNow)
        ) {
            return cachedMatch[module];
        }
        gregtech.api.interfaces.metatileentity.IMetaTileEntity mte = null;
        try {
            if (machineStack != null) mte = MachineRecognition.resolve(machineStack);
        } catch (Throwable ignored) {}
        cachedMatchBase[module] = info;
        cachedCircuitForMatch[module] = machine.moduleCircuit[module];
        cachedAuxForMatch[module] = auxNow;
        cachedMachineForMatch[module] = machineStack;
        cachedTierForMatch[module] = tierNow;
        cachedPoolForMatch[module] = poolNow;
        java.util.List<ItemStack> provided = new java.util.ArrayList<>();
        if (auxNow != null) provided.add(auxNow);
        com.gtlinepack.common.machine.SpecialMachine sm = com.gtlinepack.common.machine.SpecialMachine.of(mte);
        int tv = sm.readTierValue(tierNow);
        cachedMatch[module] = RecipeMatch
            .match(info, mte, worldSafe(), machine.moduleCircuit[module], provided, sm, tv, poolNow);
        return cachedMatch[module];
    }

    private String matchStatusText(int module) {
        if (clientHostedLocal == 0) return "§e未成型";
        int code = pushedRuntime[module];
        if (code > 0) {
            com.gtlinepack.common.machine.LineModule.State[] all = com.gtlinepack.common.machine.LineModule.State
                .values();
            com.gtlinepack.common.machine.LineModule.State st = all[Math.min(code / 100, all.length - 1)];
            int pct = code % 100;
            switch (st) {
                case RUNNING:
                    return "§a" + pct + "%";
                case STARVED:
                    return "§c缺料";
                case NO_POWER:
                    return "§6缺电";
                case WAITING:
                    return "§f待命";
                case IDLE:
                    return "§f等料";
                case NO_OUTPUT:
                    return "§6缺输出";
                case OVERLOAD:
                    return "§6过载";
                case DISABLED:
                    return "§f停";
                case MISMATCH:
                    return "§c✗";
                case POOL_CONFLICT:
                    return "§6冲突";
                case NO_RECIPE:
                    return "§f-";
                default:
                    return "";
            }
        }
        // 不再用客户端匹配结果显示 ✓（防"无主机也能跑"的误导）；成型后由服务器状态驱动
        if (viewMachine(module) == null) return "";
        if (viewPattern(module) == null) return "§f-";
        return "§e未成型";
    }

    /** 机器槽悬停：显示控制器推送的完整诊断（状态/缺料原因/电力/暂存）。 */
    private void appendDiagTooltip(RichTooltip tooltip, int index) {
        String diag = pushedDiag[index];
        if (diag == null || diag.isEmpty()) {
            tooltip.addLine("§e主机结构成型后才有诊断数据");
            tooltip.addLine("§7(单独摆放本仓时只显示样板解码)");
            return;
        }
        for (String line : diag.split("\n")) {
            tooltip.addLine(line);
        }
    }

    private void appendMatchTooltip(RichTooltip tooltip, int module) {
        itemStackTooltip(tooltip, module);
    }

    private void itemStackTooltip(RichTooltip tooltip, int module) {
        ItemStack machineStack = viewMachine(module);
        if (machineStack != null) {
            MachineRecognition.Result result = MachineRecognition.validate(machineStack);
            if (result.ok()) {
                tooltip.addLine("§f" + result.machineName + " §f机器等级 " + result.tierName());
                if (result.tier < 0) tooltip.addLine("§f多方块：等级由打包机控制器的能源仓决定");
            } else {
                tooltip.addLine("§c" + result.reason());
            }
        }
        ItemStack patternStack = machine.getStackInSlot(machine.patternSlot(module));
        if (patternStack == null) {
            tooltip.addLine("§f样板槽为空");
            return;
        }
        RecipeMatch match = recipeMatch(module);
        if (match == null) {
            tooltip.addLine("§c样板无法解析");
            return;
        }
        switch (match.status) {
            case NO_MAP:
                tooltip.addLine("§c找不到配方池（机器或样板 NBT 未提供）");
                return;
            case NO_MATCH:
                tooltip.addLine("§c没有匹配到机器配方池里的配方");
                return;
            case MAP_MISMATCH:
                tooltip.addLine("§c样板配方池与机器不匹配（机器类型/等级不对？）");
                return;
            case TIER_TOO_HIGH:
                tooltip.addLine("§c配方电压超过机器等级（机器等级不够）");
                if (match.recipe != null) {
                    tooltip.addLine("§f配方需要 §e" + match.tierName() + " §f(§f" + match.recipe.mEUt + " EU/t§f)");
                }
                return;
            case OK:
                tooltip.addLine("§a配方：§f" + match.recipeName);
                tooltip.addLine(
                    "§f电压：§e" + match
                        .tierName() + " §f(§f" + match.recipe.mEUt + " EU/t§f)  耗时：§f" + match.recipe.mDuration + "t");
                if (match.recipe.mSpecialValue != 0) {
                    tooltip.addLine("§f特殊值：§f" + match.recipe.mSpecialValue);
                }
                ItemStack aux = machine.getStackInSlot(machine.auxSlot(module));
                if (aux != null) {
                    tooltip.addLine("§f辅助（不消耗）：§f" + aux.getDisplayName());
                } else {
                    tooltip.addLine("§f辅助槽为空（放模具/电路可精确匹配）");
                }
                int circuit = machine.moduleCircuit[module];
                tooltip.addLine("§f电路配置：§f" + (circuit <= 0 ? "自动" : String.valueOf(circuit)));
                if (!match.exactMatch) {
                    tooltip.addLine("§f（样板未含不消耗输入，按消耗物品匹配）");
                    if (match.candidateCount > 1) {
                        tooltip.addLine("§e候选配方 " + match.candidateCount + " 条，已取第一条（建议在样板里带上电路）");
                    }
                }
                break;
            default:
                break;
        }
    }

    /** 推送副本优先，回退本地库存（GUI 刚开的瞬间）。 */
    private ItemStack viewMachine(int m) {
        ItemStack p = pushedMachine[m];
        return p != null ? p : machine.getStackInSlot(machine.moduleSlot(m));
    }

    private ItemStack viewPattern(int m) {
        ItemStack p = pushedPattern[m];
        return p != null ? p : machine.getStackInSlot(machine.patternSlot(m));
    }

    private ItemStack viewAux(int m) {
        ItemStack p = pushedAux[m];
        return p != null ? p : machine.getStackInSlot(machine.auxSlot(m));
    }

    private PatternInfo patternInfo(int module) {
        ItemStack pattern = viewPattern(module);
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

    private void appendPowerTooltip(RichTooltip tooltip, int index) {
        tooltip.addLine("§e电力 / 超频 / 并行");
        String info = pushedPowerInfo[index];
        tooltip.addLine(info == null || info.isEmpty() ? "§f(待同步)" : info);
        if (isMulti(index)) {
            tooltip.addLine(
                "§f电压 ◀▶：0=自动 .. 上限 "
                    + gregtech.api.enums.GTValues.VN[Math.min(clientVoltCap, gregtech.api.enums.GTValues.VN.length - 1)]
                    + "（能源仓+1）");
            tooltip.addLine("§f并行 ◀▶：点=±1，Shift=±10，Ctrl=±100（1-" + clientParallelCap + "）");
        } else {
            tooltip.addLine("§f单方块：电压=机器等级、并行固定 1，不可调");
        }
        String sum = pushedSummary[0];
        if (sum != null && !sum.isEmpty()) tooltip.addLine(sum);
        appendMatchTooltip(tooltip, index);
    }

    /** 是否多方块主机（tier<0）；单方块电压/并行锁定。 */
    private boolean isMulti(int index) {
        ItemStack m = viewMachine(index);
        if (m == null) return false;
        MachineRecognition.Result r = MachineRecognition.validate(m);
        return r.ok() && r.tier < 0;
    }

    private String voltageValueText(int index) {
        if (!isMulti(index)) {
            ItemStack m = viewMachine(index);
            if (m == null) return "-";
            MachineRecognition.Result r = MachineRecognition.validate(m);
            return r.tier >= 0 ? "§e" + r.tierName() : "-";
        }
        int v = machine.moduleVoltage[index];
        return v == 0 ? "§b自动"
            : "§e" + gregtech.api.enums.GTValues.VN[Math.min(v, gregtech.api.enums.GTValues.VN.length - 1)];
    }

    private String parallelValueText(int index) {
        return isMulti(index) ? ("§e" + machine.moduleParallel[index]) : "§f1";
    }

    /** 第 3 行：独立的电压 / 并行 ◀▶ 控件 + 耗电超频信息。 */
    private void addPowerRow(ParentWidget<?> block, int index) {
        int y = SLOT_SIZE * 2;
        block.child(
            new TextWidget<>("§f电压").width(24)
                .height(SLOT_SIZE)
                .left(0)
                .top(y)
                .textAlign(Alignment.CenterLeft));
        block.child(
            stepButton(index, -1, true).left(24)
                .top(y));
        block.child(
            new TextWidget<>(IKey.dynamic(() -> voltageValueText(index))).width(34)
                .height(SLOT_SIZE)
                .left(36)
                .top(y)
                .textAlign(Alignment.Center));
        block.child(
            stepButton(index, 1, true).left(70)
                .top(y));
        block.child(
            new TextWidget<>("§f并行").width(24)
                .height(SLOT_SIZE)
                .left(88)
                .top(y)
                .textAlign(Alignment.CenterLeft));
        block.child(
            stepButton(index, -1, false).left(112)
                .top(y));
        block.child(
            new TextWidget<>(IKey.dynamic(() -> parallelValueText(index))).width(28)
                .height(SLOT_SIZE)
                .left(124)
                .top(y)
                .textAlign(Alignment.Center));
        block.child(
            stepButton(index, 1, false).left(152)
                .top(y));
        block.child(
            new TextWidget<>(IKey.dynamic(() -> pushedPowerInfo[index] == null ? "" : pushedPowerInfo[index]))
                .width(BOARD_WIDTH - 186 - 22)
                .height(SLOT_SIZE)
                .left(186)
                .top(y)
                .textAlign(Alignment.CenterLeft));
        // 池切换按钮：自动 → 候选池1 → 候选池2 …（样板无静态池/多模式机器用）
        ButtonWidget<?> poolBtn = new ButtonWidget<>().size(14, SLOT_SIZE)
            .left(170)
            .top(y)
            .onMouseTapped(b -> {
                cyclePool(index);
                return true;
            })
            .child(
                new TextWidget<>(IKey.dynamic(() -> poolLabel(index))).width(14)
                    .height(SLOT_SIZE)
                    .textAlign(Alignment.Center))
            .tooltipDynamic(tt -> poolTooltip(tt, index));
        poolButtons[index] = poolBtn;
        block.child(poolBtn);
        // 第 3 行最右：档位槽（线圈/管道方块，特殊多方块用；普通机器可空）
        block.child(
            new ItemSlot().size(SLOT_SIZE, SLOT_SIZE)
                .left(BOARD_WIDTH - SLOT_SIZE)
                .top(y)
                .slot(new ModularSlot(machine.inventoryHandler, machine.tierSlot(index)).slotGroup("gtlinepack_tiers"))
                .tooltipDynamic(
                    tt -> tt.addLine("§b档位槽")
                        .addLine(tierDesc(index))));
    }

    @SuppressWarnings("unchecked")
    private java.util.List<String> candidates(int index) {
        PatternInfo info = patternInfo(index);
        if (info == null) return java.util.Collections.emptyList();
        java.util.List<String> cur = poolOptions[index];
        ItemStack p = viewPattern(index);
        if (cur != null && cachedPatternStack[index] == p) return cur;
        ItemStack m = viewMachine(index);
        IMetaTileEntity mte = m == null ? null : MachineRecognition.resolve(m);
        com.gtlinepack.common.machine.SpecialMachine sm = com.gtlinepack.common.machine.SpecialMachine.of(mte);
        int tv = sm.readTierValue(machine.getStackInSlot(machine.tierSlot(index)));
        cur = RecipeMatch.poolCandidates(info, mte, auxList(index), sm, tv);
        poolOptions[index] = cur;
        return cur;
    }

    private java.util.List<ItemStack> auxList(int index) {
        java.util.List<ItemStack> l = new java.util.ArrayList<>(1);
        ItemStack a = viewAux(index);
        if (a != null) l.add(a);
        return l;
    }

    private void cyclePool(int index) {
        java.util.List<String> c = candidates(index);
        String cur = machine.modulePool[index];
        String next;
        if (c.isEmpty()) next = null;
        else if (cur == null) next = c.get(0);
        else {
            int i = c.indexOf(cur);
            next = (i < 0 || i + 1 >= c.size()) ? null : c.get(i + 1);
        }
        machine.modulePool[index] = next; // 本地立即生效，悬停提示即时刷新
        if (poolSync[index] != null) poolSync[index].setValue(next == null ? "" : next);
        poolOptions[index] = null;
        cachedMatch[index] = null;
        cachedPoolForMatch[index] = null;
    }

    private String poolLabel(int index) {
        String cur = machine.modulePool[index];
        if (cur == null || cur.isEmpty()) return "§f自";
        String tail = cur.substring(Math.max(0, cur.lastIndexOf('.') + 1));
        return "§b" + tail.substring(0, Math.min(2, tail.length()));
    }

    private void poolTooltip(com.cleanroommc.modularui.screen.RichTooltip tt, int index) {
        // 动态 IKey：每帧重读，保证悬停提示即时刷新（文本带缓存防卡顿）
        tt.addLine(com.cleanroommc.modularui.api.drawable.IKey.dynamic(() -> poolText(index)));
    }

    private String poolText(int index) {
        String cur = machine.modulePool[index];
        ItemStack pat = machine.getStackInSlot(machine.patternSlot(index));
        ItemStack mac = machine.getStackInSlot(machine.moduleSlot(index));
        String key = System.identityHashCode(
            pat) + ":" + machine.moduleCircuit[index] + ":" + cur + ":" + System.identityHashCode(mac);
        if (key.equals(poolTextKey[index])) return poolTextVal[index];
        StringBuilder sb = new StringBuilder("§b配方池切换（点击循环：自动→候选…）\n");
        sb.append(cur == null || cur.isEmpty() ? "§f当前: §b自动" : "§f当前: §b" + cur)
            .append('\n');
        java.util.List<String> c = candidates(index);
        if (c.isEmpty()) sb.append("§8候选: 无（静态池可用）");
        else for (String s : c) sb.append(s.equals(cur) ? "§a▶ " : "§7• ")
            .append(s)
            .append(poolProbe(index, s))
            .append('\n');
        poolTextKey[index] = key;
        poolTextVal[index] = sb.toString();
        return poolTextVal[index];
    }

    /** 单池试匹配：显示该池下当前样板的 EUt/时长（让池间差异可见）。 */
    private String poolProbe(int index, String pool) {
        try {
            PatternInfo info = patternInfo(index);
            if (info == null) return "";
            ItemStack m = viewMachine(index);
            IMetaTileEntity mte = m == null ? null : MachineRecognition.resolve(m);
            com.gtlinepack.common.machine.SpecialMachine sm = com.gtlinepack.common.machine.SpecialMachine.of(mte);
            int tv = sm.readTierValue(machine.getStackInSlot(machine.tierSlot(index)));
            RecipeMatch rm = RecipeMatch
                .match(info, mte, worldSafe(), machine.moduleCircuit[index], auxList(index), sm, tv, pool);
            if (rm == null || rm.status != RecipeMatch.Status.OK) return " §c(无匹配)";
            return " §b" + rm.recipe.mEUt + "EU/t " + rm.recipe.mDuration + "t";
        } catch (Throwable t) {
            return "";
        }
    }

    private String tierDesc(int index) {
        ItemStack m = viewMachine(index);
        if (m == null) return "§f先放机器";
        com.gtlinepack.common.machine.SpecialMachine sm = com.gtlinepack.common.machine.SpecialMachine
            .of(MachineRecognition.resolve(m));
        if (sm == com.gtlinepack.common.machine.SpecialMachine.NONE) return "§f普通机器无需档位\n§7(高炉/化工厂等放线圈或管道方块)";
        return sm.describe(machine.getStackInSlot(machine.tierSlot(index)));
    }

    private ButtonWidget<?> stepButton(int index, int delta, boolean voltage) {
        return new ButtonWidget<>().size(12, SLOT_SIZE)
            .onMouseTapped(b -> {
                if (!isMulti(index)) return true;
                if (voltage) {
                    int cap = Math.max(1, clientVoltCap);
                    int nv = machine.moduleVoltage[index] + delta;
                    if (nv < 0) nv = cap;
                    if (nv > cap) nv = 0;
                    voltageSync[index].setValue(nv);
                } else {
                    int step = Interactable.hasControlDown() ? 100 : (Interactable.hasShiftDown() ? 10 : 1);
                    int np = machine.moduleParallel[index] + delta * step;
                    if (np < 1) np = clientParallelCap;
                    if (np > clientParallelCap) np = 1;
                    parallelSync[index].setValue(np);
                }
                return true;
            })
            .child(
                new TextWidget<>(delta < 0 ? "§f◀" : "§f▶").width(12)
                    .height(SLOT_SIZE)
                    .textAlign(Alignment.Center));
    }

    private String tierText(int index) {
        ItemStack stack = viewMachine(index);
        if (stack == null) return "§f-";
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
        return SHOWN_PER_PAGE * (BLOCK_HEIGHT + BLOCK_GAP) + SLOT_SIZE + 100;
    }
}
