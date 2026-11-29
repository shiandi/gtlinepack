package com.gtlinepack.common.gui;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.gtlinepack.common.machine.MTELinePackUnit;

import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

/**
 * 主机（产线装箱控制器）界面：在 GT 原生多方块终端（可滚动）里追加整机电力面板——
 * 总输入上限 / 当前总消耗 / 每个模块仓的最大与当前耗电。
 * 数据由控制器服务端推送（StringSyncValue）。
 */
public class MTELinePackUnitGui extends MTEMultiBlockBaseGui<MTELinePackUnit> {

    private static final int MAX_LINES = 20;

    private final String[] pushedSummary = new String[1];
    private final String[] summaryLines = new String[MAX_LINES];

    public MTELinePackUnitGui(MTELinePackUnit machine) {
        super(machine);
        for (int i = 0; i < MAX_LINES; i++) summaryLines[i] = "";
    }

    /** 整机面板放大一倍：终端区 190×174 → 380×348，电力汇总一行一条不挤。 */
    @Override
    protected int getTerminalRowWidth() {
        return 380;
    }

    @Override
    protected int getTerminalRowHeight() {
        return multiblock.doesBindPlayerInventory() ? 188 : 348;
    }

    /** 背景面板与终端区同步放大（否则内容超出色块呈黑框）。 */
    @Override
    protected int getBasePanelWidth() {
        return 388;
    }

    @Override
    protected int getBasePanelHeight() {
        // 终端行 + 间隔行 + 物品栏行(76) + 边距(11)，保证物品栏贴在面板底部
        return getTerminalRowHeight() + getTextBoxToInventoryGap() + 76 + 11;
    }

    /** 玩家物品栏在加宽后的面板里水平居中（基类默认贴左）。 */
    @Override
    protected com.cleanroommc.modularui.api.widget.IWidget createInventoryRow(ModularPanel panel,
        PanelSyncManager syncManager) {
        return com.cleanroommc.modularui.widgets.layout.Flow.row()
            .fullWidth()
            .height(76)
            .childIf(
                multiblock.doesBindPlayerInventory(),
                () -> com.cleanroommc.modularui.widgets.SlotGroupWidget.playerInventory(false)
                    .marginLeft((getBasePanelWidth() - 162) / 2))
            .child(createButtonColumn(panel, syncManager));
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        StringSyncValue ps = new StringSyncValue(() -> pushedSummary[0] == null ? "" : pushedSummary[0], v -> {
            pushedSummary[0] = v;
            String[] parts = (v == null ? "" : v).split("\n");
            for (int i = 0; i < MAX_LINES; i++) {
                summaryLines[i] = i < parts.length ? parts[i] : "";
            }
        }, () -> multiblock.powerSummaryText == null ? "" : multiblock.powerSummaryText, v -> {});
        syncManager.syncValue("gtlp_ctrl_power", ps);
    }

    @Override
    protected ListWidget<IWidget, ?> createTerminalTextWidget(PanelSyncManager syncManager, ModularPanel parent) {
        // 追加到 GT 原生终端（ListWidget 原生滚动），不另建面板、不改面板高度
        ListWidget<IWidget, ?> terminal = super.createTerminalTextWidget(syncManager, parent);
        for (int i = 0; i < MAX_LINES; i++) {
            final int idx = i;
            terminal.child(
                new TextWidget<>(IKey.dynamic(() -> summaryLines[idx])).fullWidth()
                    .marginBottom(2));
        }
        return terminal;
    }
}
