package com.gtlinepack.common.gui;

import java.io.IOException;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.network.NetworkUtils;
import com.cleanroommc.modularui.utils.MouseData;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.ItemSlotSH;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.PhantomItemSlotSH;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.util.GTUtility;
import gregtech.common.items.ItemIntegratedCircuit;
import gregtech.common.modularui2.factory.SelectItemGuiBuilder;

/**
 * 每模块电路幽灵槽的同步处理器（仿 GT {@code GhostCircuitSyncHandler}）。
 * <p>
 * 交互全部走服务端：左键 +1 / 右键 -1 / Shift+右键清除 / 滚轮 ±1（Shift ±8）/ 拖入配置好的电路直接设置。
 * 变更后把电路物品同步回客户端显示。
 */
public class CircuitSlotSH extends PhantomItemSlotSH {

    /** 选择面板按钮用：客户端把目标配置号发给服务端。 */
    public static final int SYNC_SET_CONFIG = 110;

    private static final int MAX = ItemIntegratedCircuit.MAX_CIRCUIT_NUMBER;

    private final MTEHatchLinePackBus bus;
    private final int module;
    /** 选择面板用：索引 0 == 配置 1，DESELECTED == 无（GT 原生口径）。 */
    private final IntSyncValue indexSync;

    public CircuitSlotSH(ModularSlot slot, MTEHatchLinePackBus bus, int module) {
        super(slot);
        this.bus = bus;
        this.module = module;
        this.indexSync = new IntSyncValue(() -> {
            int c = bus.moduleCircuit[module];
            return c > 0 ? c - 1 : SelectItemGuiBuilder.DESELECTED;
        }, index -> {
            try {
                if (
                    bus.getBaseMetaTileEntity() != null && !bus.getBaseMetaTileEntity()
                        .isClientSide()
                ) {
                    setCircuitConfig(index == SelectItemGuiBuilder.DESELECTED ? 0 : index + 1);
                }
            } catch (Throwable ignored) {}
        });
    }

    public IntSyncValue getIndexSync() {
        return indexSync;
    }

    /** 必须在面板构建阶段调用（同 GT GhostCircuitSyncHandler）。 */
    public void registerIndexSync(PanelSyncManager syncManager, String key) {
        syncManager.syncValue(key, 0, indexSync);
    }

    @Override
    public void readOnServer(int id, PacketBuffer buf) throws IOException {
        if (id == SYNC_SET_CONFIG) {
            setCircuitConfig(buf.readShort());
            return;
        }
        super.readOnServer(id, buf);
    }

    /** 客户端调用：把选择面板选中的配置号发给服务端。 */
    public void setConfigFromClient(int config) {
        syncToServer(SYNC_SET_CONFIG, buf -> buf.writeShort(config));
    }

    @Override
    protected void phantomClick(MouseData mouseData, ItemStack cursorStack) {
        if (cursorStack != null && cursorStack.getItem() instanceof ItemIntegratedCircuit) {
            setCircuitConfig(cursorStack.getItemDamage());
            return;
        }
        if (mouseData.mouseButton == 0) {
            setCircuitConfig(wrap(config() + 1));
        } else if (mouseData.mouseButton == 1) {
            setCircuitConfig(mouseData.shift ? 0 : wrap(config() - 1));
        }
    }

    @Override
    protected void phantomScroll(MouseData mouseData) {
        int step = mouseData.shift ? 8 : 1;
        setCircuitConfig(wrap(config() + mouseData.mouseButton * step));
    }

    private int config() {
        return bus.moduleCircuit[module];
    }

    private static int wrap(int value) {
        if (value > MAX) return 0;
        if (value < 0) return MAX;
        return value;
    }

    private void setCircuitConfig(int config) {
        if (config < 0) config = 0;
        if (config > MAX) config = MAX;
        if (bus.moduleCircuit[module] == config) return;
        bus.moduleCircuit[module] = config;
        try {
            if (
                bus.getBaseMetaTileEntity() != null && !bus.getBaseMetaTileEntity()
                    .isClientSide()
            ) {
                bus.getBaseMetaTileEntity()
                    .markInventoryBeenModified();
            }
        } catch (Throwable ignored) {}

        ItemStack stack = config > 0 ? GTUtility.getIntegratedCircuit(config) : null;
        if (stack != null) stack.stackSize = 1;
        final ItemStack toSync = stack;
        syncToClient(ItemSlotSH.SYNC_ITEM, buf -> {
            buf.writeBoolean(false); // onlyAmountChanged
            NetworkUtils.writeItemStack(buf, toSync);
            buf.writeBoolean(false); // init
            buf.writeBoolean(false); // force sync
        });
    }
}
