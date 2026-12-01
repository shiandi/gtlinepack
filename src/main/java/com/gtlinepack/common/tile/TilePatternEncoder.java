package com.gtlinepack.common.tile;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;

import com.cleanroommc.modularui.api.IGuiHolder;
import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.utils.item.ItemStackHandler;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.cleanroommc.modularui.widgets.slot.PhantomItemSlot;
import com.gtlinepack.common.item.ItemRecipeCard;
import com.gtlinepack.common.machine.PatternInfo;

import appeng.api.AEApi;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.storage.data.IAEItemStack;

/**
 * 样板编码台（独立非GT方块，LV）：复制 AE2 样板终端逻辑——
 * 空白载体槽 + 输入/输出幽灵槽（可NEI拖拽）+ 编码按钮。
 * 放空白配方卡→输出编码卡；放AE2空白样板→输出AE2编码样板。不依赖GT机器父类。
 */
public class TilePatternEncoder extends TileEntity implements IGuiHolder<PosGuiData> {

    /** 客户端当前打开的编码台（NEI 点击转移用）。 */
    public static TilePatternEncoder clientActive;
    private static boolean neiRegistered;

    public final ItemStackHandler carrier = new ItemStackHandler(1);
    public final ItemStackHandler in = new ItemStackHandler(72);
    public final ItemStackHandler out = new ItemStackHandler(24);

    @Override
    public ModularPanel buildUI(PosGuiData data, PanelSyncManager sync, UISettings settings) {
        if (worldObj != null && worldObj.isRemote) {
            clientActive = this;
            if (!neiRegistered) {
                neiRegistered = true;
                codechicken.nei.api.API.registerGuiOverlayHandler(
                    com.cleanroommc.modularui.screen.GuiContainerWrapper.class,
                    com.gtlinepack.client.NEIEncoderOverlay.INSTANCE,
                    null);
            }
        }
        ModularPanel panel = ModularPanel.defaultPanel("gtlp_pattern_encoder");
        panel.size(200, 232);
        sync.registerSlotGroup("gtlp_enc_carrier", 1);
        sync.registerSlotGroup("gtlp_enc_in", 72);
        sync.registerSlotGroup("gtlp_enc_out", 24);

        ParentWidget<?> root = new ParentWidget<>();
        root.size(196, 146);
        panel.child(root);

        root.child(
            new TextWidget<>("§b样板编码台").left(2)
                .top(2));
        // 载体槽
        root.child(
            new ItemSlot().size(18, 18)
                .left(2)
                .top(16)
                .slot(new ModularSlot(carrier, 0).slotGroup("gtlp_enc_carrier"))
                .tooltipDynamic(tt -> tt.addLine("§f空白配方卡 / AE2空白样板")));
        // 镜像 WTCT：输入72(3列x24行)+输出24(1列)，同屏3行、一个滑块同滚两侧
        root.child(
            new TextWidget<>("§f输入").left(28)
                .top(14));
        root.child(
            new TextWidget<>("§f输出").left(94)
                .top(14));
        com.cleanroommc.modularui.widgets.ListWidget list = new com.cleanroommc.modularui.widgets.ListWidget();
        list.size(110, 51)
            .left(28)
            .top(24);
        for (int r = 0; r < 24; r++) {
            com.cleanroommc.modularui.widget.ParentWidget<?> row = new com.cleanroommc.modularui.widget.ParentWidget<>();
            row.size(110, 17);
            for (int c = 0; c < 3; c++) {
                final int ii = r * 3 + c;
                row.child(
                    new PhantomItemSlot().size(16, 16)
                        .left(c * 17)
                        .top(0)
                        .slot(new ModularSlot(in, ii).slotGroup("gtlp_enc_in")));
            }
            row.child(
                new PhantomItemSlot().size(16, 16)
                    .left(66)
                    .top(0)
                    .slot(new ModularSlot(out, r).slotGroup("gtlp_enc_out")));
            list.child(row);
        }
        root.child(list);
        // 编码 / 清空
        IntSyncValue act = new IntSyncValue(() -> 0, v -> {}, () -> 0, v -> {
            if (v == 1) encode();
            else if (v == 2) clear();
        }).allowC2S();
        sync.syncValue("gtlp_enc_act", act);
        root.child(
            new ButtonWidget<>().size(40, 14)
                .left(150)
                .top(24)
                .onMouseTapped(b -> {
                    act.setValue(1);
                    return true;
                })
                .overlay(com.cleanroommc.modularui.api.drawable.IKey.str("§a编码")));
        root.child(
            new ButtonWidget<>().size(40, 14)
                .left(150)
                .top(42)
                .onMouseTapped(b -> {
                    act.setValue(2);
                    return true;
                })
                .overlay(com.cleanroommc.modularui.api.drawable.IKey.str("§c清空")));
        root.child(
            new TextWidget<>("§7摆好输入/输出后点编码").left(2)
                .top(80));
        // 绑定玩家物品栏（注册玩家槽进容器，否则底部空白、无法放物品）
        panel.bindPlayerInventory();
        return panel;
    }

    private List<ItemStack> collect(ItemStackHandler h) {
        List<ItemStack> l = new ArrayList<>();
        for (int i = 0; i < h.getSlots(); i++) {
            ItemStack st = h.getStackInSlot(i);
            if (st != null && st.stackSize > 0) l.add(st.copy());
        }
        return l;
    }

    public void encode() {
        ItemStack c = carrier.getStackInSlot(0);
        if (c == null) return;
        List<ItemStack> ins = collect(in);
        List<ItemStack> outs = collect(out);
        if (ins.isEmpty() && outs.isEmpty()) return;
        if (ItemRecipeCard.isCard(c) && !ItemRecipeCard.isEncodedCard(c)) {
            PatternInfo.writeCardFromIO(c, ins, outs, null);
        } else if (c.getItem() instanceof ICraftingPatternItem && !c.hasTagCompound()) {
            writeAE2(c, ins, outs);
        } else {
            return;
        }
        carrier.setStackInSlot(0, c);
        markDirty();
    }

    private void writeAE2(ItemStack c, List<ItemStack> ins, List<ItemStack> outs) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("in", aeList(ins));
        tag.setTag("out", aeList(outs));
        c.setTagCompound(tag);
    }

    private NBTTagList aeList(List<ItemStack> list) {
        NBTTagList l = new NBTTagList();
        for (ItemStack st : list) {
            IAEItemStack ae = AEApi.instance()
                .storage()
                .createItemStack(st);
            if (ae == null) continue;
            NBTTagCompound t = new NBTTagCompound();
            ae.writeToNBT(t);
            l.appendTag(t);
        }
        return l;
    }

    public void clear() {
        for (int i = 0; i < 72; i++) in.setStackInSlot(i, null);
        for (int i = 0; i < 24; i++) out.setStackInSlot(i, null);
        markDirty();
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        super.readFromNBT(tag);
        carrier.deserializeNBT(tag.getCompoundTag("carrier"));
        in.deserializeNBT(tag.getCompoundTag("in"));
        out.deserializeNBT(tag.getCompoundTag("out"));
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        tag.setTag("carrier", carrier.serializeNBT());
        tag.setTag("in", in.serializeNBT());
        tag.setTag("out", out.serializeNBT());
    }
}
