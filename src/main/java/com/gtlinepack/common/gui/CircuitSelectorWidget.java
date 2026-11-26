package com.gtlinepack.common.gui;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DrawableStack;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.PhantomItemSlot;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.modularui2.GTGuiTextures;
import gregtech.api.modularui2.GTGuis;
import gregtech.common.items.ItemIntegratedCircuit;
import gregtech.common.modularui2.factory.SelectItemGuiBuilder;

/**
 * 每模块电路选择器：完全走 GT 原生幽灵电路槽管线（PhantomItemSlot + 服务端权威同步）。
 * <ul>
 * <li>显示：电路槽底纹 + 当前配置号的集成电路物品图标；</li>
 * <li>左键 +1 / 右键 -1（0..24 循环，0=无）；</li>
 * <li>滚轮 ±1，Shift+滚轮 ±8；</li>
 * <li>Shift+右键：清除；Shift+左键：打开 0–24 选择面板；</li>
 * <li>把配置好的集成电路拖到格上：直接设为该配置号。</li>
 * </ul>
 */
public class CircuitSelectorWidget extends PhantomItemSlot {

    private static final int MAX = ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER;
    private static final String PANEL_ID_PREFIX = "gtlp_circuit_sel_";

    private final MTEHatchLinePackBus bus;
    private final int module;
    private final CircuitSlotSH circuitSH;
    private final IPanelHandler selectorPanel;

    public CircuitSelectorWidget(MTEHatchLinePackBus bus, int module, CircuitSlotHandler handler,
        PanelSyncManager syncManager) {
        this.bus = bus;
        this.module = module;
        this.circuitSH = new CircuitSlotSH(new ModularSlot(handler, module), bus, module);
        syncHandler(this.circuitSH);
        // 索引同步必须在面板构建阶段注册（同 GT GhostCircuitSlotWidget.slot()）
        this.circuitSH.registerIndexSync(syncManager, "gtlp_circuit_index_" + module);
        // 子面板必须在面板构建阶段注册（点击时注册会抛 IllegalStateException 崩溃）
        this.selectorPanel = buildSelectorPanel(syncManager);
        tooltipDynamic(this::fillTooltip);
    }

    @Override
    public IDrawable getCurrentBackground(WidgetThemeEntry<?> widgetTheme) {
        IDrawable background = super.getCurrentBackground(widgetTheme);
        return new DrawableStack(background, GTGuiTextures.OVERLAY_SLOT_INT_CIRCUIT);
    }

    @Override
    public @NotNull Result onMousePressed(int mouseButton) {
        if (mouseButton == 0 && Interactable.hasShiftDown()) {
            try {
                selectorPanel.openPanel();
            } catch (Throwable t) {
                com.gtlinepack.GTLinePack.LOG.error("[GTLinePack] 打开电路选择面板失败", t);
            }
            return Result.SUCCESS;
        }
        return super.onMousePressed(mouseButton);
    }

    private void fillTooltip(RichTooltip tooltip) {
        int config = bus.moduleCircuit[module];
        tooltip.clearText();
        tooltip.addLine("§e电路配置：§f" + (config <= 0 ? "无（自动）" : String.valueOf(config)));
        tooltip.addLine("§7左键 +1 / 右键 -1 / 滚轮调节（Shift ×8）");
        tooltip.addLine("§7Shift+左键：选择面板；Shift+右键：清除");
        tooltip.addLine("§7用于区分同池仅电路号不同的配方");
    }

    private IPanelHandler buildSelectorPanel(PanelSyncManager syncManager) {
        return syncManager.syncedPanel(PANEL_ID_PREFIX + module, true, (mainPanel, player) -> {
            ModularPanel panel = GTGuis.createPopUpPanel(PANEL_ID_PREFIX + module);
            // 与 GT 原生电路选择面板同款：物品网格 + 头部当前项 + 自动布局（不自造，避免出框/错位）
            return new SelectItemGuiBuilder(panel, gregtech.api.util.GTUtility.getAllIntegratedCircuits())
                .setHeaderItem(bus.getStackForm(1))
                .setTitle(IKey.lang("GT5U.machines.select_circuit"))
                .setSelectedSyncHandler(circuitSH.getIndexSync())
                .setOnSelectedClientAction((selected, mouseData) -> {
                    circuitSH.setConfigFromClient(selected == SelectItemGuiBuilder.DESELECTED ? 0 : selected + 1);
                    if (mouseData.shift) {
                        panel.closeIfOpen();
                    }
                })
                .setCurrentItemSlotOverlay(GTGuiTextures.OVERLAY_SLOT_INT_CIRCUIT)
                .setAllowDeselected(true)
                .build();
        });
    }

}
