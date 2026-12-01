package com.gtlinepack.client;

import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtlinepack.common.tile.TilePatternEncoder;

import codechicken.nei.PositionedStack;
import codechicken.nei.api.IOverlayHandler;
import codechicken.nei.recipe.IRecipeHandler;

/**
 * NEI 点击式编码：在编码台界面点 NEI "?" 转移时，把配方输入/输出填进幽灵槽。
 * 非编码台界面委托回 MUI2 默认 overlay，不影响其他界面。
 */
public class NEIEncoderOverlay implements IOverlayHandler {

    public static final NEIEncoderOverlay INSTANCE = new NEIEncoderOverlay();

    private boolean isEncoder(GuiContainer gui) {
        if (!(gui instanceof GuiContainerWrapper)) return false;
        ModularPanel p = ((GuiContainerWrapper) gui).getScreen()
            .getPanelManager()
            .getMainPanel();
        return p != null && "gtlp_pattern_encoder".equals(p.getName());
    }

    @Override
    public void overlayRecipe(GuiContainer gui, IRecipeHandler handler, int recipe, boolean shift) {
        com.cleanroommc.modularui.integration.nei.NEIModularUIConfig.overlayHandler
            .overlayRecipe(gui, handler, recipe, shift);
    }

    @Override
    public int transferRecipe(GuiContainer gui, IRecipeHandler handler, int recipe, int button) {
        TilePatternEncoder te = TilePatternEncoder.clientActive;
        if (!isEncoder(gui) || te == null) {
            return com.cleanroommc.modularui.integration.nei.NEIModularUIConfig.overlayHandler
                .transferRecipe(gui, handler, recipe, button);
        }
        for (int i = 0; i < 9; i++) {
            te.in.setStackInSlot(i, null);
            te.out.setStackInSlot(i, null);
        }
        int slot = 0;
        for (PositionedStack ps : handler.getIngredientStacks(recipe)) {
            if (ps == null || ps.item == null || slot >= 9) continue;
            ItemStack st = ps.item.copy();
            te.in.setStackInSlot(slot++, st);
        }
        PositionedStack res = handler.getResultStack(recipe);
        if (res != null && res.item != null) te.out.setStackInSlot(0, res.item.copy());
        te.markDirty();
        return 0;
    }
}
