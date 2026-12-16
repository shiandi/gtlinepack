package com.gtlinepack.common.gui;

import java.util.List;

import net.minecraft.item.ItemStack;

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
import com.cleanroommc.modularui.widgets.PagedWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.LineModule;
import com.gtlinepack.common.machine.PatternInfo;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus;

import gregtech.api.enums.GTValues;
import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;

/**
 * 高级模块仓界面（8-01）：**一页 = 一台机器**（PagedWidget 翻页）。
 * 头部：机器槽 + 机器名 + 电压/并行（整台共享）；
 * 页内 4 条配方行（自上而下轮转）：[样板][辅助][电路][启停][状态][配方摘要]。
 */
public class LinePackAdvBusGui extends MTEHatchBaseGui<MTEHatchLinePackAdvBus> {

    private static final int S = 18;
    private static final int HEADER_H = 20;
    private static final int ROWS = MTEHatchLinePackAdvBus.PATTERNS_PER_MACHINE;
    private static final int PAGE_H = HEADER_H + 8 + ROWS * (S + 2);
    private static final int BOARD_WIDTH = 280;

    private int clientVoltCap = 14;
    private int clientHostedLocal;
    private final IntSyncValue[] enSync = new IntSyncValue[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final IntSyncValue[] voltSync = new IntSyncValue[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final IntSyncValue[] paraSync = new IntSyncValue[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final String[] pushedDiag = new String[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final String[] pushedPower = new String[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final int[] pushedRuntime = new int[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final StringSyncValue[] poolSync = new StringSyncValue[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final ButtonWidget<?>[] poolButtons = new ButtonWidget<?>[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final String[] poolTextKey = new String[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final String[] poolTextVal = new String[MTEHatchLinePackAdvBus.MAX_MODULES];
    @SuppressWarnings("unchecked")
    private final java.util.List<String>[] poolOptions = new java.util.List[MTEHatchLinePackAdvBus.MAX_MODULES];

    private final ItemStack[] cachedPatStack = new ItemStack[MTEHatchLinePackAdvBus.MAX_MODULES];
    private final PatternInfo[] cachedPatInfo = new PatternInfo[MTEHatchLinePackAdvBus.MAX_MODULES];

    private final CircuitSlotHandler circuitHandler;

    public LinePackAdvBusGui(MTEHatchLinePackAdvBus hatch) {
        super(hatch);
        this.circuitHandler = new CircuitSlotHandler(hatch);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        syncManager.registerSlotGroup("gtlp_adv_machines", 1);
        syncManager.registerSlotGroup("gtlp_adv_patterns", 1);
        syncManager.registerSlotGroup("gtlp_adv_aux", 1);
        syncManager.registerSlotGroup("gtlp_adv_tiers", 1);
        for (int i = 0; i < machine.moduleCount; i++) {
            final int line = i;
            IntSyncValue en = new IntSyncValue(() -> machine.moduleEnabled[line] ? 1 : 0, v -> {
                machine.moduleEnabled[line] = v != 0;
                markDirty();
            }).allowC2S();
            enSync[i] = en;
            syncManager.syncValue("gtlp_adv_en_" + i, en);

            IntSyncValue volt = new IntSyncValue(() -> machine.moduleVoltage[line], v -> {
                int base = machine.machineOf(line) * ROWS;
                for (int k = 0; k < ROWS && base + k < machine.moduleCount; k++) machine.moduleVoltage[base + k] = v;
                markDirty();
            }).allowC2S();
            voltSync[i] = volt;
            syncManager.syncValue("gtlp_adv_volt_" + i, volt);

            IntSyncValue para = new IntSyncValue(() -> machine.moduleParallel[line], v -> {
                int base = machine.machineOf(line) * ROWS;
                int mcap = Math.max(1, machine.clientParallelCap);
                for (int k = 0; k < ROWS && base + k < machine.moduleCount; k++)
                    machine.moduleParallel[base + k] = Math.min(mcap, Math.max(1, v));
                markDirty();
            }).allowC2S();
            paraSync[i] = para;
            syncManager.syncValue("gtlp_adv_para_" + i, para);

            StringSyncValue di = new StringSyncValue(
                () -> pushedDiag[line] == null ? "" : pushedDiag[line],
                v -> pushedDiag[line] = v,
                () -> machine.clientModuleDiag[line] == null ? "" : machine.clientModuleDiag[line],
                v -> {});
            syncManager.syncValue("gtlp_adv_diag_" + i, di);

            StringSyncValue pi = new StringSyncValue(
                () -> pushedPower[line] == null ? "" : pushedPower[line],
                v -> pushedPower[line] = v,
                () -> machine.clientPowerInfo[line] == null ? "" : machine.clientPowerInfo[line],
                v -> {});
            syncManager.syncValue("gtlp_adv_power_" + i, pi);

            StringSyncValue pool = new StringSyncValue(
                () -> machine.modulePool[line] == null ? "" : machine.modulePool[line],
                v -> {
                    machine.modulePool[line] = v == null || v.isEmpty() ? null : v;
                    markDirty();
                }).allowC2S();
            poolSync[line] = pool;
            syncManager.syncValue("gtlp_adv_pool_" + i, pool);

            IntSyncValue rt = new IntSyncValue(
                () -> pushedRuntime[line],
                v -> pushedRuntime[line] = v,
                () -> machine.clientRuntimeState[line],
                v -> {});
            syncManager.syncValue("gtlp_adv_rt_" + i, rt);
        }
        IntSyncValue cap = new IntSyncValue(
            () -> clientVoltCap,
            v -> clientVoltCap = v,
            () -> machine.clientVoltageCap,
            v -> {});
        syncManager.syncValue("gtlp_adv_voltcap", cap);
        IntSyncValue hosted = new IntSyncValue(
            () -> clientHostedLocal,
            v -> clientHostedLocal = v,
            () -> machine.clientHosted,
            v -> {});
        syncManager.syncValue("gtlp_adv_hosted", hosted);
    }

    private String tierDesc(int line) {
        ItemStack m = machine.getStackInSlot(machine.machineOf(line));
        if (m == null) return "§f先放机器";
        com.gtlinepack.common.machine.SpecialMachine sm = com.gtlinepack.common.machine.SpecialMachine
            .of(com.gtlinepack.common.machine.MachineRecognition.resolve(m));
        if (sm == com.gtlinepack.common.machine.SpecialMachine.NONE) return "§f普通机器无需档位\n§7(高炉/化工厂等放线圈/外壳/玻璃/场线圈方块)";
        return sm.describe(machine.getStackInSlot(machine.tierSlot(line)));
    }

    private java.util.List<String> candidates(int line) {
        ItemStack p = machine.getStackInSlot(machine.patternSlot(line));
        java.util.List<String> cur = poolOptions[line];
        if (cur != null && cachedPatStack[line] == p) return cur;
        PatternInfo info = p == null ? null : patInfo(line);
        if (info == null) return java.util.Collections.emptyList();
        ItemStack m = machine.getStackInSlot(machine.machineOf(line));
        gregtech.api.interfaces.metatileentity.IMetaTileEntity mte = m == null ? null
            : com.gtlinepack.common.machine.MachineRecognition.resolve(m);
        com.gtlinepack.common.machine.SpecialMachine sm = com.gtlinepack.common.machine.SpecialMachine.of(mte);
        int tv = sm.readTierValue(machine.getStackInSlot(machine.tierSlot(line)));
        java.util.List<net.minecraft.item.ItemStack> aux = new java.util.ArrayList<>(1);
        ItemStack a = machine.getStackInSlot(machine.auxSlot(line));
        if (a != null) aux.add(a);
        cur = com.gtlinepack.common.machine.RecipeMatch.poolCandidates(info, mte, aux, sm, tv);
        poolOptions[line] = cur;
        return cur;
    }

    private void cyclePool(int line) {
        java.util.List<String> c = candidates(line);
        String cur = machine.modulePool[line];
        String next;
        if (c.isEmpty()) next = null;
        else if (cur == null) next = c.get(0);
        else {
            int idx = c.indexOf(cur);
            next = (idx < 0 || idx + 1 >= c.size()) ? null : c.get(idx + 1);
        }
        machine.modulePool[line] = next; // 本地立即生效，悬停提示即时刷新
        if (poolSync[line] != null) poolSync[line].setValue(next == null ? "" : next);
        poolOptions[line] = null;
        if (poolButtons[line] != null) poolButtons[line].markTooltipDirty();
        poolTextKey[line] = null;
    }

    private String poolLabel(int line) {
        String cur = machine.modulePool[line];
        if (cur == null || cur.isEmpty()) return "§f自";
        String tail = cur.substring(Math.max(0, cur.lastIndexOf('.') + 1));
        return "§b" + tail.substring(0, Math.min(2, tail.length()));
    }

    private void poolTooltip(RichTooltip tt, int line) {
        tt.addLine(com.cleanroommc.modularui.api.drawable.IKey.dynamic(() -> poolText(line)));
    }

    private String poolText(int line) {
        String cur = machine.modulePool[line];
        ItemStack pat = machine.getStackInSlot(machine.patternSlot(line));
        ItemStack mac = machine.getStackInSlot(machine.machineOf(line));
        String key = System.identityHashCode(
            pat) + ":" + machine.moduleCircuit[line] + ":" + cur + ":" + System.identityHashCode(mac);
        if (key.equals(poolTextKey[line])) return poolTextVal[line];
        StringBuilder sb = new StringBuilder("§b配方池切换（点击循环：自动→候选…）\n");
        sb.append(cur == null || cur.isEmpty() ? "§f当前: §b自动" : "§f当前: §b" + cur)
            .append('\n');
        java.util.List<String> c = candidates(line);
        if (c.isEmpty()) sb.append("§8候选: 无（静态池可用）");
        else for (String s : c) sb.append(s.equals(cur) ? "§a▶ " : "§7• ")
            .append(s)
            .append(poolProbe(line, s))
            .append('\n');
        poolTextKey[line] = key;
        poolTextVal[line] = sb.toString();
        return poolTextVal[line];
    }

    /** 单池试匹配：显示该池下当前样板的 EUt/时长（让池间差异可见）。 */
    private String poolProbe(int line, String pool) {
        try {
            PatternInfo info = patInfo(line);
            if (info == null) return "";
            ItemStack m = machine.getStackInSlot(machine.machineOf(line));
            gregtech.api.interfaces.metatileentity.IMetaTileEntity mte = m == null ? null
                : com.gtlinepack.common.machine.MachineRecognition.resolve(m);
            com.gtlinepack.common.machine.SpecialMachine sm = com.gtlinepack.common.machine.SpecialMachine.of(mte);
            int tv = sm.readTierValue(machine.getStackInSlot(machine.tierSlot(line)));
            java.util.List<ItemStack> aux = new java.util.ArrayList<>(1);
            ItemStack a = machine.getStackInSlot(machine.auxSlot(line));
            if (a != null) aux.add(a);
            com.gtlinepack.common.machine.RecipeMatch rm = com.gtlinepack.common.machine.RecipeMatch
                .match(info, mte, safeWorld(), machine.moduleCircuit[line], aux, sm, tv, pool);
            if (rm == null || rm.status != com.gtlinepack.common.machine.RecipeMatch.Status.OK) return " §c(无匹配)";
            return " §b" + rm.recipe.mEUt + "EU/t " + rm.recipe.mDuration + "t";
        } catch (Throwable t) {
            return "";
        }
    }

    private net.minecraft.world.World safeWorld() {
        try {
            return machine.getBaseMetaTileEntity() == null ? null
                : machine.getBaseMetaTileEntity()
                    .getWorld();
        } catch (Throwable t) {
            return null;
        }
    }

    private void markDirty() {
        if (
            machine.getBaseMetaTileEntity() != null && !machine.getBaseMetaTileEntity()
                .isClientSide()
        ) machine.getBaseMetaTileEntity()
            .markDirty();
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);
        int machines = machine.machines();

        PagedWidget<?> pager = new PagedWidget<>();
        PagedWidget.Controller controller = new PagedWidget.Controller();
        pager.size(BOARD_WIDTH, PAGE_H)
            .controller(controller)
            .initialPage(Math.max(0, Math.min(machines - 1, machine.clientPage)))
            .onPageChange(page -> machine.clientPage = page);
        for (int p = 0; p < machines; p++) {
            pager.addPage(createMachinePage(p, syncManager));
        }

        ParentWidget<?> board = new ParentWidget<>().width(BOARD_WIDTH)
            .height(PAGE_H + 20)
            .left(0)
            .top(4);
        board.child(
            pager.left(0)
                .top(0));
        Flow pageRow = Flow.row()
            .coverChildrenHeight()
            .width(90)
            .left(BOARD_WIDTH - 92)
            .top(PAGE_H + 2);
        pageRow.child(
            new ButtonWidget<>().size(14, 14)
                .onMouseTapped(b -> {
                    controller.setPage(machine.clientPage - 1);
                    return true;
                })
                .child(new TextWidget<>("§f◀")));
        pageRow.child(
            new ButtonWidget<>().size(14, 14)
                .onMouseTapped(b -> {
                    controller.setPage(machine.clientPage + 1);
                    return true;
                })
                .child(new TextWidget<>("§f▶")));
        pageRow.child(
            new TextWidget<>(IKey.dynamic(() -> "§f" + (machine.clientPage + 1) + " §8/ §f" + machines + " 号机"))
                .marginLeft(4));
        board.child(pageRow);
        content.child(board);
        return content;
    }

    private ParentWidget<?> createMachinePage(int machineIdx, PanelSyncManager syncManager) {
        ParentWidget<?> page = new ParentWidget<>().size(BOARD_WIDTH, PAGE_H);
        final int firstLine = machineIdx * ROWS;

        // 头部：机器槽（4 行共用同一槽，取首行）+ 名称 + 电压/并行
        page.child(
            new ItemSlot().size(S, S)
                .left(0)
                .top(0)
                .slot(
                    new ModularSlot(machine.getInventoryHandler(), machine.moduleSlot(firstLine))
                        .slotGroup("gtlp_adv_machines"))
                .tooltipDynamic(tt -> appendDiagTooltip(tt, firstLine)));
        page.child(
            new TextWidget<>(IKey.dynamic(() -> machineText(machineIdx))).left(S + 3)
                .top(4)
                .width(74));
        // 档位槽（特殊多方块：结构档位方块）
        page.child(
            new ItemSlot().size(S, S)
                .left(80)
                .top(0)
                .slot(
                    new ModularSlot(machine.getInventoryHandler(), machine.tierSlot(firstLine))
                        .slotGroup("gtlp_adv_tiers"))
                .tooltipDynamic(
                    tt -> tt.addLine("§b档位槽")
                        .addLine(tierDesc(firstLine))));
        buildStepper(page, firstLine);

        for (int k = 0; k < ROWS; k++) {
            final int line = firstLine + k;
            if (line >= machine.moduleCount) break;
            int y = HEADER_H + 4 + k * (S + 2);
            page.child(
                new TextWidget<>("§f" + (k + 1)).size(10, S)
                    .left(2)
                    .top(y)
                    .textAlign(Alignment.Center));
            page.child(
                new ItemSlot().size(S, S)
                    .left(14)
                    .top(y)
                    .slot(
                        new ModularSlot(machine.getInventoryHandler(), machine.patternSlot(line))
                            .slotGroup("gtlp_adv_patterns"))
                    .tooltipDynamic(tt -> appendDiagTooltip(tt, line)));
            page.child(
                new ItemSlot().size(S, S)
                    .left(34)
                    .top(y)
                    .slot(
                        new ModularSlot(machine.getInventoryHandler(), machine.auxSlot(line)).slotGroup("gtlp_adv_aux"))
                    .tooltipDynamic(tt -> tt.addLine("§f辅助槽：不消耗输入（模具/催化）参与精确匹配")));
            page.child(
                new CircuitSelectorWidget(machine, line, circuitHandler, syncManager).left(54)
                    .top(y));
            page.child(
                new ButtonWidget<>().size(14, 14)
                    .left(74)
                    .top(y + 2)
                    .onMouseTapped(b -> {
                        if (enSync[line] != null)
                            enSync[line].setValue(machine.moduleEnabled[line] ? 0 : 1, true, true);
                        return true;
                    })
                    .overlay(IKey.dynamic(() -> machine.moduleEnabled[line] ? "§a开" : "§c关"))
                    .tooltipDynamic(tt -> tt.addLine("§f启用/停用该配方")));
            page.child(
                new TextWidget<>(IKey.dynamic(() -> statusText(line))).size(30, S)
                    .left(90)
                    .top(y + 1)
                    .textAlign(Alignment.CenterLeft)
                    .tooltipDynamic(tt -> appendDiagTooltip(tt, line)));
            ButtonWidget<?> poolBtn = new ButtonWidget<>().size(12, S)
                .left(124)
                .top(y)
                .onMouseTapped(b -> {
                    cyclePool(line);
                    return true;
                })
                .child(
                    new TextWidget<>(IKey.dynamic(() -> poolLabel(line))).width(12)
                        .height(S)
                        .textAlign(Alignment.Center))
                .tooltipDynamic(tt -> poolTooltip(tt, line));
            poolButtons[line] = poolBtn;
            page.child(poolBtn);
            page.child(
                new TextWidget<>(IKey.dynamic(() -> recipeText(line))).size(BOARD_WIDTH - 140, S)
                    .left(140)
                    .top(y + 1)
                    .textAlign(Alignment.CenterLeft)
                    .tooltipDynamic(tt -> appendDiagTooltip(tt, line)));
        }
        return page;
    }

    private void buildStepper(ParentWidget<?> page, int firstLine) {
        page.child(
            new TextWidget<>(IKey.dynamic(() -> voltText(firstLine))).size(44, 10)
                .left(112)
                .top(1));
        page.child(
            new ButtonWidget<>().size(10, 10)
                .left(157)
                .top(1)
                .onMouseTapped(b -> {
                    adjust(firstLine, 1);
                    return true;
                })
                .overlay(IKey.str("+")));
        page.child(
            new ButtonWidget<>().size(10, 10)
                .left(168)
                .top(1)
                .onMouseTapped(b -> {
                    adjust(firstLine, -1);
                    return true;
                })
                .overlay(IKey.str("-")));
        page.child(
            new TextWidget<>(IKey.dynamic(() -> paraText(firstLine))).size(44, 10)
                .left(112)
                .top(10));
        page.child(
            new ButtonWidget<>().size(10, 10)
                .left(157)
                .top(10)
                .onMouseTapped(b -> {
                    adjustP(firstLine, 1);
                    return true;
                })
                .tooltipDynamic(t -> t.addLine("§f并行：点=±1，Shift=±10，Ctrl=±100（1-" + machine.clientParallelCap + "）"))
                .overlay(IKey.str("+")));
        page.child(
            new ButtonWidget<>().size(10, 10)
                .left(168)
                .top(10)
                .onMouseTapped(b -> {
                    adjustP(firstLine, -1);
                    return true;
                })
                .tooltipDynamic(t -> t.addLine("§f并行：点=±1，Shift=±10，Ctrl=±100（1-" + machine.clientParallelCap + "）"))
                .overlay(IKey.str("-")));
        page.child(
            new TextWidget<>(IKey.dynamic(() -> pushedPower[firstLine] == null ? "" : "§b" + pushedPower[firstLine]))
                .size(118, 10)
                .left(184)
                .top(5));
    }

    private void adjust(int firstLine, int d) {
        int v = Math.max(0, Math.min(clientVoltCap, machine.moduleVoltage[firstLine] + d));
        for (int k = 0; k < ROWS && firstLine + k < machine.moduleCount; k++) machine.moduleVoltage[firstLine + k] = v;
        voltSync[firstLine].setValue(v); // 同步数组按行索引，firstLine即该机首行 // C2S：服务端写入整机电压，否则停留自动
        markDirty();
    }

    private void adjustP(int firstLine, int d) {
        int mcap = Math.max(1, machine.clientParallelCap);
        int step = Interactable.hasControlDown() ? 100 : (Interactable.hasShiftDown() ? 10 : 1);
        int v = Math.max(1, Math.min(mcap, machine.moduleParallel[firstLine] + d * step));
        for (int k = 0; k < ROWS && firstLine + k < machine.moduleCount; k++) machine.moduleParallel[firstLine + k] = v;
        paraSync[firstLine].setValue(v); // C2S：服务端写入整机并行
        markDirty();
    }

    private String voltText(int line) {
        int v = machine.moduleVoltage[line];
        return v <= 0 ? "§f电压:自动" : "§f电压:" + GTValues.VN[Math.min(v, GTValues.VN.length - 1)];
    }

    private String paraText(int line) {
        return "§f并行:" + machine.moduleParallel[line];
    }

    private String machineText(int machineIdx) {
        ItemStack m = machine.getStackInSlot(machineIdx);
        if (m == null) return "§f(空机器)";
        return "§e" + clamp(m.getDisplayName(), 10);
    }

    private PatternInfo patInfo(int line) {
        ItemStack p = machine.getStackInSlot(machine.patternSlot(line));
        if (p != cachedPatStack[line]) {
            cachedPatStack[line] = p;
            cachedPatInfo[line] = p == null ? null : safeDecode(p);
        }
        return cachedPatInfo[line];
    }

    private PatternInfo safeDecode(ItemStack p) {
        try {
            return PatternInfo.decode(
                p,
                machine.getBaseMetaTileEntity() == null ? null
                    : machine.getBaseMetaTileEntity()
                        .getWorld());
        } catch (Throwable t) {
            return null;
        }
    }

    private String recipeText(int line) {
        if (!machine.moduleEnabled[line]) return "§c已停用";
        PatternInfo info = patInfo(line);
        if (info == null) return "§f放样板/无法解析";
        return "§f" + clamp(inOutSummary(info), 20);
    }

    private String inOutSummary(PatternInfo info) {
        StringBuilder sb = new StringBuilder();
        List<ItemStack> ii = info.itemInputs;
        List<net.minecraftforge.fluids.FluidStack> fi = info.fluidInputs;
        if (!ii.isEmpty()) sb.append("物")
            .append(ii.size());
        if (!fi.isEmpty()) {
            if (sb.length() > 0) sb.append('+');
            sb.append("液")
                .append(fi.size());
        }
        sb.append("→");
        if (!info.itemOutputs.isEmpty()) sb.append("物")
            .append(info.itemOutputs.size());
        if (!info.fluidOutputs.isEmpty()) {
            if (!info.itemOutputs.isEmpty()) sb.append('+');
            sb.append("液")
                .append(info.fluidOutputs.size());
        }
        return sb.toString();
    }

    private String statusText(int line) {
        if (clientHostedLocal == 0) return "§e未成型";
        int code = pushedRuntime[line];
        if (code <= 0) {
            if (machine.getStackInSlot(machine.machineOf(line)) == null) return "§8-";
            if (machine.getStackInSlot(machine.patternSlot(line)) == null) return "§f-";
            return "§e未成型";
        }
        LineModule.State[] all = LineModule.State.values();
        LineModule.State st = all[Math.min(code / 100, all.length - 1)];
        int pct = code % 100;
        switch (st) {
            case RUNNING:
                return "§a" + pct + "%";
            case STARVED:
                return "§c缺料";
            case NO_POWER:
                return "§6缺电";
            case NO_OUTPUT:
                return "§6缺输出";
            case OVERLOAD:
                return "§6过载";
            case IDLE:
                return "§f等料";
            case DISABLED:
                return "§f停";
            case MISMATCH:
                return "§c✗";
            case NO_RECIPE:
                return "§f-";
            default:
                return "§8-";
        }
    }

    private void appendDiagTooltip(RichTooltip tooltip, int line) {
        String diag = pushedDiag[line];
        if (diag == null || diag.isEmpty()) {
            tooltip.addLine("§e主机结构成型后才有诊断数据");
            tooltip.addLine("§7(单独摆放本仓时只显示样板解码)");
            return;
        }
        for (String l : diag.split("\n")) tooltip.addLine(l);
        String pw = pushedPower[line];
        if (pw != null && !pw.isEmpty()) tooltip.addLine("§b" + pw);
    }

    private static String clamp(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }

    @Override
    protected boolean supportsBottomLeftCornerFlow() {
        return false;
    }

    @Override
    protected boolean supportsBottomRightCornerFlow() {
        return false;
    }

    /** 面板随内容加宽（BOARD_WIDTH=280）。 */
    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + (BOARD_WIDTH - 176) + 24;
    }

    /** 面板高度：页区 + 翻页行 + 边距 + 玩家物品栏余量（与标准仓同款尾项）。 */
    @Override
    protected int getBasePanelHeight() {
        return PAGE_H + 24 + 18 + 100;
    }
}
