package com.gtlinepack.common.gui;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.gtlinepack.common.machine.MTELinePackUnit;

import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

/**
 * 主机（产线装箱控制器）界面：在 GT 多方块标准界面基础上追加整机电力汇总
 * （电压档 / 最大电流与 EU/t / 当前电流与 EU/t），数据由控制器服务端推送。
 */
public class MTELinePackUnitGui extends MTEMultiBlockBaseGui<MTELinePackUnit> {

    private final String[] pushedSummary = new String[1];

    public MTELinePackUnitGui(MTELinePackUnit machine) {
        super(machine);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        StringSyncValue ps = new StringSyncValue(
            () -> pushedSummary[0] == null ? "" : pushedSummary[0],
            v -> pushedSummary[0] = v,
            () -> multiblock.powerSummaryText == null ? "" : multiblock.powerSummaryText,
            v -> {});
        syncManager.syncValue("gtlp_ctrl_power", ps);
    }

    @Override
    public Flow createMainColumn(ModularPanel panel, PanelSyncManager syncManager) {
        Flow col = super.createMainColumn(panel, syncManager);
        col.child(
            new TextWidget<>(IKey.dynamic(() -> pushedSummary[0] == null ? "" : pushedSummary[0]))
                .width(getBasePanelWidth())
                .height(52)
                .textAlign(Alignment.CenterLeft));
        return col;
    }
}
