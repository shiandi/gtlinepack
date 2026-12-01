package com.gtlinepack.common.block;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.cleanroommc.modularui.factory.GuiFactories;
import com.gtlinepack.common.tile.TilePatternEncoder;

/** 样板编码台方块（独立非GT，LV）。右键打开 AE2 式编码界面。 */
public class BlockPatternEncoder extends BlockContainer {

    public static BlockPatternEncoder instance;

    public BlockPatternEncoder() {
        super(Material.iron);
        setBlockName("gtlinepack.pattern_encoder");
        setBlockTextureName("minecraft:crafting_table_top");
        setCreativeTab(CreativeTabs.tabMisc);
        setHardness(2.0f);
    }

    @Override
    public TileEntity createNewTileEntity(World world, int meta) {
        return new TilePatternEncoder();
    }

    @Override
    public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float fx, float fy,
        float fz) {
        if (!world.isRemote) {
            TileEntity te = world.getTileEntity(x, y, z);
            if (te instanceof TilePatternEncoder) {
                GuiFactories.tileEntity()
                    .open(player, (TilePatternEncoder) te);
            }
        }
        return true;
    }
}
