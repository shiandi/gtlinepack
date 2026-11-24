package com.gtlinepack.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.Collections;
import java.util.List;
import java.util.function.ToLongFunction;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.ICasingTextureProvider;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.util.GTUtility;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;

/**
 * GTLinePack 核心多方块：产线装箱机（M3b 骨架）。
 * <p>
 * 当前阶段只做：可放置、可成型、有基础仓（能源/输入/输出），没有配方与生产逻辑。
 * 后续 M3c/M3d 再加入模块仓、机器识别与调度器。
 */
public class MTELinePackUnit extends MTEEnhancedMultiBlockBase<MTELinePackUnit>
    implements ISurvivalConstructable, ICasingTextureProvider {

    /**
     * 机器 ID 由加载完成时动态分配（见 CommonProxy#loadComplete）：
     * 固定 ID 会和其他 addon 撞车（实测 32700 被 simplification 占用），所以扫描空闲 ID。
     */
    public static int assignedId = -1;
    /** 分配范围：高位段，避开 GT 本体（<2048）与常见 addon 段。 */
    public static final int ID_RANGE_START = 32600;
    public static final int ID_RANGE_END = 32760;
    /** 供注册与 /give 使用的原型实例。 */
    public static MTELinePackUnit PROTOTYPE;

    /** 模块仓：存放机器模块（M3c）。 */
    public final java.util.ArrayList<MTEHatchLinePackBus> mModuleBuses = new java.util.ArrayList<>();

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int CASING_META = 0;
    private static final int HINT_CASING = 1;

    private static final String[][] SHAPE = new String[][] { { "CCC", "CCC", "CCC" }, { "C~C", "C-C", "CCC" },
        { "CCC", "CCC", "CCC" } };

    private static final IStructureDefinition<MTELinePackUnit> STRUCTURE_DEFINITION = StructureDefinition
        .<MTELinePackUnit>builder()
        .addShape(STRUCTURE_PIECE_MAIN, transpose(SHAPE))
        .addElement(
            'C',
            buildHatchAdder(MTELinePackUnit.class)
                .atLeast(
                    LinePackHatchElement.Energy,
                    LinePackHatchElement.ModuleBus,
                    LinePackHatchElement.InputBus,
                    LinePackHatchElement.OutputBus)
                .casingIndex(HINT_CASING)
                .hint(HINT_CASING)
                .buildAndChain(ofBlock(GregTechAPI.sBlockCasings2, CASING_META)))
        .build();

    public MTELinePackUnit(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    public MTELinePackUnit(String aName) {
        super(aName);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTELinePackUnit(mName);
    }

    @Override
    public IStructureDefinition<MTELinePackUnit> getStructureDefinition() {
        return STRUCTURE_DEFINITION;
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, 1, 1, 0);
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        return survivalBuildPiece(STRUCTURE_PIECE_MAIN, stackSize, 1, 1, 0, elementBudget, env, false, true);
    }

    @Override
    public boolean checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack) {
        boolean piece = checkPiece(STRUCTURE_PIECE_MAIN, 1, 1, 0);
        boolean ok = piece && !mEnergyHatches.isEmpty() && !mModuleBuses.isEmpty();
        com.gtlinepack.GTLinePack.LOG.info(
            "[GTLinePack] checkMachine @ {}x{}y{}z: piece={} energy={} moduleBus={} inputBus={} outputBus={}",
            aBaseMetaTileEntity.getXCoord(),
            aBaseMetaTileEntity.getYCoord(),
            aBaseMetaTileEntity.getZCoord(),
            piece,
            mEnergyHatches.size(),
            mModuleBuses.size(),
            mInputBusses.size(),
            mOutputBusses.size());
        return ok;
    }

    @Override
    public void clearHatches() {
        super.clearHatches();
        mModuleBuses.clear();
    }

    public boolean addModuleBusToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity mte = aTileEntity.getMetaTileEntity();
        if (mte instanceof MTEHatchLinePackBus bus && !mModuleBuses.contains(bus)) {
            bus.updateTexture(aBaseCasingIndex);
            return mModuleBuses.add(bus);
        }
        return false;
    }

    /** M3b 还没有配方：直接返回空，等调度器接入后替换。 */
    @Override
    public RecipeMap<?> getRecipeMap() {
        return null;
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        return CheckRecipeResultRegistry.NO_RECIPE;
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        final MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType("Line Packager, GTLinePack")
            .addInfo("把一条产线打包进一个多方块结构。")
            .addInfo("当前为骨架版本：可以放置、成型、开界面。")
            .beginStructureBlock(3, 3, 3, false)
            .addController("Front center")
            .addCasingInfoMin("Solid Steel Machine Casing", 23, false)
            .addEnergyHatch("Any casing", 1)
            .addInputBus("Any casing", 1)
            .addOutputBus("Any casing", 1)
            .addMiscHatch("1+", "Module Bus", "Any casing", 1)
            .toolTipFinisher();
        return tt;
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection aFacing,
        int colorIndex, boolean aActive, boolean redstoneLevel) {
        return new ITexture[] { getCasingTexture() };
    }

    @Override
    public ITexture getCasingTexture() {
        return Textures.BlockIcons
            .getCasingTextureForId(GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, CASING_META));
    }

    private enum LinePackHatchElement implements IHatchElement<MTELinePackUnit> {

        Energy(MTEHatchEnergy.class, (m, te, casing) -> m.addEnergyInputToMachineList(te, casing),
            m -> m.mEnergyHatches.size()),
        InputBus(MTEHatchInputBus.class, (m, te, casing) -> {
            // 模块仓继承自输入总线，必须排除，否则会被当成普通输入仓（结构因此判不完整）
            if (te != null && te.getMetaTileEntity() instanceof MTEHatchLinePackBus) return false;
            return m.addInputBusToMachineList(te, casing);
        }, m -> m.mInputBusses.size()),
        OutputBus(MTEHatchOutputBus.class, (m, te, casing) -> m.addOutputBusToMachineList(te, casing),
            m -> m.mOutputBusses.size()),
        ModuleBus(MTEHatchLinePackBus.class, (m, te, casing) -> m.addModuleBusToMachineList(te, casing),
            m -> m.mModuleBuses.size());

        private final Class<? extends IMetaTileEntity> mteClass;
        private final IGTHatchAdder<MTELinePackUnit> adder;
        private final ToLongFunction<MTELinePackUnit> counter;

        LinePackHatchElement(Class<? extends IMetaTileEntity> mteClass, IGTHatchAdder<MTELinePackUnit> adder,
            ToLongFunction<MTELinePackUnit> counter) {
            this.mteClass = mteClass;
            this.adder = adder;
            this.counter = counter;
        }

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return Collections.singletonList(mteClass);
        }

        @Override
        public IGTHatchAdder<? super MTELinePackUnit> adder() {
            return adder;
        }

        @Override
        public long count(MTELinePackUnit machine) {
            return counter.applyAsLong(machine);
        }
    }
}
