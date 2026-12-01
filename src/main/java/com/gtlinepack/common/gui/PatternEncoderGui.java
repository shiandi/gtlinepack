package com.gtlinepack.common.gui;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.StringSyncValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.slot.ItemSlot;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;
import com.gtlinepack.common.machine.MachineRecognition;
import com.gtlinepack.common.machine.RecipeMatch;
import com.gtlinepack.common.machine.hatches.MTEPatternEncoder;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.util.GTRecipe;
import gregtech.common.gui.modularui.hatch.base.MTEHatchBaseGui;

/**
 * LV 编码台界面：左=机器槽+空白卡槽，右=该机器配方列表，点选写入卡。
 */
public class PatternEncoderGui extends MTEHatchBaseGui<MTEPatternEncoder> {

    private final String[] pushedMachine = new String[1];
    private final String[] clientMachineStr = new String[1];
    private IntSyncValue writeIdx;

    public PatternEncoderGui(MTEPatternEncoder hatch) {
        super(hatch);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        syncManager.registerSlotGroup("gtlp_enc", 1);
        StringSyncValue push = new StringSyncValue(
            () -> clientMachineStr[0] == null ? "" : clientMachineStr[0],
            v -> clientMachineStr[0] = v,
            () -> ItemCodecs.encode(machine.getStackInSlot(0)),
            v -> {});
        syncManager.syncValue("gtlp_enc_machine", push);
        writeIdx = new IntSyncValue(() -> -1, v -> {}, () -> -1, v -> { if (v >= 0) machine.writeSelected(v); })
            .allowC2S();
        syncManager.syncValue("gtlp_enc_write", writeIdx);
    }

    private ItemStack machineItem() {
        return ItemCodecs.decode(clientMachineStr[0]);
    }

    @Override
    protected ParentWidget<?> createContentSection(ModularPanel panel, PanelSyncManager syncManager) {
        ParentWidget<?> content = super.createContentSection(panel, syncManager);
        content.child(
            new ItemSlot().size(18, 18)
                .left(0)
                .top(0)
                .slot(new ModularSlot(machine.getInventoryHandler(), 0).slotGroup("gtlp_enc"))
                .tooltipDynamic(tt -> tt.addLine("§f放入机器")));
        content.child(
            new ItemSlot().size(18, 18)
                .left(0)
                .top(22)
                .slot(new ModularSlot(machine.getInventoryHandler(), 1).slotGroup("gtlp_enc"))
                .tooltipDynamic(tt -> tt.addLine("§f放入空白配方卡")));
        content.child(
            new TextWidget<>("§b点右侧配方写入卡").left(24)
                .top(4));

        ListWidget<com.cleanroommc.modularui.api.widget.IWidget, ?> list = new ListWidget<>();
        list.size(200, 90)
            .left(24)
            .top(16);
        ItemStack m = machineItem();
        IMetaTileEntity mte = m == null ? null : MachineRecognition.resolve(m);
        List<String> pools = new ArrayList<>();
        List<GTRecipe> recipes = mte == null ? new ArrayList<>() : RecipeMatch.encoderRecipes(mte, pools);
        for (int i = 0; i < recipes.size(); i++) {
            final int idx = i;
            GTRecipe r = recipes.get(i);
            String label = nameOf(r) + " §8" + r.mEUt + "EU/t";
            list.child(
                new ButtonWidget<>().size(196, 14)
                    .onMouseTapped(b -> {
                        writeIdx.setValue(idx);
                        return true;
                    })
                    .child(
                        new TextWidget<>(IKey.str(label)).width(192)
                            .height(14)
                            .textAlign(Alignment.CenterLeft)));
        }
        content.child(list);
        return content;
    }

    private static String nameOf(GTRecipe r) {
        if (r.mOutputs != null) for (ItemStack st : r.mOutputs) if (st != null) return st.getDisplayName();
        if (
            r.mFluidOutputs != null
        ) for (net.minecraftforge.fluids.FluidStack fs : r.mFluidOutputs) if (fs != null) return fs.getLocalizedName();
        return "?";
    }

    @Override
    protected int getBasePanelWidth() {
        return super.getBasePanelWidth() + 60;
    }

    @Override
    protected int getBasePanelHeight() {
        return 150;
    }
}
