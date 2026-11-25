package com.gtlinepack.common.gui;

import java.util.List;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.UpOrDown;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ItemDisplayWidget;
import com.cleanroommc.modularui.widgets.layout.Grid;

import gregtech.api.modularui2.GTGuiTextures;
import gregtech.api.modularui2.GTGuis;
import gregtech.api.util.GTUtility;
import gregtech.common.items.ItemIntegratedCircuit;

/**
 * 仿 GT 原生"幽灵电路槽"的每模块电路选择器：
 * <ul>
 * <li>显示电路板材质 + 当前配置号的电路图标；</li>
 * <li>滚轮：+1 / -1（Shift 时 ±8）；</li>
 * <li>左键 +1、右键 -1；Shift+右键清除；</li>
 * <li>Shift+左键：打开 0–24 选择面板。</li>
 * </ul>
 */
public class CircuitSelectorWidget extends ItemDisplayWidget implements Interactable {

    private static final int MAX = ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER;

    private final int module;
    private final IntSyncValue sync;
    private final PanelSyncManager syncManager;
    private IPanelHandler panelHandler;

    public CircuitSelectorWidget(int module, IntSyncValue sync, PanelSyncManager syncManager) {
        this.module = module;
        this.sync = sync;
        this.syncManager = syncManager;

        size(18, 18).displayAmount(false)
            .background(GTGuiTextures.OVERLAY_SLOT_INT_CIRCUIT)
            .item(new NullableItemValue(() -> {
                int v = 0;
                try {
                    Integer val = sync.getValue();
                    if (val != null) v = val;
                } catch (Throwable ignored) {}
                return circuitStack(v);
            }))
            .tooltipDynamic(tooltip -> {
                int config = 0;
                try {
                    Integer val = sync.getValue();
                    if (val != null) config = val;
                } catch (Throwable ignored) {}
                tooltip.addLine("§e电路配置：§f" + (config <= 0 ? "无（自动）" : String.valueOf(config)));
                tooltip.addLine("§7滚轮 / 左键 +1、右键 -1");
                tooltip.addLine("§7Shift+左键：打开选择面板");
                tooltip.addLine("§7Shift+右键：清除");
            });

        // 必须在面板构建阶段注册子面板（点击时再注册会抛
        // "Synced panels must be registered during panel building"）
        this.panelHandler = buildSelectorPanel();
    }

    private int safeValue() {
        try {
            Integer v = sync.getValue();
            return v == null ? 0 : v;
        } catch (Throwable t) {
            return 0;
        }
    }

    private ItemStack circuitStack(int config) {
        if (config <= 0) return null;
        try {
            List<ItemStack> circuits = GTUtility.getAllIntegratedCircuits();
            if (circuits == null || circuits.isEmpty()) return null;
            int index = Math.min(circuits.size() - 1, config - 1);
            return circuits.get(index)
                .copy();
        } catch (Throwable t) {
            return null;
        }
    }

    private void setConfig(int value) {
        int next = value;
        if (next < 0) next = 0;
        if (next > MAX) next = MAX;
        sync.setValue(next);
    }

    @Override
    public boolean onMouseScroll(UpOrDown scrollDirection, int amount) {
        int step = Interactable.hasShiftDown() ? 8 : 1;
        int delta = scrollDirection == UpOrDown.UP ? step : -step;
        setConfig(safeValue() + delta);
        return true;
    }

    @Override
    public Result onMousePressed(int mouseButton) {
        if (mouseButton == 0 && Interactable.hasShiftDown()) {
            openSelectorPanel();
            return Result.SUCCESS;
        }
        if (mouseButton == 1 && Interactable.hasShiftDown()) {
            setConfig(0);
            return Result.SUCCESS;
        }
        if (mouseButton == 0) {
            int cur = safeValue();
            setConfig(cur >= MAX ? 0 : cur + 1);
        } else if (mouseButton == 1) {
            int cur = safeValue();
            setConfig(cur <= 0 ? MAX : cur - 1);
        }
        return Result.SUCCESS;
    }

    private IPanelHandler buildSelectorPanel() {
        return syncManager.syncedPanel("gtlp_circuit_" + module, true, (mainPanel, player) -> {
            ModularPanel panel = GTGuis.createPopUpPanel("gtlp_circuit_sel_" + module)
                .size(150, 130);
            Grid grid = new Grid().coverChildren()
                .minElementMargin(1);
            for (int config = 0; config <= MAX; config++) {
                final int value = config;
                if (config == 0) {
                    grid.nextRow()
                        .child(createButton(panel, "§7清", value, 40));
                    continue;
                }
                if ((config - 1) % 5 == 0) grid.nextRow();
                grid.child(createButton(panel, String.valueOf(config), value, 24));
            }
            panel.child(grid.center());
            return panel;
        });
    }

    private void openSelectorPanel() {
        try {
            if (panelHandler == null) {
                panelHandler = buildSelectorPanel();
            }
            panelHandler.openPanel();
        } catch (Throwable t) {
            com.gtlinepack.GTLinePack.LOG.error("[GTLinePack] 打开电路选择面板失败，回退为 +1", t);
            int cur = safeValue();
            setConfig(cur >= MAX ? 0 : cur + 1);
        }
    }

    private ButtonWidget<?> createButton(ModularPanel panel, String label, int value, int width) {
        return new ButtonWidget<>().size(width, 18)
            .onMouseTapped(button -> {
                setConfig(value);
                panel.closeIfOpen();
                return true;
            })
            .child(
                new com.cleanroommc.modularui.widgets.TextWidget<>(
                    IKey.dynamic(() -> safeValue() == value ? "§e" + label : "§7" + label)).width(width)
                        .height(18)
                        .textAlign(Alignment.Center));
    }
}
