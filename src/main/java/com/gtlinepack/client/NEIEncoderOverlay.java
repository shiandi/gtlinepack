package com.gtlinepack.client;

import net.minecraft.client.gui.inventory.GuiContainer;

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
        if (isEncoder(gui) && TilePatternEncoder.clientActive != null) {
            fill(handler, recipe); // 编码台不是合成栏，直接填输入/输出，避免"合成栏大小不匹配"
            return;
        }
        com.cleanroommc.modularui.integration.nei.NEIModularUIConfig.overlayHandler
            .overlayRecipe(gui, handler, recipe, shift);
    }

    @Override
    public boolean canFillCraftingGrid(GuiContainer gui, IRecipeHandler handler, int recipe) {
        return isEncoder(gui) || com.cleanroommc.modularui.integration.nei.NEIModularUIConfig.overlayHandler
            .canFillCraftingGrid(gui, handler, recipe);
    }

    private void fill(IRecipeHandler handler, int recipe) {
        TilePatternEncoder te = TilePatternEncoder.clientActive;
        for (int i = 0; i < 72; i++) te.in.setStackInSlot(i, null);
        for (int i = 0; i < 24; i++) te.out.setStackInSlot(i, null);
        int slot = 0;
        for (PositionedStack ps : handler.getIngredientStacks(recipe)) {
            if (ps == null || ps.item == null || slot >= 72) continue;
            te.in.setStackInSlot(slot++, ps.item.copy());
        }
        PositionedStack res = handler.getResultStack(recipe);
        if (res != null && res.item != null) te.out.setStackInSlot(0, res.item.copy());
        te.markDirty();
    }

    @Override
    public int transferRecipe(GuiContainer gui, IRecipeHandler handler, int recipe, int button) {
        TilePatternEncoder te = TilePatternEncoder.clientActive;
        if (!isEncoder(gui) || te == null) {
            return com.cleanroommc.modularui.integration.nei.NEIModularUIConfig.overlayHandler
                .transferRecipe(gui, handler, recipe, button);
        }
        fill(handler, recipe);
        return 0;
    }
}
