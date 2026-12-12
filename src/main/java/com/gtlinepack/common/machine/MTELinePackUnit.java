package com.gtlinepack.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.function.ToLongFunction;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;
import com.gtlinepack.common.machine.hatches.MTEHatchLinePackCache;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.ICasingTextureProvider;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchEnergy;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchMaintenance;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.util.ExoticEnergyInputHelper;
import gregtech.api.util.GTUtility;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.IDualInputInventory;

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
    /** 三档主机注册 ID（T1=LV / T2=HV / T3=IV）。 */
    public static final int[] assignedIds = { -1, -1, -1 };
    /** 本机档位。 */
    public final int hostTier;
    /** 外壳计数（结构检查时累计）。 */
    public int mCasingCount;
    /** 分配范围：高位段，避开 GT 本体（<2048）与常见 addon 段。 */
    public static final int ID_RANGE_START = 32600;
    public static final int ID_RANGE_END = 32760;
    /** 供注册与 /give 使用的原型实例。 */
    public static MTELinePackUnit PROTOTYPE;

    /** 模块仓：存放机器模块（M3c）。 */
    public final java.util.ArrayList<MTEHatchLinePackBus> mModuleBuses = new java.util.ArrayList<>();
    /** 缓存仓（8-03）：流体/物品分列，只出不进。 */
    public final java.util.ArrayList<MTEHatchLinePackCache> mFluidCaches = new java.util.ArrayList<>();
    public final java.util.ArrayList<MTEHatchLinePackCache> mItemCaches = new java.util.ArrayList<>();

    private static final Random mRandom = new Random();

    /** 调度器运行模块（M3d）。 */
    private final ArrayList<LineModule> mModules = new ArrayList<>();
    private boolean mLevelsDirty = true;

    // ── 整批调度（一次性算完整条链，全部输入满足才启动，同批同时跑，时长取最长） ──
    /** 一批里的每个模块（并行/耗电/本批净产物已确定）。 */
    private static final class BatchSlot {

        final LineModule mod;
        final int n;
        final long euPerTick;
        final int duration;
        /** 本批要路由的确定性产物（已被下游同批虚拟消费的部分已扣除）。 */
        final java.util.List<ItemStack> netItems = new java.util.ArrayList<>();
        final java.util.List<FluidStack> netFluids = new java.util.ArrayList<>();
        /** 本批启动前必须真实扣除的外部输入（已在规划期扣除同批上游产物）。 */
        final java.util.List<ItemStack> realItems = new java.util.ArrayList<>();
        final java.util.List<FluidStack> realFluids = new java.util.ArrayList<>();
        boolean done;

        BatchSlot(LineModule mod, int n, long euPerTick, int duration) {
            this.mod = mod;
            this.n = n;
            this.euPerTick = euPerTick;
            this.duration = duration;
        }
    }

    private boolean batchActive;
    private int batchProgress;
    private int batchDuration;
    private final java.util.List<BatchSlot> batchSlots = new java.util.ArrayList<>();
    /** 规划期：已预约的外部扣料（避免同批多模块重复占用同一份库存）。 */
    private final java.util.List<ItemStack> planRealItems = new java.util.ArrayList<>();
    private final java.util.List<FluidStack> planRealFluids = new java.util.ArrayList<>();

    /** 主机供电信息（每 tick 更新，供 GUI 与防跳电）。 */
    public long maxVoltage, maxAmps, maxEU, currentDraw, currentAmps;
    /** 主机 GUI 电力汇总文本（服务端推送）。 */
    public String powerSummaryText = "";
    /** 模块可设电压档上限 = 能源仓（含稀有）最高档 + 1。 */
    public int voltageCapTier = 14;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int CASING_META = 0;
    private static final int HINT_CASING = 1;

    /** 竖直塔式（参考蒸馏塔）：3×3 底(控制器~)+中空层+实心顶，高度3–12=容量。 */
    private static final String STRUCTURE_PIECE_BASE = "base";
    private static final String STRUCTURE_PIECE_LAYER = "layer";
    private static final String STRUCTURE_PIECE_TOP = "top";
    private static final String[][] SHAPE_BASE = { { "C~C", "CCC", "CCC" } };
    private static final String[][] SHAPE_LAYER = { { "CCC", "C-C", "CCC" } };
    private static final String[][] SHAPE_TOP = { { "CCC", "CCC", "CCC" } };

    private static final Block[] TIER_CASING_BLOCK = { GregTechAPI.sBlockCasings2, GregTechAPI.sBlockCasings4,
        GregTechAPI.sBlockCasings4 };
    private static final int[] TIER_CASING_META = { 0, 1, 0 };
    private static final String[] TIER_CASING_NAME = { "Solid Steel Machine Casing",
        "Clean Stainless Steel Machine Casing", "Robust Tungstensteel Machine Casing" };
    private static final String[] TIER_VOLTAGE_NAME = { "LV", "HV", "IV" };

    @SuppressWarnings("unchecked")
    private static final IStructureDefinition<MTELinePackUnit>[] DEFS = new IStructureDefinition[] { makeDefinition(0),
        makeDefinition(1), makeDefinition(2) };

    /** NEI 结构预览只显示 T1 代表仓室（参考工业高炉），运行时 check 仍接受全部。 */
    private static com.gtnewhorizon.structurelib.structure.IStructureElement<MTELinePackUnit> neiFriendly(
        com.gtnewhorizon.structurelib.structure.IStructureElement<MTELinePackUnit> inner) {
        return new com.gtnewhorizon.structurelib.structure.IStructureElement<MTELinePackUnit>() {

            @Override
            public boolean check(MTELinePackUnit t, net.minecraft.world.World w, int x, int y, int z) {
                return inner.check(t, w, x, y, z);
            }

            @Override
            public boolean spawnHint(MTELinePackUnit t, net.minecraft.world.World w, int x, int y, int z,
                ItemStack hint) {
                return inner.spawnHint(t, w, x, y, z, hint);
            }

            @Override
            public boolean placeBlock(MTELinePackUnit t, net.minecraft.world.World w, int x, int y, int z,
                ItemStack hint) {
                return inner.placeBlock(t, w, x, y, z, hint);
            }

            @Override
            public boolean couldBeValid(MTELinePackUnit t, net.minecraft.world.World w, int x, int y, int z,
                ItemStack stack) {
                if (!inner.couldBeValid(t, w, x, y, z, stack)) return false;
                gregtech.api.interfaces.metatileentity.IMetaTileEntity mte = MachineRecognition.resolve(stack);
                if (mte instanceof com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus a)
                    return a.busTier <= 1;
                if (mte instanceof com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus b) return b.busTier <= 1;
                if (mte instanceof com.gtlinepack.common.machine.hatches.MTEHatchLinePackCache cc)
                    return cc.cacheTier <= 1;
                return true;
            }
        };
    }

    private static IStructureDefinition<MTELinePackUnit> makeDefinition(int idx) {
        Block casing = TIER_CASING_BLOCK[idx];
        int meta = TIER_CASING_META[idx];
        return StructureDefinition.<MTELinePackUnit>builder()
            .addShape(STRUCTURE_PIECE_BASE, transpose(SHAPE_BASE))
            .addShape(STRUCTURE_PIECE_LAYER, transpose(SHAPE_LAYER))
            .addShape(STRUCTURE_PIECE_TOP, transpose(SHAPE_TOP))
            .addChannel(gregtech.common.misc.GTStructureChannels.STRUCTURE_HEIGHT.get(), 3, 12)
            .addElement(
                'C',
                neiFriendly(
                    buildHatchAdder(MTELinePackUnit.class)
                        .atLeast(
                            LinePackHatchElement.Energy,
                            LinePackHatchElement.Maintenance,
                            LinePackHatchElement.ModuleBus,
                            LinePackHatchElement.InputBus,
                            LinePackHatchElement.OutputBus,
                            LinePackHatchElement.InputHatch,
                            LinePackHatchElement.OutputHatch,
                            LinePackHatchElement.DualInput,
                            LinePackHatchElement.ExoticEnergy,
                            LinePackHatchElement.FluidCache,
                            LinePackHatchElement.ItemCache)
                        .casingIndex(GTUtility.getCasingTextureIndex(casing, meta))
                        .hint(HINT_CASING)
                        .buildAndChain(casingCounted(casing, meta))))
            .build();
    }

    /**
     * 外壳匹配 + 计数（"外壳至少 1"校验用）。除 check 外全部委托 base，
     * 尤其 getBlocksToPlace/couldBeValid——缺了它们 NEI 结构预览画不出外壳（master.99 修复）。
     */
    private static IStructureElement<MTELinePackUnit> casingCounted(Block block, int meta) {
        final IStructureElement<MTELinePackUnit> base = ofBlock(block, meta);
        return new IStructureElement<MTELinePackUnit>() {

            @Override
            public boolean check(MTELinePackUnit t, World w, int x, int y, int z) {
                boolean ok = base.check(t, w, x, y, z);
                if (ok) t.mCasingCount++;
                return ok;
            }

            @Override
            public boolean couldBeValid(MTELinePackUnit t, World w, int x, int y, int z, ItemStack trigger) {
                return base.couldBeValid(t, w, x, y, z, trigger);
            }

            @Override
            public java.util.Collection<String> getChannels() {
                return base.getChannels();
            }

            @Override
            public java.util.List<String> getDescription(MTELinePackUnit t) {
                return base.getDescription(t);
            }

            @Override
            public boolean spawnHint(MTELinePackUnit t, World w, int x, int y, int z, ItemStack trigger) {
                return base.spawnHint(t, w, x, y, z, trigger);
            }

            @Override
            public boolean placeBlock(MTELinePackUnit t, World w, int x, int y, int z, ItemStack trigger) {
                return base.placeBlock(t, w, x, y, z, trigger);
            }

            @Override
            public com.gtnewhorizon.structurelib.structure.IStructureElement.BlocksToPlace getBlocksToPlace(
                MTELinePackUnit t, World w, int x, int y, int z, ItemStack trigger,
                com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment env) {
                return base.getBlocksToPlace(t, w, x, y, z, trigger, env);
            }

            @Override
            public com.gtnewhorizon.structurelib.structure.IStructureElement.PlaceResult survivalPlaceBlock(
                MTELinePackUnit t, World w, int x, int y, int z, ItemStack trigger,
                com.gtnewhorizon.structurelib.structure.IItemSource source,
                net.minecraft.entity.player.EntityPlayerMP actor,
                java.util.function.Consumer<net.minecraft.util.IChatComponent> chat) {
                return base.survivalPlaceBlock(t, w, x, y, z, trigger, source, actor, chat);
            }
        };
    }

    public MTELinePackUnit(int aID, String aName, String aNameRegional, int tier) {
        super(aID, aName, aNameRegional);
        this.hostTier = tier;
    }

    public MTELinePackUnit(String aName, int tier) {
        super(aName);
        this.hostTier = tier;
    }

    /** 档位 → GT 电压等级：T1=LV(1) T2=HV(3) T3=IV(5)。 */
    public static int tierVoltage(int tier) {
        return tier == 1 ? 1 : tier == 2 ? 3 : 5;
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTELinePackUnit(mName, hostTier);
    }

    @Override
    public IStructureDefinition<MTELinePackUnit> getStructureDefinition() {
        return DEFS[Math.max(0, Math.min(2, hostTier - 1))];
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        int h = gregtech.common.misc.GTStructureChannels.STRUCTURE_HEIGHT.getValueLimited(stackSize, 3, 12);
        buildPiece(STRUCTURE_PIECE_BASE, stackSize, hintsOnly, 1, 0, 0);
        for (int y = 1; y < h - 1; y++) buildPiece(STRUCTURE_PIECE_LAYER, stackSize, hintsOnly, 1, y, 0);
        buildPiece(STRUCTURE_PIECE_TOP, stackSize, hintsOnly, 1, h - 1, 0);
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        int h = gregtech.common.misc.GTStructureChannels.STRUCTURE_HEIGHT.getValueLimited(stackSize, 3, 12);
        int used = survivalBuildPiece(STRUCTURE_PIECE_BASE, stackSize, 1, 0, 0, elementBudget, env, false, true);
        for (int y = 1; y < h - 1 && used >= 0; y++) used = survivalBuildPiece(
            STRUCTURE_PIECE_LAYER,
            stackSize,
            1,
            y,
            0,
            elementBudget - used,
            env,
            false,
            true);
        if (
            used >= 0
        ) used = survivalBuildPiece(
            STRUCTURE_PIECE_TOP,
            stackSize,
            1,
            h - 1,
            0,
            elementBudget - used,
            env,
            false,
            true);
        return used;
    }

    @Override
    public boolean checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack) {
        java.util.List<gregtech.api.structure.error.StructureError> e = new java.util.ArrayList<>();
        checkMachine(aBaseMetaTileEntity, aStack, e);
        return e.isEmpty();
    }

    /** 逐项报告缺少的仓室（参考 GT5U 原版工业高炉的错误显示）。 */
    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack,
        java.util.List<gregtech.api.structure.error.StructureError> errors) {
        boolean piece = checkPiece(STRUCTURE_PIECE_BASE, 1, 0, 0);
        int h = 1;
        boolean top = false;
        while (piece && h < 12) {
            if (checkPiece(STRUCTURE_PIECE_LAYER, 1, h, 0)) {
                h++;
                continue;
            }
            if (checkPiece(STRUCTURE_PIECE_TOP, 1, h, 0)) {
                top = true;
                break;
            }
            piece = false;
        }
        if (piece && (!top || h + 1 < 3)) piece = false;
        boolean powered = !mEnergyHatches.isEmpty() || !mExoticEnergyHatches.isEmpty();
        boolean maintained = !mMaintenanceHatches.isEmpty();
        boolean casings = mCasingCount >= 1;
        boolean busesOk = true;
        for (MTEHatchLinePackBus bus : mModuleBuses) {
            if (bus.busTier > hostTier) busesOk = false;
        }
        if (!piece || !casings)
            errors.add(gregtech.api.structure.error.StructureErrors.of("gtlinepack.structure.bad_casings"));
        if (!powered)
            errors.add(gregtech.api.structure.error.StructureErrors.of("gtlinepack.structure.missing_energy"));
        if (!maintained)
            errors.add(gregtech.api.structure.error.StructureErrors.of("gtlinepack.structure.missing_maintenance"));
        if (mModuleBuses.isEmpty())
            errors.add(gregtech.api.structure.error.StructureErrors.of("gtlinepack.structure.missing_module_bus"));
        if (!busesOk) errors.add(gregtech.api.structure.error.StructureErrors.of("gtlinepack.structure.bus_tier"));
    }

    @Override
    public void clearHatches() {
        super.clearHatches();
        for (MTEHatchLinePackBus bus : mModuleBuses) {
            bus.clearHostSync();
            bus.clientHosted = 0;
        }
        mModuleBuses.clear();
        mFluidCaches.clear();
        mItemCaches.clear();
        mCasingCount = 0;
    }

    /** 缓存仓登记（fluid=按罐/按物品分流 + 每结构数量上限）。 */
    public boolean addCacheToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex, boolean fluid) {
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (!(aMetaTileEntity instanceof MTEHatchLinePackCache cache) || cache.isFluid != fluid) return false;
        java.util.ArrayList<MTEHatchLinePackCache> list = fluid ? mFluidCaches : mItemCaches;
        int cap = com.gtlinepack.Config.cacheMaxPerStructure;
        if (cap > 0 && list.size() >= cap) return false;
        cache.updateTexture(aBaseCasingIndex);
        return list.add(cache);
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

    /** 配方由模块各自匹配，控制器本身无单一配方池。 */
    @Override
    public RecipeMap<?> getRecipeMap() {
        return null;
    }

    /** 调度器自管进度（onPostTick），不使用 GT 单配方流程。 */
    @Override
    public CheckRecipeResult checkProcessing() {
        return CheckRecipeResultRegistry.NO_RECIPE;
    }

    // ==================== M3d 调度器 v1 ====================

    /** 屏蔽 GT 原生加工：进度/耗电由我们的调度器负责，避免 max>0 触发 GT 运行副作用。 */
    @Override
    public boolean onRunningTick(ItemStack aStack) {
        return false;
    }

    @Override
    public boolean doRandomMaintenanceDamage() {
        return true;
    }

    /** 读外部加速器倍率（NH时间瓶/Tenkei无用之杖），无接口时回退 mProgresstime。 */
    private int readAccelRate(IGregTechTileEntity te) {
        int p = Math.max(1, mProgresstime);
        mProgresstime = 0;
        return p;
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        // NH/Tenkei 只加速 mMaxProgresstime>0 的机器；置一个极大上限让其愿意写入倍率，
        // 但屏蔽 GT 自身加工（onRunningTick/doRandomMaintenanceDamage 覆写），进度由我们调度器消费
        if (mMaxProgresstime <= 0) mMaxProgresstime = Integer.MAX_VALUE;
        int accelRate = readAccelRate(aBaseMetaTileEntity);
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (aBaseMetaTileEntity.isClientSide()) return;
        if (!mMachine || !isAllowedToWork()) {
            for (MTEHatchLinePackBus bus : mModuleBuses) bus.clientHosted = 0;
            return;
        }

        World world = aBaseMetaTileEntity.getWorld();
        syncModules(world);
        if (mLevelsDirty) {
            computeLevels();
            mLevelsDirty = false;
        }
        updatePowerInfo();
        int rate = accelRate; // 不設上限，与原版机器一致；只加速进度、不增加耗电
        for (LineModule mod : mModules) {
            if (!mod.running) mod.computePower(maxVoltage, voltageCapTier, mod.bus.clientParallelCap);
        }

        boolean anyRunning = false;
        if (batchActive) {
            anyRunning = tickBatch(rate);
        } else {
            // 空闲时才规划下一批：先刷新 ME extracted，再一次性算整条链
            boolean anyStartable = false;
            for (LineModule mod : mModules) {
                if (!mod.running && mod.state != LineModule.State.DISABLED && mod.matchOk()) {
                    anyStartable = true;
                    break;
                }
            }
            if (anyStartable) {
                try {
                    startRecipeProcessing();
                } catch (Throwable ignored) {}
                boolean started = planAndStartBatch();
                if (started) {
                    try {
                        endRecipeProcessing();
                    } catch (Throwable ignored) {}
                }
                anyRunning = batchActive;
            }
        }
        for (LineModule mod : mModules) {
            if (
                !mod.running && mod.matchOk()
                    && mod.holdEmpty()
                    && (mod.state == LineModule.State.STARVED || mod.state == LineModule.State.NO_POWER)
            ) {
                // 缺料/缺电模块会在下次尝试启动时自然改回状态，这里不抢先覆盖
            }
        }
        flushHold();
        aBaseMetaTileEntity.setActive(anyRunning || hasHold());
        updateDisplayStates();
        if (aTick % 5 == 0) updateDiagnostics();
    }

    /** 把模块状态写进各仓的显示字段（GUI 经同步值拉取）。 */
    private long worldTick() {
        try {
            return getBaseMetaTileEntity() == null || getBaseMetaTileEntity().getWorld() == null ? 0
                : getBaseMetaTileEntity().getWorld()
                    .getTotalWorldTime();
        } catch (Throwable t) {
            return 0;
        }
    }

    private void updatePowerInfo() {
        // 多A/无线/激光仓被GT注册为稀有能源仓(mExoticEnergyHatches)，须与普通仓合并检测
        long normalV = getMaxInputVoltage();
        long exoticV = 0;
        long exoticEU = 0;
        try {
            exoticV = ExoticEnergyInputHelper.getMaxInputVoltageMulti(mExoticEnergyHatches);
            exoticEU = ExoticEnergyInputHelper.getTotalEuMulti(mExoticEnergyHatches);
        } catch (Throwable ignored) {}
        maxVoltage = Math.max(normalV, exoticV);
        long exoticAmps = 0;
        try {
            exoticAmps = ExoticEnergyInputHelper.getMaxWorkingInputAmpsMulti(mExoticEnergyHatches);
        } catch (Throwable ignored) {}
        maxAmps = getMaxInputAmps() + exoticAmps;
        maxEU = getMaxInputEu() + exoticEU;
        // 兜底：未通电瞬间 getTotalEuMulti 可能为0，用 电压×安培 估算上限，保证防跳电门槛不跳过
        if (maxEU <= 0 && maxVoltage > 0) maxEU = maxVoltage * Math.max(1, maxAmps);
        int energyTier = GTUtility.getTier(maxVoltage);
        voltageCapTier = Math.min(energyTier + 1, GTValues.VN.length - 1);
        int parCap = 1024;
        for (MTEHatchLinePackBus bus : mModuleBuses) {
            bus.busPowerMax = 0;
            bus.busPowerCurrent = 0;
            bus.clientVoltageCap = voltageCapTier;
            bus.clientParallelCap = parCap;
            bus.lastHostBeat = worldTick();
            bus.clientHosted = 1;
        }
        long draw = 0;
        // 高级仓最大耗电 = 每台机器"最贵配方"之和（一机只跑一条），普通仓 = 全部配方之和
        java.util.HashMap<String, Long> advMax = new java.util.HashMap<>();
        for (LineModule mod : mModules) {
            if (!mod.matchOk()) continue;
            if (mod.bus instanceof com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus adv) {
                String gk = adv.groupKey(mod.row);
                advMax.merge(gk, mod.euPerTick, Math::max);
            } else {
                mod.bus.busPowerMax += mod.euPerTick;
            }
        }
        for (LineModule mod : mModules) {
            if (!mod.matchOk()) continue;
            if (mod.running) {
                draw += mod.euPerTick;
                mod.bus.busPowerCurrent += mod.euPerTick;
            }
        }
        if (!advMax.isEmpty()) {
            for (MTEHatchLinePackBus bus : mModuleBuses) {
                if (!(bus instanceof com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus)) continue;
                String prefix = System.identityHashCode(bus) + ":";
                long sum = 0;
                for (java.util.Map.Entry<String, Long> e : advMax.entrySet()) {
                    if (
                        e.getKey()
                            .startsWith(prefix)
                    ) sum += e.getValue();
                }
                bus.busPowerMax += sum;
            }
        }
        currentDraw = draw;
        currentAmps = maxVoltage > 0 ? (draw + maxVoltage - 1) / maxVoltage : 0;
        String vn = maxVoltage > 0 ? GTValues.VN[Math.min(GTUtility.getTier(maxVoltage), GTValues.VN.length - 1)] : "-";
        // 每个模块仓底部条：本仓口径（最大=本仓全部配方齐跑；当前=实际运行）
        for (MTEHatchLinePackBus bus : mModuleBuses) {
            long busMaxA = maxVoltage > 0 ? (bus.busPowerMax + maxVoltage - 1) / maxVoltage : 0;
            long busCurA = maxVoltage > 0 ? (bus.busPowerCurrent + maxVoltage - 1) / maxVoltage : 0;
            bus.clientPowerSummary = "§f本仓最大 §e" + bus.busPowerMax
                + " EU/t("
                + busMaxA
                + "A) §f当前 §a"
                + bus.busPowerCurrent
                + " EU/t("
                + busCurA
                + "A)";
        }
        // 主机面板：总输入 + 当前 + 每个仓明细
        StringBuilder full = new StringBuilder();
        full.append("§e整机供电 §f电压档 ")
            .append(vn)
            .append("\n§f总输入上限: §e")
            .append(maxAmps)
            .append(" A / ")
            .append(maxEU)
            .append(" EU/t")
            .append("\n§f当前总消耗: §a")
            .append(currentAmps)
            .append(" A / ")
            .append(currentDraw)
            .append(" EU/t")
            .append("\n§e── 各模块仓 ──");
        // 批次状态：同批同时跑，时长取最长
        if (batchActive) {
            full.append("\n§b批次 ")
                .append(batchProgress)
                .append("/")
                .append(batchDuration)
                .append("t §f(")
                .append(batchSlots.size())
                .append(" 个配方同批运行，耗时取最长)");
        }
        int bi = 0;
        for (MTEHatchLinePackBus bus : mModuleBuses) {
            bi++;
            gregtech.api.interfaces.tileentity.IGregTechTileEntity bte = bus.getBaseMetaTileEntity();
            String pos = bte == null ? "" : ("@" + bte.getXCoord() + "," + bte.getYCoord() + "," + bte.getZCoord());
            full.append("\n§f仓")
                .append(bi)
                .append(pos)
                .append(": §e最大 ")
                .append(bus.busPowerMax)
                .append(" §f/ §a当前 ")
                .append(bus.busPowerCurrent)
                .append(" §fEU/t");
        }
        this.powerSummaryText = full.toString();
    }

    private static String stateName(LineModule.State st) {
        switch (st) {
            case EMPTY:
                return "空槽";
            case NO_RECIPE:
                return "无样板/无法解码";
            case MISMATCH:
                return "样板与机器不匹配";
            case NO_OUTPUT:
                return "缺输出";
            case DISABLED:
                return "已停用";
            case IDLE:
                return "就绪等料";
            case RUNNING:
                return "运行中";
            case WAITING:
                return "等待";
            case STARVED:
                return "缺料";
            case NO_POWER:
                return "缺电";
            case OVERLOAD:
                return "过载(防跳电)";
            default:
                return st.name();
        }
    }

    /** 构建每模块完整诊断文本（悬停机器槽显示，便于排查）。 */
    private void updateDiagnostics() {
        for (LineModule mod : mModules) {
            mod.bus.clientModuleDiag[mod.row] = buildModuleDiag(mod);
        }
    }

    private String buildModuleDiag(LineModule mod) {
        StringBuilder sb = new StringBuilder();
        ItemStack m = mod.bus.getStackInSlot(mod.bus.moduleSlot(mod.row));
        MachineRecognition.Result rec = MachineRecognition.validate(m);
        sb.append("§e机器: §f")
            .append(rec.machineName);
        if (rec.tier >= 0) sb.append(" §b(")
            .append(rec.tierName())
            .append(")");
        sb.append("\n§b状态: §f")
            .append(stateName(mod.state));
        if (mod.running) sb.append(" ")
            .append(mod.progress)
            .append("/")
            .append(mod.duration);
        if (!mod.matchOk()) {
            sb.append("\n§c无可用配方: ")
                .append(
                    mod.match == null ? "检查机器/样板"
                        : com.gtlinepack.common.machine.RecipeMatch.statusReason(mod.match.status));
            if (mod.bus.modulePool[mod.row] != null) {
                sb.append(" §e(手动池 " + mod.bus.modulePool[mod.row] + "，该池内无此样板配方，可切回自动)")
                    .toString();
            }
            return sb.toString();
        }
        if (mod.state == LineModule.State.NO_OUTPUT) {
            sb.append("\n§c")
                .append(mod.blockReason == null ? "缺输出" : mod.blockReason);
        }
        if (mod.match != null && mod.matchOk()) {
            sb.append("\n§b配方池: §f")
                .append(mod.match.mapId)
                .append(mod.bus.modulePool[mod.row] == null ? " §8(自动)" : " §8(手动切换)");
        }
        if (
            mod.special.mode != com.gtlinepack.common.machine.SpecialMachine.Mode.NONE || mod.special.runFluid != null
        ) {
            ItemStack tier = mod.bus.getStackInSlot(mod.bus.tierSlot(mod.row));
            sb.append("\n§b档位: §f")
                .append(mod.special.describe(tier));
            if (mod.special.runFluid != null) sb.append("\n§b运行消耗: §f")
                .append(mod.special.runFluidName())
                .append("（按批扣）");
        }
        gregtech.api.util.GTRecipe r = mod.match.recipe;
        int n = Math.max(1, mod.running ? mod.activeParallel : mod.parallel);
        sb.append("\n§b电力: §f")
            .append(mod.euPerTick)
            .append(" EU/t");
        if (mod.isMultiblock) sb.append(" §b超频")
            .append(mod.ocCount)
            .append(" 并行")
            .append(mod.running ? mod.activeParallel : mod.parallel);
        if (r.mInputs != null) {
            for (ItemStack in : r.mInputs) {
                if (in == null) continue;
                if (in.stackSize <= 0) {
                    sb.append("\n§b不消耗: §f")
                        .append(in.getDisplayName())
                        .append(" §b→ ")
                        .append(nonConsumedSource(mod, in));
                } else {
                    ItemStack need = in.copy();
                    need.stackSize = in.stackSize * n;
                    boolean ok = consumeInputItem(need, true);
                    sb.append("\n§b需物品: §f")
                        .append(in.getDisplayName())
                        .append(" x")
                        .append(need.stackSize)
                        .append(ok ? " §a✓" : " §c✗缺");
                }
            }
        }
        if (r.mFluidInputs != null) {
            for (FluidStack in : r.mFluidInputs) {
                if (in == null || in.amount <= 0) continue;
                FluidStack need = in.copy();
                need.amount = in.amount * n;
                boolean ok = consumeInputFluid(need, true);
                sb.append("\n§b需流体: §f")
                    .append(in.getLocalizedName())
                    .append(" ")
                    .append(need.amount)
                    .append("mB")
                    .append(ok ? " §a✓" : " §c✗缺");
            }
        }
        if (mod.state == LineModule.State.STARVED) sb.append("\n§c原因: ")
            .append(starveReason(mod));
        if (mod.state == LineModule.State.OVERLOAD) {
            sb.append("\n§6过载: 本模块需 ")
                .append(mod.euPerTick)
                .append(" EU/t, 当前总耗 ")
                .append(currentDraw)
                .append(", 上限 ")
                .append(maxEU);
        }
        if (mod.state == LineModule.State.NO_POWER) sb.append("\n§6缺电: 能源仓供电不足");
        sb.append("\n§b产物暂存: §f")
            .append(mod.holdItems.size())
            .append(" 物品 / ")
            .append(mod.holdFluids.size())
            .append(" 流体");
        return sb.toString();
    }

    private void updateDisplayStates() {
        for (LineModule mod : mModules) {
            int pct = mod.running && mod.duration > 0 ? mod.progress * 99 / mod.duration : 0;
            mod.bus.clientRuntimeState[mod.row] = mod.state.ordinal() * 100 + pct;
            mod.bus.clientModuleEUt[mod.row] = mod.euPerTick;
            mod.bus.clientPowerInfo[mod.row] = "§f耗电 §a" + mod.euPerTick + " §fEU/t §b超频" + mod.ocCount;
        }
    }

    /** 诊断：模块的电路配置 / 辅助槽 / 启用状态。 */
    private String moduleCfgDesc(LineModule mod) {
        ItemStack aux = mod.bus.getStackInSlot(mod.bus.auxSlot(mod.row));
        return " §7电路=" + mod.bus.moduleCircuit[mod.row]
            + " 辅助="
            + (aux == null ? "无" : aux.getDisplayName() + "@" + aux.getItemDamage() + "x" + aux.stackSize)
            + " 启用="
            + (mod.bus.moduleEnabled[mod.row] ? "Y" : "N");
    }

    /** 诊断：某不消耗输入由哪个优先级来源满足。 */
    private String nonConsumedSource(LineModule mod, ItemStack need) {
        boolean isCircuit = need.getItem() instanceof gregtech.common.items.ItemIntegratedCircuit;
        ItemStack aux = mod.bus.getStackInSlot(mod.bus.auxSlot(mod.row));
        if (aux != null && LineModule.itemMatches(aux, need)) return "辅助槽";
        int cfg = mod.bus.moduleCircuit[mod.row];
        if (isCircuit && cfg > 0 && cfg == need.getItemDamage()) return "电路配置" + cfg;
        for (MTEHatchInputBus hatch : mInputBusses) {
            if (hatch == null || !hatch.isValid()) continue;
            for (int i = 0; i < hatch.getSizeInventory(); i++) {
                ItemStack slot = hatch.getStackInSlot(i);
                if (slot != null && LineModule.itemMatches(slot, need)) return "输入总线";
            }
        }
        for (IDualInputHatch hatch : mDualInputHatches) {
            if (hatch == null) continue;
            java.util.Iterator<? extends IDualInputInventory> it = hatch.inventories();
            while (it.hasNext()) {
                ItemStack[] slots = it.next()
                    .getItemInputs();
                if (slots == null) continue;
                for (ItemStack slot : slots) {
                    if (slot != null && LineModule.itemMatches(slot, need)) return "双输入仓";
                }
            }
        }
        return isCircuit ? "自动兜底" : "缺!";
    }

    /** 诊断：返回该模块无法启动的第一个原因（输入/不消耗/流体/产物去处等）。 */
    private String starveReason(LineModule mod) {
        if (mod.blockReason != null && !mod.blockReason.isEmpty()) return mod.blockReason;
        if (!mod.matchOk()) return "无匹配配方";
        gregtech.api.util.GTRecipe r = mod.match.recipe;
        if (r.mInputs != null) {
            for (ItemStack in : r.mInputs) {
                if (in == null) continue;
                if (in.stackSize <= 0) {
                    if (!hasNonConsumed(mod, in))
                        return "缺不消耗物品:" + in.getDisplayName() + "(meta" + in.getItemDamage() + ")";
                } else if (!consumeInputItem(in, true)) {
                    return "缺物品:" + in.getDisplayName() + "x" + in.stackSize;
                }
            }
        }
        if (r.mFluidInputs != null) {
            for (FluidStack in : r.mFluidInputs) {
                if (in != null && in.amount > 0 && !consumeInputFluid(in, true)) {
                    return "缺流体:" + in.getLocalizedName()
                        + "["
                        + net.minecraftforge.fluids.FluidRegistry.getFluidName(in.getFluid())
                        + "]="
                        + in.amount;
                }
            }
        }
        return "无(应可启动)";
    }

    /** 调试：打印控制器流体侧状态（供 /gtlinepack dump 调用）。 */
    public void debugDumpFluid(net.minecraft.entity.player.EntityPlayerMP player) {
        player.addChatMessage(
            new net.minecraft.util.ChatComponentText(
                "§e[GTLP 流体] 输入仓=" + mInputHatches.size()
                    + " 双输入仓="
                    + mDualInputHatches.size()
                    + " 出液仓="
                    + mOutputHatches.size()
                    + "(ME"
                    + mOutputHatches.stream()
                        .filter(h -> h instanceof gregtech.common.tileentities.machines.outputme.MTEHatchOutputME)
                        .count()
                    + ") 出总线="
                    + mOutputBusses.size()
                    + "(ME"
                    + mOutputBusses.stream()
                        .filter(h -> h instanceof gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME)
                        .count()
                    + ")"
                    + " 模块="
                    + mModules.size()));
        StringBuilder csb = new StringBuilder("§d缓存内容:");
        int cn = 0;
        for (MTEHatchLinePackCache c : mFluidCaches) {
            for (FluidStack cf : c.fluidContents()) {
                csb.append(" §f")
                    .append(cf.getLocalizedName())
                    .append('=')
                    .append(cf.amount);
                if (++cn >= 6) break;
            }
            if (cn >= 6) break;
        }
        if (cn == 0) csb.append(" §8液空");
        cn = 0;
        for (MTEHatchLinePackCache c : mItemCaches) {
            for (ItemStack ci : c.itemContents()) {
                csb.append(" §f")
                    .append(ci.stackSize)
                    .append('x')
                    .append(ci.getDisplayName());
                if (++cn >= 5) break;
            }
            if (cn >= 5) break;
        }
        if (cn == 0) csb.append(" §8物空");
        player.addChatMessage(new net.minecraft.util.ChatComponentText(csb.toString()));
        try {
            java.util.ArrayList<net.minecraftforge.fluids.FluidStack> fluids = getStoredFluids();
            StringBuilder sb = new StringBuilder("§7仓内流体:");
            int n = 0;
            for (net.minecraftforge.fluids.FluidStack f : fluids) {
                if (f == null || f.amount <= 0) continue;
                long real = f.amount;
                try {
                    real = depleteInputQuantity(
                        new net.minecraftforge.fluids.FluidStack(f.getFluid(), Integer.MAX_VALUE),
                        true);
                } catch (Throwable ignored) {}
                sb.append(" §f")
                    .append(f.getLocalizedName())
                    .append("[")
                    .append(net.minecraftforge.fluids.FluidRegistry.getFluidName(f.getFluid()))
                    .append("]=")
                    .append(real)
                    .append("mB");
                if (++n >= 8) break;
            }
            if (n == 0) sb.append(" §8无");
            player.addChatMessage(new net.minecraft.util.ChatComponentText(sb.toString()));
        } catch (Throwable t) {
            player.addChatMessage(new net.minecraft.util.ChatComponentText("§cgetStoredFluids 异常: " + t));
        }
        try {
            StringBuilder ib = new StringBuilder("§7输入物品(ME感知):");
            int n = 0;
            for (ItemStack s : getStoredInputs()) {
                if (s == null || s.stackSize <= 0) continue;
                ib.append(" §f")
                    .append(s.stackSize)
                    .append('x')
                    .append(s.getDisplayName());
                if (++n >= 8) break;
            }
            if (n == 0) ib.append(" §8无");
            player.addChatMessage(new net.minecraft.util.ChatComponentText(ib.toString()));
        } catch (Throwable t) {
            player.addChatMessage(new net.minecraft.util.ChatComponentText("§cgetStoredInputs 异常: " + t));
        }
        int row = 0;
        for (LineModule mod : mModules) {
            row++;
            if (!mod.matchOk()) {
                continue;
            }
            StringBuilder st = new StringBuilder(
                "§7序" + row
                    + "(层"
                    + mod.level
                    + ") §f"
                    + mod.state
                    + (mod.running ? " " + mod.progress + "/" + mod.duration : "")
                    + " §ehold:"
                    + mod.holdItems.size()
                    + "i/"
                    + mod.holdFluids.size()
                    + "f"
                    + moduleCfgDesc(mod)
                    + " §7需:");
            if (mod.match.recipe.mFluidInputs != null) {
                for (net.minecraftforge.fluids.FluidStack in : mod.match.recipe.mFluidInputs) {
                    if (in == null || in.amount <= 0) continue;
                    boolean ok;
                    try {
                        ok = consumeInputFluid(in, true);
                    } catch (Throwable t) {
                        ok = false;
                    }
                    st.append(" §f")
                        .append(in.getLocalizedName())
                        .append("[")
                        .append(net.minecraftforge.fluids.FluidRegistry.getFluidName(in.getFluid()))
                        .append("]")
                        .append("=")
                        .append(in.amount)
                        .append(ok ? "§a✓" : "§c✗");
                    if (!ok) {
                        int ca = 0;
                        for (MTEHatchLinePackCache c2 : mFluidCaches) {
                            ca += c2.countFluid(in.getFluid());
                        }
                        int ga = 0;
                        try {
                            for (FluidStack st2 : getStoredFluids()) {
                                if (sameFluid(st2, in.getFluid())) ga += st2.amount;
                            }
                        } catch (Throwable ignored) {}
                        st.append("§8(缓存")
                            .append(ca)
                            .append("/输入")
                            .append(ga)
                            .append(')');
                    }
                }
            }
            int itemIn = mod.match.recipe.mInputs == null ? 0 : mod.match.recipe.mInputs.length;
            st.append(" §7物品入=")
                .append(itemIn);
            if (mod.match.recipe.mInputs != null) {
                StringBuilder nc = new StringBuilder();
                for (ItemStack in : mod.match.recipe.mInputs) {
                    if (in == null || in.stackSize > 0) continue;
                    nc.append(" §f")
                        .append(in.getDisplayName())
                        .append("(meta")
                        .append(in.getItemDamage())
                        .append(")→")
                        .append(nonConsumedSource(mod, in));
                }
                if (nc.length() > 0) st.append(" §7不消耗:")
                    .append(nc);
            }
            if (mod.state == LineModule.State.STARVED || mod.state == LineModule.State.NO_POWER) {
                st.append(" §c原因:")
                    .append(starveReason(mod));
            }
            if (mod.state == LineModule.State.NO_OUTPUT) {
                st.append(" §c原因:")
                    .append(mod.blockReason == null ? "缺输出" : mod.blockReason);
            }
            if (mod.match.recipe.mFluidOutputs != null && mod.match.recipe.mFluidOutputs.length > 0) {
                st.append(" §7出液:");
                int n = 0;
                for (net.minecraftforge.fluids.FluidStack out : mod.match.recipe.mFluidOutputs) {
                    if (out == null || out.amount <= 0) continue;
                    st.append(" §b")
                        .append(out.getLocalizedName())
                        .append("=")
                        .append(out.amount);
                    if (++n >= 6) break;
                }
            }
            player.addChatMessage(new net.minecraft.util.ChatComponentText(st.toString()));
        }
    }

    /** 扣电：常规能源仓（够才扣，避免部分扣除浪费）→ 稀有能量仓（GT 合并扣）。 */
    private boolean drainLinePower(long eu) {
        if (eu <= 0) return true;
        // 普通仓先扣其存量(不浪费)，剩余交给稀有仓(多A/无线/激光，GT合并扣)
        long normalAvail = 0;
        for (MTEHatchEnergy hatch : mEnergyHatches) {
            if (hatch == null || !hatch.isValid() || hatch.getBaseMetaTileEntity() == null) continue;
            normalAvail += hatch.getBaseMetaTileEntity()
                .getStoredEU();
        }
        long fromNormal = Math.min(eu, normalAvail);
        if (fromNormal > 0) drainEnergyInput(fromNormal);
        long rem = eu - fromNormal;
        if (rem <= 0) return true;
        return ExoticEnergyInputHelper.drainEnergy(rem, mExoticEnergyHatches);
    }

    /** 物品消耗：GT 常规路径（输入总线/输入仓）→ 双输入仓（可编程大仓）兜底。 */
    private boolean consumeInputItem(ItemStack need, boolean simulate) {
        if (need == null || need.stackSize <= 0) return true;
        // 缓存仓最先（GT 不认识自定义缓存）
        ItemStack rem = need.copy();
        for (MTEHatchLinePackCache cache : mItemCaches) {
            if (rem.stackSize <= 0) break;
            rem.stackSize -= cache.extractItem(rem, simulate);
        }
        if (rem.stackSize <= 0) return true;
        // GT 原生 depleteInput：普通总线/ME存储总线(extracted)/流体单元，与原版控制器同路径
        if (depleteInput(rem, simulate)) return true;
        // 双输入仓兜底
        int remaining = rem.stackSize;
        for (IDualInputHatch hatch : mDualInputHatches) {
            if (remaining <= 0) break;
            if (hatch == null) continue;
            java.util.Iterator<? extends IDualInputInventory> it = hatch.inventories();
            while (it.hasNext() && remaining > 0) {
                ItemStack[] slots = it.next()
                    .getItemInputs();
                if (slots == null) continue;
                for (ItemStack slot : slots) {
                    if (slot == null || !GTUtility.areStacksEqual(need, slot)) continue;
                    int take = Math.min(remaining, slot.stackSize);
                    if (!simulate) slot.stackSize -= take;
                    remaining -= take;
                    if (remaining <= 0) break;
                }
            }
        }
        return remaining <= 0;
    }

    /** 流体相等：identity 或注册名相同（兼容同名不同 Fluid 实例）。 */
    private static boolean sameFluid(net.minecraftforge.fluids.FluidStack a, net.minecraftforge.fluids.Fluid b) {
        if (a == null || a.getFluid() == null || b == null) return false;
        return a.getFluid() == b || a.getFluid()
            .getName()
            .equals(b.getName());
    }

    private boolean consumeInputFluid(FluidStack need, boolean simulate) {
        if (need == null || need.amount <= 0) return true;
        // ── 可用量合计：流体缓存仓 + GT 输入（getStoredFluids 含 ME 输入仓）+ 双输入仓 ──
        int cacheAvail = 0;
        for (MTEHatchLinePackCache cache : mFluidCaches) {
            cacheAvail += cache.countFluid(need.getFluid());
        }
        int gtAvail = 0;
        try {
            gtAvail = depleteInputQuantity(new FluidStack(need.getFluid(), Integer.MAX_VALUE), true);
        } catch (Throwable ignored) {}
        int dualAvail = 0;
        for (IDualInputHatch hatch : mDualInputHatches) {
            if (hatch == null || !hatch.supportsFluids()) continue;
            java.util.Iterator<? extends IDualInputInventory> it = hatch.inventories();
            while (it.hasNext()) {
                FluidStack[] fs = it.next()
                    .getFluidInputs();
                if (fs == null) continue;
                for (FluidStack f : fs) {
                    if (sameFluid(f, need.getFluid())) dualAvail += f.amount;
                }
            }
        }
        int available = cacheAvail + gtAvail + dualAvail;
        if (available < need.amount) return false;
        if (simulate) return true;
        // ── 执行：缓存最先 → GT 输入（depleteInput 原生支持 ME/普通罐跨罐）→ 双输入仓 ──
        int remaining = need.amount;
        for (MTEHatchLinePackCache cache : mFluidCaches) {
            if (remaining <= 0) break;
            remaining -= cache.drainFluid(need.getFluid(), remaining, true);
        }
        if (remaining > 0) {
            // GT 原生 depleteInputQuantity：ME 输入仓/普通罐跨罐累计（getTankInfo 对 ME 只返回1mB占位）
            try {
                remaining -= depleteInputQuantity(new FluidStack(need.getFluid(), remaining), false);
            } catch (Throwable ignored) {}
        }
        if (remaining > 0) {
            for (IDualInputHatch hatch : mDualInputHatches) {
                if (remaining <= 0) break;
                if (hatch == null || !hatch.supportsFluids()) continue;
                java.util.Iterator<? extends IDualInputInventory> it = hatch.inventories();
                while (it.hasNext() && remaining > 0) {
                    FluidStack[] fs = it.next()
                        .getFluidInputs();
                    if (fs == null) continue;
                    for (FluidStack f : fs) {
                        if (f == null || f.amount <= 0 || f.getFluid() != need.getFluid()) continue;
                        int take = Math.min(remaining, f.amount);
                        f.amount -= take;
                        remaining -= take;
                        if (remaining <= 0) break;
                    }
                }
            }
        }
        return remaining <= 0;
    }

    private void syncModules(World world) {
        // 结构内模块仓数量 = 模块上限；每 (bus,row) 一个模块，对象保持稳定
        int want = 0;
        for (MTEHatchLinePackBus b : mModuleBuses) want += b.moduleCount;
        if (mModules.size() != want) {
            mModules.clear();
            for (MTEHatchLinePackBus bus : mModuleBuses) {
                for (int row = 0; row < bus.moduleCount; row++) {
                    mModules.add(new LineModule(bus, row));
                }
            }
            mLevelsDirty = true;
            return;
        }
        for (LineModule mod : mModules) {
            if (mod.refreshConfig(world)) mLevelsDirty = true;
            if (!mod.matchOk() && mod.running) mod.stop();
        }
    }

    /** 拓扑层级：只吃外部原料的模块 = 0；有上游产物的 = 上游最大层 + 1。 */
    private void computeLevels() {
        for (LineModule mod : mModules) mod.level = 0;
        boolean changed = true;
        int guard = mModules.size() + 2;
        while (changed && guard-- > 0) {
            changed = false;
            for (LineModule mod : mModules) {
                if (!mod.matchOk()) continue;
                int level = mod.level;
                for (LineModule producer : mModules) {
                    if (producer == mod || !producer.matchOk() || producer.level >= mod.level + 1000) continue;
                    if (feeds(mod, producer)) {
                        int cand = producer.level + 1;
                        if (cand > level) {
                            level = Math.min(cand, mModules.size());
                            changed = true;
                        }
                    }
                }
                mod.level = level;
            }
        }
        // 按层级排序一次（开始尝试时用）
        mModules.sort(Comparator.comparingInt(m -> m.level));
    }

    /** producer 的产物是否被 consumer 需要（任意一个输入匹配）。 */
    private static boolean feeds(LineModule consumer, LineModule producer) {
        gregtech.api.util.GTRecipe need = consumer.match.recipe;
        gregtech.api.util.GTRecipe give = producer.match.recipe;
        if (need == null || give == null) return false;
        if (need.mInputs != null && give.mOutputs != null) {
            for (ItemStack out : give.mOutputs) {
                if (out == null) continue;
                for (ItemStack in : need.mInputs) {
                    if (in != null && LineModule.itemMatches(out, in)) return true;
                }
            }
        }
        if (need.mFluidInputs != null && give.mFluidOutputs != null) {
            for (FluidStack out : give.mFluidOutputs) {
                if (out == null) continue;
                for (FluidStack in : need.mFluidInputs) {
                    if (in != null && in.getFluid() == out.getFluid()) return true;
                }
            }
        }
        return false;
    }

    /** 推进运行中的模块；完成时产物入 hold。返回是否仍运行。 */
    // ════════════════ 整批调度（一次性算完整条链） ════════════════

    /** 推进当前批次；返回是否仍在批次中。批次原子性：要么整批跑完，要么整批停。 */
    private boolean tickBatch(int rate) {
        boolean broken = false;
        for (BatchSlot s : batchSlots) {
            if (!s.done && !s.mod.running) broken = true;
        }
        if (broken) { // 中途配置变化 / 失型 → 整批取消，下 tick 重新规划
            cancelBatch();
            return false;
        }
        java.util.List<BatchSlot> active = new java.util.ArrayList<>();
        for (BatchSlot s : batchSlots) if (!s.done && s.mod.running) active.add(s);
        if (active.isEmpty()) {
            finishBatch();
            return false;
        }
        long need = 0;
        for (BatchSlot s : active) need += s.euPerTick;
        if (need > 0 && availablePower() < need) { // 电力不足：整批一起暂停
            for (BatchSlot s : active) s.mod.state = LineModule.State.NO_POWER;
            return true;
        }
        for (BatchSlot s : active) {
            if (s.euPerTick > 0) drainLinePower(s.euPerTick);
            s.mod.state = LineModule.State.RUNNING;
            s.mod.progress += rate;
        }
        batchProgress += rate;
        for (BatchSlot s : active) if (s.mod.progress >= s.mod.duration) completeSlot(s);
        if (batchProgress >= batchDuration) {
            finishBatch();
            return false;
        }
        return true;
    }

    /** 本批某模块跑完：只路由「未被下游同批虚拟消费」的产物。 */
    private void completeSlot(BatchSlot s) {
        gregtech.api.util.GTRecipe r = s.mod.match.recipe;
        for (ItemStack it : s.netItems) addHoldItem(s.mod, it, it.stackSize);
        for (FluidStack f : s.netFluids) addHoldFluid(s.mod, f, f.amount);
        // 概率产物：本批按「每批 roll 一次 × 并行」结算（不进同批直供池）
        if (r != null && r.mOutputs != null) {
            for (int oi = 0; oi < r.mOutputs.length; oi++) {
                ItemStack out = r.mOutputs[oi];
                if (out == null || out.stackSize <= 0) continue;
                int chance = chanceAt(r, oi);
                if (chance >= 10000) continue; // 确定性产物已在 netItems
                if (chance > 0 && mRandom.nextInt(10000) >= chance) continue;
                addHoldItem(s.mod, out, (long) out.stackSize * s.n);
            }
        }
        s.mod.stop();
        s.mod.state = LineModule.State.IDLE;
        s.done = true;
    }

    private void finishBatch() {
        batchActive = false;
        batchProgress = 0;
        batchDuration = 0;
        batchSlots.clear();
        planRealItems.clear();
        planRealFluids.clear();
    }

    private void cancelBatch() {
        for (BatchSlot s : batchSlots) {
            s.mod.stop();
            s.mod.state = LineModule.State.IDLE;
            s.done = true;
        }
        finishBatch();
    }

    /** 实际可扣的总电量（普通仓存量 + 稀有仓存量）。 */
    private long availablePower() {
        long sum = 0;
        for (MTEHatchEnergy h : mEnergyHatches) {
            if (h == null || !h.isValid() || h.getBaseMetaTileEntity() == null) continue;
            sum += h.getBaseMetaTileEntity()
                .getStoredEU();
        }
        for (gregtech.api.metatileentity.implementations.MTEHatch h : mExoticEnergyHatches) {
            if (h == null || !h.isValid() || h.getBaseMetaTileEntity() == null) continue;
            sum += h.getBaseMetaTileEntity()
                .getStoredEU();
        }
        return sum;
    }

    private static void addHoldItem(LineModule mod, ItemStack proto, long amount) {
        if (proto == null || amount <= 0) return;
        int max = Math.max(1, proto.getMaxStackSize());
        long left = amount;
        while (left > 0) {
            ItemStack c = proto.copy();
            c.stackSize = (int) Math.min(max, left);
            mod.holdItems.add(c);
            left -= c.stackSize;
        }
    }

    private static void addHoldFluid(LineModule mod, FluidStack proto, long amount) {
        if (proto == null || amount <= 0) return;
        FluidStack c = proto.copy();
        c.amount = (int) Math.min(Integer.MAX_VALUE, amount);
        mod.holdFluids.add(c);
    }

    // ── 同批虚拟供给池（上游产物，供下游同批直接吃） ──

    private static long virtAmount(java.util.List<BatchSlot> plan, ItemStack want) {
        long t = 0;
        for (BatchSlot s : plan)
            for (ItemStack e : s.netItems) if (e != null && LineModule.itemMatches(e, want)) t += e.stackSize;
        return t;
    }

    private static long virtAmountFluid(java.util.List<BatchSlot> plan, FluidStack want) {
        long t = 0;
        for (BatchSlot s : plan) {
            for (FluidStack e : s.netFluids) if (e != null && want.getFluid() == e.getFluid()) t += e.amount;
        }
        return t;
    }

    private static long takeVirt(java.util.List<BatchSlot> plan, ItemStack want, long amount) {
        long got = 0;
        for (BatchSlot s : plan) {
            for (int i = 0; i < s.netItems.size() && got < amount; i++) {
                ItemStack e = s.netItems.get(i);
                if (e == null || !LineModule.itemMatches(e, want)) continue;
                long take = Math.min(amount - got, e.stackSize);
                e.stackSize -= (int) take;
                got += take;
                if (e.stackSize <= 0) {
                    s.netItems.remove(i);
                    i--;
                }
            }
            if (got >= amount) break;
        }
        return got;
    }

    private static long takeVirtFluid(java.util.List<BatchSlot> plan, FluidStack want, long amount) {
        long got = 0;
        for (BatchSlot s : plan) {
            for (int i = 0; i < s.netFluids.size() && got < amount; i++) {
                FluidStack e = s.netFluids.get(i);
                if (e == null || want.getFluid() != e.getFluid()) continue;
                long take = Math.min(amount - got, e.amount);
                e.amount -= (int) take;
                got += take;
                if (e.amount <= 0) {
                    s.netFluids.remove(i);
                    i--;
                }
            }
            if (got >= amount) break;
        }
        return got;
    }

    private long plannedRealItem(ItemStack s) {
        long t = 0;
        for (ItemStack p : planRealItems) if (p != null && LineModule.itemMatches(p, s)) t += p.stackSize;
        return t;
    }

    private long plannedRealFluid(FluidStack s) {
        long t = 0;
        for (FluidStack p : planRealFluids) if (p != null && s.getFluid() == p.getFluid()) t += p.amount;
        return t;
    }

    private void addPlannedRealItem(ItemStack s, long amt) {
        ItemStack c = s.copy();
        c.stackSize = (int) Math.min(Integer.MAX_VALUE, amt);
        planRealItems.add(c);
    }

    private void addPlannedRealFluid(FluidStack s, long amt) {
        FluidStack c = s.copy();
        c.amount = (int) Math.min(Integer.MAX_VALUE, amt);
        planRealFluids.add(c);
    }

    /** 配方第 idx 个输出的概率（10000 = 100%）。 */
    private static int chanceAt(gregtech.api.util.GTRecipe r, int idx) {
        try {
            if (r.mOutputChances != null && idx >= 0 && idx < r.mOutputChances.length) {
                return r.mOutputChances[idx];
            }
        } catch (Throwable ignored) {}
        return 10000;
    }

    private void markBatchStarved(LineModule mod, String reason) {
        mod.state = LineModule.State.STARVED;
        mod.blockReason = reason;
    }

    private String missingOutputDest(gregtech.api.util.GTRecipe r) {
        boolean itemOut = false;
        if (r.mOutputs != null) for (ItemStack o : r.mOutputs) if (o != null) itemOut = true;
        boolean fluidOut = false;
        if (r.mFluidOutputs != null) {
            for (FluidStack o : r.mFluidOutputs) if (o != null && o.amount > 0) fluidOut = true;
        }
        if (itemOut && mOutputBusses.isEmpty() && mItemCaches.isEmpty()) return "缺输出: 无物品输出总线/缓存仓";
        if (fluidOut && mOutputHatches.isEmpty() && mFluidCaches.isEmpty()) return "缺输出: 无流体输出仓/缓存仓";
        return null;
    }

    private long countAvailableItem(ItemStack per) {
        long t = 0;
        for (MTEHatchLinePackCache cache : mItemCaches) t += cache.countItem(per);
        for (ItemStack slot : getStoredInputs()) {
            if (slot != null && GTUtility.areStacksEqual(per, slot)) t += slot.stackSize;
        }
        for (IDualInputHatch hatch : mDualInputHatches) {
            if (hatch == null) continue;
            java.util.Iterator<? extends IDualInputInventory> it = hatch.inventories();
            while (it.hasNext()) {
                ItemStack[] slots = it.next()
                    .getItemInputs();
                if (slots == null) continue;
                for (ItemStack slot : slots) {
                    if (slot != null && GTUtility.areStacksEqual(per, slot)) t += slot.stackSize;
                }
            }
        }
        return t;
    }

    private long countAvailableFluid(net.minecraftforge.fluids.Fluid f) {
        long t = 0;
        for (MTEHatchLinePackCache cache : mFluidCaches) t += cache.countFluid(f);
        try {
            t += depleteInputQuantity(new net.minecraftforge.fluids.FluidStack(f, Integer.MAX_VALUE), true);
        } catch (Throwable ignored) {}
        for (IDualInputHatch hatch : mDualInputHatches) {
            if (hatch == null || !hatch.supportsFluids()) continue;
            java.util.Iterator<? extends IDualInputInventory> it = hatch.inventories();
            while (it.hasNext()) {
                FluidStack[] fs = it.next()
                    .getFluidInputs();
                if (fs == null) continue;
                for (FluidStack x : fs) {
                    if (sameFluid(x, f)) t += x.amount;
                }
            }
        }
        return t;
    }

    /** 一次性规划整批：按拓扑层级模拟，外部库存 + 同批上游产物全部满足才启动。 */
    private boolean planAndStartBatch() {
        java.util.List<BatchSlot> plan = new java.util.ArrayList<>();
        planRealItems.clear();
        planRealFluids.clear();
        long totalEu = 0;
        int maxDur = 0;

        for (LineModule mod : mModules) {
            if (mod.state == LineModule.State.DISABLED) continue;
            if (!mod.matchOk() || !mod.holdEmpty()) continue;
            gregtech.api.util.GTRecipe r = mod.match.recipe;
            if (r == null) continue;
            // 不消耗输入（模具 / 电路）：整批硬前提
            if (r.mInputs != null) {
                for (ItemStack in : r.mInputs) {
                    if (in == null || in.stackSize > 0) continue;
                    if (!hasNonConsumed(mod, in)) {
                        markBatchStarved(mod, "缺不消耗输入: " + in.getDisplayName());
                        return false;
                    }
                }
            }
            int capN = Math.min(Math.max(1, mod.parallel), mod.special.parallelCap(mod.tierValue));
            int n = capN;
            if (r.mInputs != null) {
                for (ItemStack in : r.mInputs) {
                    if (in == null || in.stackSize <= 0) continue;
                    long avail = virtAmount(plan, in) + Math.max(0, countAvailableItem(in) - plannedRealItem(in));
                    n = (int) Math.min((long) n, avail / in.stackSize);
                }
            }
            if (r.mFluidInputs != null) {
                for (FluidStack in : r.mFluidInputs) {
                    if (in == null || in.amount <= 0) continue;
                    long avail = virtAmountFluid(plan, in)
                        + Math.max(0, countAvailableFluid(in.getFluid()) - plannedRealFluid(in));
                    n = (int) Math.min((long) n, avail / in.amount);
                }
            }
            if (n < 1) {
                markBatchStarved(mod, "缺料（整批需全部齐备）");
                return false;
            }
            int dur = mod.duration > 0 ? mod.duration : Math.max(1, r.mDuration);
            int runAmt = mod.special.runFluidAmountFor(dur);
            if (runAmt > 0) {
                FluidStack runNeed = new FluidStack(mod.special.runFluid, runAmt);
                long avail = virtAmountFluid(plan, runNeed)
                    + Math.max(0, countAvailableFluid(runNeed.getFluid()) - plannedRealFluid(runNeed));
                if (avail < runAmt) {
                    markBatchStarved(mod, "缺运行液: " + mod.special.runFluidName() + "×" + runAmt + "mB");
                    return false;
                }
            }
            BatchSlot slot = new BatchSlot(mod, n, mod.euPerTickBase * n, dur);
            // 输入分配：先吃同批上游产物，再吃外部库存
            if (r.mInputs != null) {
                for (ItemStack in : r.mInputs) {
                    if (in == null || in.stackSize <= 0) continue;
                    long need = (long) in.stackSize * n;
                    long virt = takeVirt(plan, in, need);
                    long rem = need - virt;
                    if (rem > 0) {
                        ItemStack real = in.copy();
                        real.stackSize = (int) Math.min(Integer.MAX_VALUE, rem);
                        slot.realItems.add(real);
                        addPlannedRealItem(in, rem);
                    }
                }
            }
            if (r.mFluidInputs != null) {
                for (FluidStack in : r.mFluidInputs) {
                    if (in == null || in.amount <= 0) continue;
                    long need = (long) in.amount * n;
                    long virt = takeVirtFluid(plan, in, need);
                    long rem = need - virt;
                    if (rem > 0) {
                        FluidStack real = in.copy();
                        real.amount = (int) Math.min(Integer.MAX_VALUE, rem);
                        slot.realFluids.add(real);
                        addPlannedRealFluid(in, rem);
                    }
                }
            }
            if (runAmt > 0) {
                FluidStack runNeed = new FluidStack(mod.special.runFluid, runAmt);
                long virt = takeVirtFluid(plan, runNeed, runAmt);
                long rem = runAmt - virt;
                if (rem > 0) {
                    FluidStack real = runNeed.copy();
                    real.amount = (int) rem;
                    slot.realFluids.add(real);
                    addPlannedRealFluid(runNeed, rem);
                }
            }
            // 确定性产物 → 同批虚拟供给池；概率产物完成后单独 roll
            if (r.mOutputs != null) {
                for (int oi = 0; oi < r.mOutputs.length; oi++) {
                    ItemStack out = r.mOutputs[oi];
                    if (out == null || out.stackSize <= 0) continue;
                    if (chanceAt(r, oi) < 10000) continue;
                    ItemStack p = out.copy();
                    p.stackSize = (int) Math.min(Integer.MAX_VALUE, (long) out.stackSize * n);
                    slot.netItems.add(p);
                }
            }
            if (r.mFluidOutputs != null) {
                for (FluidStack out : r.mFluidOutputs) {
                    if (out == null || out.amount <= 0) continue;
                    FluidStack p = out.copy();
                    p.amount = (int) Math.min(Integer.MAX_VALUE, (long) out.amount * n);
                    slot.netFluids.add(p);
                }
            }
            plan.add(slot);
            totalEu += slot.euPerTick;
            maxDur = Math.max(maxDur, dur);
        }

        if (plan.isEmpty()) return false;
        // 电力：整批总耗电必须一次满足
        if (maxEU > 0 && totalEu > maxEU) {
            for (BatchSlot s : plan) {
                s.mod.state = LineModule.State.OVERLOAD;
                s.mod.blockReason = "整批需 " + totalEu + " EU/t，供电上限 " + maxEU + " EU/t";
            }
            return false;
        }
        // 产物去处：只校验本批最终净产物（链内已被下游吃掉的不需要出口）
        for (BatchSlot s : plan) {
            if (!s.netItems.isEmpty() && mOutputBusses.isEmpty() && mItemCaches.isEmpty()) {
                s.mod.state = LineModule.State.NO_OUTPUT;
                s.mod.blockReason = "缺输出: 无物品输出总线/缓存仓";
                return false;
            }
            if (!s.netFluids.isEmpty() && mOutputHatches.isEmpty() && mFluidCaches.isEmpty()) {
                s.mod.state = LineModule.State.NO_OUTPUT;
                s.mod.blockReason = "缺输出: 无流体输出仓/缓存仓";
                return false;
            }
        }
        // 执行：只扣外部部分（同批上游产物不落仓、不重复扣）
        boolean consumed = false;
        for (BatchSlot s : plan) {
            for (ItemStack it : s.realItems) if (consumeInputItem(it, false)) consumed = true;
            for (FluidStack f : s.realFluids) if (consumeInputFluid(f, false)) consumed = true;
        }
        for (BatchSlot s : plan) {
            s.mod.running = true;
            s.mod.progress = 0;
            s.mod.duration = s.duration;
            s.mod.activeParallel = s.n;
            s.mod.euPerTick = s.euPerTick;
            s.mod.blockReason = null;
            s.mod.state = LineModule.State.RUNNING;
        }
        batchSlots.clear();
        batchSlots.addAll(plan);
        batchActive = true;
        batchProgress = 0;
        batchDuration = Math.max(1, maxDur);
        return consumed;
    }

    private boolean hasNonConsumed(LineModule mod, ItemStack need) {
        boolean isCircuit = need.getItem() instanceof gregtech.common.items.ItemIntegratedCircuit;
        // 优先级 1：本模块「不消耗物品辅助槽」里的实体物品（该机器指定位置）
        ItemStack aux = mod.bus.getStackInSlot(mod.bus.auxSlot(mod.row));
        if (aux != null && LineModule.itemMatches(aux, need)) return true;
        // 优先级 2：本模块「电路配置号」（该机器指定的电路板）
        int cfg = mod.bus.moduleCircuit[mod.row];
        if (isCircuit && cfg > 0 && cfg == need.getItemDamage()) return true;
        // 优先级 3：共享输入总线 / 双输入仓里的实体物品
        for (MTEHatchInputBus hatch : mInputBusses) {
            if (hatch == null || !hatch.isValid()) continue;
            for (int i = 0; i < hatch.getSizeInventory(); i++) {
                ItemStack slot = hatch.getStackInSlot(i);
                if (slot != null && LineModule.itemMatches(slot, need)) return true;
            }
        }
        for (IDualInputHatch hatch : mDualInputHatches) {
            if (hatch == null) continue;
            java.util.Iterator<? extends IDualInputInventory> it = hatch.inventories();
            while (it.hasNext()) {
                ItemStack[] slots = it.next()
                    .getItemInputs();
                if (slots == null) continue;
                for (ItemStack slot : slots) {
                    if (slot != null && LineModule.itemMatches(slot, need)) return true;
                }
            }
        }
        // 兜底：mod 自行决断——电路类不消耗输入自动满足（配方已精确匹配、电路不消耗）；
        // 模具等非电路物品仍必须有实体，不自动凭空生成。
        return isCircuit;
    }

    /** 把 hold 产物路由：下游需要的 → 输入总线池；其余 → 输出总线。 */
    /** 配置变更（取机器/换样板/停用）时释放模块暂存：尽力路由（缓存→总线池→输出口），余量丢弃。 */
    public void releaseHold(LineModule mod) {
        if (mod.holdEmpty()) return;
        for (int i = mod.holdItems.size() - 1; i >= 0; i--) {
            ItemStack stack = mod.holdItems.get(i);
            if (stack == null || stack.stackSize <= 0) {
                mod.holdItems.remove(i);
                continue;
            }
            for (MTEHatchLinePackCache cache : mItemCaches) {
                if (stack.stackSize <= 0) break;
                cache.insertItem(stack, false);
            }
            if (stack.stackSize > 0) insertIntoBusPools(mInputBusses, stack, false);
            if (stack.stackSize > 0) insertIntoBusPools(mOutputBusses, stack, false);
            mod.holdItems.remove(i); // 余量丢弃（配方已不存在，暂存无归属）
        }
        for (int i = mod.holdFluids.size() - 1; i >= 0; i--) {
            FluidStack fluid = mod.holdFluids.get(i);
            if (fluid == null || fluid.amount <= 0) {
                mod.holdFluids.remove(i);
                continue;
            }
            for (MTEHatchLinePackCache cache : mFluidCaches) {
                if (fluid.amount <= 0) break;
                cache.insertFluid(fluid, false);
            }
            if (fluid.amount > 0) fillFluidInto(mInputHatches, fluid);
            if (fluid.amount > 0) fillFluidInto(mOutputHatches, fluid);
            mod.holdFluids.remove(i);
        }
        mod.blockReason = null;
    }

    private void flushHold() {
        for (LineModule mod : mModules) {
            flushItems(mod);
            flushFluids(mod);
            // 产物排不掉 → 明确标注原因（不再停留在"就绪"）
            if (!mod.holdEmpty() && !mod.running && mod.matchOk()) {
                String hr = holdBlockReason(mod);
                if (hr != null) {
                    mod.state = LineModule.State.NO_OUTPUT;
                    mod.blockReason = hr;
                }
            }
        }
    }

    private String holdBlockReason(LineModule mod) {
        boolean itemStuck = !mod.holdItems.isEmpty();
        boolean fluidStuck = !mod.holdFluids.isEmpty();
        boolean noItemDest = mOutputBusses.isEmpty() && mItemCaches.isEmpty() && mInputBusses.isEmpty();
        boolean noFluidDest = mOutputHatches.isEmpty() && mFluidCaches.isEmpty();
        if (itemStuck && noItemDest) return "缺输出: 产物滞留，无物品输出总线/缓存";
        if (fluidStuck && noFluidDest) return "缺输出: 产物滞留，无流体输出仓/缓存";
        if (itemStuck) return "产物滞留: 输出口已满，等待下游取走";
        if (fluidStuck) return "流体滞留: 输出罐已满，等待下游取走";
        return null;
    }

    private void flushItems(LineModule mod) {
        for (int i = mod.holdItems.size() - 1; i >= 0; i--) {
            ItemStack stack = mod.holdItems.get(i);
            boolean wanted = hasDownstreamNeed(stack);
            if (wanted && !mItemCaches.isEmpty()) {
                for (MTEHatchLinePackCache cache : mItemCaches) {
                    if (stack.stackSize <= 0) break;
                    cache.insertItem(stack, false);
                }
                if (stack.stackSize <= 0) {
                    mod.holdItems.remove(i);
                    continue;
                }
            }
            if (wanted && insertIntoBusPools(mInputBusses, stack, false)) {
                mod.holdItems.remove(i);
                continue;
            }
            if (insertIntoBusPools(mOutputBusses, stack, false)) {
                mod.holdItems.remove(i);
                continue;
            }
            if (!wanted && mOutputBusses.isEmpty() && mInputBusses.isEmpty()) {
                mod.holdItems.remove(i);
            }
        }
    }

    private void flushFluids(LineModule mod) {
        for (int i = mod.holdFluids.size() - 1; i >= 0; i--) {
            FluidStack fluid = mod.holdFluids.get(i);
            boolean wanted = hasDownstreamFluidNeed(fluid);
            if (wanted && !mFluidCaches.isEmpty()) {
                for (MTEHatchLinePackCache cache : mFluidCaches) {
                    if (fluid.amount <= 0) break;
                    cache.insertFluid(fluid, false);
                }
                if (fluid.amount <= 0) {
                    mod.holdFluids.remove(i);
                    continue;
                }
            }
            if (wanted && fillFluidInto(mInputHatches, fluid)) {
                mod.holdFluids.remove(i);
                continue;
            }
            if (fillFluidInto(mOutputHatches, fluid)) {
                mod.holdFluids.remove(i);
                continue;
            }
            // 下游要但罐满：保留 hold 等下轮；没人要且无流体出口仓才丢弃
            if (!wanted && mOutputHatches.isEmpty()) {
                mod.holdFluids.remove(i);
            }
        }
    }

    private boolean hasHold() {
        for (LineModule mod : mModules) {
            if (!mod.holdEmpty()) return true;
        }
        return false;
    }

    private boolean hasDownstreamNeed(ItemStack stack) {
        for (LineModule other : mModules) {
            if (!other.matchOk() || other.match.recipe.mInputs == null) continue;
            for (ItemStack in : other.match.recipe.mInputs) {
                if (in != null && LineModule.itemMatches(stack, in)) return true;
            }
        }
        return false;
    }

    private boolean hasDownstreamFluidNeed(FluidStack fluid) {
        for (LineModule other : mModules) {
            if (!other.matchOk() || other.match.recipe.mFluidInputs == null) continue;
            for (FluidStack in : other.match.recipe.mFluidInputs) {
                if (in != null && in.getFluid() == fluid.getFluid()) return true;
            }
        }
        return false;
    }

    /** 物品插入仓组：先叠加后空槽（IMetaTileEntity 即 ISidedInventory）。 */
    private boolean insertIntoBusPools(List<? extends MTEHatch> hatches, ItemStack stack, boolean simulate) {
        // ME 输出总线：网络存储，能整存才执行（storePartial 会改副本 stackSize）
        for (MTEHatch hatch : hatches) {
            if (hatch instanceof gregtech.common.tileentities.machines.outputme.MTEHatchOutputBusME me) {
                if (!me.isValid()) continue;
                ItemStack simCopy = stack.copy();
                me.storePartial(simCopy, true);
                if (simCopy.stackSize == 0) {
                    if (!simulate) me.storePartial(stack.copy(), false);
                    return true;
                }
            }
        }
        int max = stack.getMaxStackSize();
        int remaining = stack.stackSize;
        // 1) 优先并入已有同类堆（含部分并入，防止一个原料占两格）
        for (MTEHatch hatch : hatches) {
            if (hatch == null || !hatch.isValid()) continue;
            for (int i = 0; i < hatch.getSizeInventory() && remaining > 0; i++) {
                ItemStack slot = hatch.getStackInSlot(i);
                if (slot == null || slot.stackSize >= max) continue;
                if (
                    slot.getItem() == stack.getItem() && slot.getItemDamage() == stack.getItemDamage()
                        && ItemStack.areItemStackTagsEqual(slot, stack)
                ) {
                    int take = Math.min(remaining, max - slot.stackSize);
                    if (!simulate) {
                        slot.stackSize += take;
                        hatch.setInventorySlotContents(i, slot);
                    }
                    remaining -= take;
                }
            }
        }
        // 2) 剩余放空槽（可拆多格）
        for (MTEHatch hatch : hatches) {
            if (remaining <= 0) break;
            if (hatch == null || !hatch.isValid()) continue;
            for (int i = 0; i < hatch.getSizeInventory() && remaining > 0; i++) {
                if (hatch.getStackInSlot(i) != null) continue;
                int put = Math.min(remaining, max);
                if (!simulate) {
                    ItemStack ns = stack.copy();
                    ns.stackSize = put;
                    hatch.setInventorySlotContents(i, ns);
                }
                remaining -= put;
            }
        }
        // 执行时把入参（hold 栈）缩到剩余量：部分插入后剩余留在 hold，避免下 tick 重复插入
        if (!simulate) stack.stackSize = remaining;
        return remaining <= 0;
    }

    /** 流体入罐：IFluidHandler.fill 先整体模拟再执行，支持跨仓拆填。 */
    private boolean fillFluidInto(List<? extends MTEHatch> hatches, FluidStack fluid) {
        // 模拟：ME 输出仓走 fill(fluid,false)；物理仓按 tankInfo 跨罐算空余
        int remaining = fluid.amount;
        for (MTEHatch hatch : hatches) {
            if (hatch == null || !hatch.isValid()) continue;
            if (hatch instanceof gregtech.common.tileentities.machines.outputme.MTEHatchOutputME me) {
                remaining -= me.fill(new FluidStack(fluid.getFluid(), remaining), false);
                if (remaining <= 0) break;
                continue;
            }
            FluidTankInfo[] infos = hatch.getTankInfo(ForgeDirection.UNKNOWN);
            if (infos == null) continue;
            for (FluidTankInfo info : infos) {
                if (info == null || info.capacity <= 0) continue;
                boolean empty = info.fluid == null || info.fluid.amount <= 0;
                boolean same = info.fluid != null && info.fluid.getFluid() == fluid.getFluid();
                if (!empty && !same) continue;
                int free = info.capacity - (empty ? 0 : info.fluid.amount);
                remaining -= Math.min(free, remaining);
                if (remaining <= 0) break;
            }
            if (remaining <= 0) break;
        }
        if (remaining > 0) return false;
        // 执行：ME 走 fill(fluid,true)；物理仓重复 fill 跨罐
        remaining = fluid.amount;
        for (MTEHatch hatch : hatches) {
            if (remaining <= 0) break;
            if (hatch == null || !hatch.isValid()) continue;
            if (hatch instanceof gregtech.common.tileentities.machines.outputme.MTEHatchOutputME me) {
                remaining -= me.fill(new FluidStack(fluid.getFluid(), remaining), true);
                continue;
            }
            int guard = 32;
            while (remaining > 0 && guard-- > 0) {
                int accepted = hatch.fill(ForgeDirection.UNKNOWN, new FluidStack(fluid.getFluid(), remaining), true);
                if (accepted <= 0) break;
                remaining -= accepted;
            }
        }
        return remaining <= 0;
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        int idx = Math.max(0, Math.min(2, hostTier - 1));
        final MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType("Line Packager, GTLinePack")
            .addInfo("把整条产线打包进一个多方块结构。")
            .addInfo("§b竖直塔式：3×3 底+中空层+实心顶，高度3–12（越高可放仓室越多）。")
            .addInfo("§b可放置物品/流体缓存仓存放中间产物（只出不进）。")
            .addInfo("§b支持时间瓶/无用之杖加速（只加速进度，不增加耗电）。")
            .beginStructureBlock(5, 5, 5, false)
            .addController("Front center")
            .addCasingInfoMin(TIER_CASING_NAME[idx], 1, false)
            .addEnergyHatch("Any casing", 1)
            .addMaintenanceHatch("Any casing", 1)
            .addMiscHatch("1+", "Module Bus", "Any casing", 1)
            .addInputBus("Optional, Any casing", 1)
            .addInputHatch("Optional, Any casing", 1)
            .addOutputHatch("Optional, Any casing", 1)
            .addOutputBus("Optional, Any casing", 1)
            .toolTipFinisher();
        return tt;
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        try {
            return new com.gtlinepack.common.gui.MTELinePackUnitGui(this);
        } catch (Throwable t) {
            return super.getGui();
        }
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection aFacing,
        int colorIndex, boolean aActive, boolean redstoneLevel) {
        // 装配线主机材质（正面面板 + 激活发光）
        return Textures.BlockIcons.createTextureWithCasing(
            this,
            side,
            aFacing,
            aActive,
            Textures.BlockIcons.OVERLAY_FRONT_ASSEMBLY_LINE,
            Textures.BlockIcons.OVERLAY_FRONT_ASSEMBLY_LINE_GLOW,
            Textures.BlockIcons.OVERLAY_FRONT_ASSEMBLY_LINE_ACTIVE,
            Textures.BlockIcons.OVERLAY_FRONT_ASSEMBLY_LINE_ACTIVE_GLOW);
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
        InputHatch(MTEHatchInput.class, (m, te, casing) -> m.addInputToMachineList(te, casing),
            m -> m.mInputHatches.size()),
        OutputHatch(MTEHatchOutput.class, (m, te, casing) -> m.addOutputToMachineList(te, casing),
            m -> m.mOutputHatches.size()),
        /** 可编程/组合输入仓（GT5U IDualInputHatch，如 programmablehatches 的大输入仓）。 */
        DualInput(IDualInputHatch.class, (m, te, casing) -> m.addInputBusToMachineList(te, casing),
            m -> m.mDualInputHatches.size()),
        /** 稀有能量仓（其他 mod 注册进 ExoticEnergyInputHelper 的能量输入）。 */
        ExoticEnergy(ExoticEnergyInputHelper.getAllClasses(),
            (m, te, casing) -> m.addExoticEnergyInputToMachineList(te, casing), m -> m.mExoticEnergyHatches.size()) {

            @Override
            public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
                // 动态读取：exotic 类由各 addon 运行期注册，静态快照会漏
                return ExoticEnergyInputHelper.getAllClasses();
            }

            @Override
            public boolean matchesHatch(IMetaTileEntity mte) {
                return ExoticEnergyInputHelper.isExoticEnergyInput(mte);
            }
        },
        Maintenance(MTEHatchMaintenance.class, (m, te, casing) -> m.addMaintenanceToMachineList(te, casing),
            m -> m.mMaintenanceHatches.size()),
        ModuleBus(MTEHatchLinePackBus.class, (m, te, casing) -> m.addModuleBusToMachineList(te, casing),
            m -> m.mModuleBuses.size()),
        FluidCache(MTEHatchLinePackCache.class, (m, te, casing) -> m.addCacheToMachineList(te, casing, true),
            m -> m.mFluidCaches.size()),
        ItemCache(MTEHatchLinePackCache.class, (m, te, casing) -> m.addCacheToMachineList(te, casing, false),
            m -> m.mItemCaches.size());

        private final List<? extends Class<? extends IMetaTileEntity>> mteClasses;
        private final IGTHatchAdder<MTELinePackUnit> adder;
        private final ToLongFunction<MTELinePackUnit> counter;

        LinePackHatchElement(Class<? extends IMetaTileEntity> mteClass, IGTHatchAdder<MTELinePackUnit> adder,
            ToLongFunction<MTELinePackUnit> counter) {
            this(Collections.singletonList(mteClass), adder, counter);
        }

        LinePackHatchElement(List<? extends Class<? extends IMetaTileEntity>> mteClasses,
            IGTHatchAdder<MTELinePackUnit> adder, ToLongFunction<MTELinePackUnit> counter) {
            this.mteClasses = mteClasses;
            this.adder = adder;
            this.counter = counter;
        }

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return mteClasses;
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
