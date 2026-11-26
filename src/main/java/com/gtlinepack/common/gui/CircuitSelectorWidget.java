package com.gtlinepack.common.gui;

import net.minecraft.item.ItemStack;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.DrawableStack;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Grid;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.PhantomItemSlot;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.modularui2.GTGuiTextures;
import gregtech.api.modularui2.GTGuis;
import gregtech.common.items.ItemIntegratedCircuit;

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
            panel.size(176, 130);
            Grid grid = new Grid().coverChildren()
                .minElementMargin(1);
            grid.nextRow()
                .child(configButton(panel, "§7清除", 0, 40));
            for (int config = 1; config <= MAX; config++) {
                if ((config - 1) % 6 == 0) grid.nextRow();
                grid.child(configButton(panel, String.valueOf(config), config, 26));
            }
            panel.child(grid.center());
            return panel;
        });
    }

    private ButtonWidget<?> configButton(ModularPanel panel, String label, int config, int width) {
        return new ButtonWidget<>().size(width, 18)
            .onMouseTapped(button -> {
                circuitSH.setConfigFromClient(config);
                panel.closeIfOpen();
                return true;
            })
            .child(
                new TextWidget<>(IKey.dynamic(() -> bus.moduleCircuit[module] == config ? "§e" + label : "§7" + label))
                    .width(width)
                    .height(18)
                    .textAlign(Alignment.Center));
    }

    /** 供外部读取当前配置（防御式）。 */
    public int currentConfig() {
        try {
            ItemStack stack = circuitSH.getSlot()
                .getStack();
            return stack == null ? 0 : stack.getItemDamage();
        } catch (Throwable t) {
            return bus.moduleCircuit[module];
        }
    }
}
