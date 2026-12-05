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
import gregtech.common.tileentities.machines.MTEHatchInputBusME;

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
    /** 主机供电信息（每 tick 更新，供 GUI 与防跳电）。 */
    public long maxVoltage, maxAmps, maxEU, currentDraw, currentAmps;
    /** 主机 GUI 电力汇总文本（服务端推送）。 */
    public String powerSummaryText = "";
    /** 模块可设电压档上限 = 能源仓（含稀有）最高档 + 1。 */
    public int voltageCapTier = 14;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int CASING_META = 0;
    private static final int HINT_CASING = 1;

    /** 5×5×5 中空：外壳 C 可被仓室替换，内部 3×3×3 空腔（-），控制器在正面中心 ~。 */
    private static final String[][] SHAPE = new String[][] { { "CCCCC", "CCCCC", "CCCCC", "CCCCC", "CCCCC" },
        { "CCCCC", "C---C", "C---C", "C---C", "CCCCC" }, { "CC~CC", "C---C", "C---C", "C---C", "CCCCC" },
        { "CCCCC", "C---C", "C---C", "C---C", "CCCCC" }, { "CCCCC", "CCCCC", "CCCCC", "CCCCC", "CCCCC" } };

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
            .addShape(STRUCTURE_PIECE_MAIN, transpose(SHAPE))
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
        buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, 2, 2, 0);
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        return survivalBuildPiece(STRUCTURE_PIECE_MAIN, stackSize, 2, 2, 0, elementBudget, env, false, true);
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
        boolean piece = checkPiece(STRUCTURE_PIECE_MAIN, 2, 2, 0);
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
        for (LineModule mod : mModules) {
            if (mod.running && tickRunning(mod, rate)) anyRunning = true;
        }
        if (aTick % 3 == 0) startModules();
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
        maxVoltage = getMaxInputVoltage();
        maxAmps = getMaxInputAmps();
        maxEU = getMaxInputEu();
        long exoticV = 0;
        try {
            exoticV = ExoticEnergyInputHelper.getMaxInputVoltageMulti(mExoticEnergyHatches);
        } catch (Throwable ignored) {}
        int energyTier = GTUtility.getTier(Math.max(maxVoltage, exoticV));
        voltageCapTier = Math.min(energyTier + 1, GTValues.VN.length - 1);
        int parCap = hostTier <= 1 ? 32 : hostTier == 2 ? 128 : 256;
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

    /** 重放 tryStart 的输入检查，返回第一个失败项（诊断用）。 */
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
            for (MTEHatchInputBus bus : mInputBusses) {
                if (!(bus instanceof MTEHatchInputBusME me) || n >= 8) continue;
                try {
                    for (appeng.api.storage.data.IAEItemStack ae : me.getProxy()
                        .getStorage()
                        .getItemInventory()
                        .getStorageList()) {
                        if (ae == null || n >= 8) continue;
                        ib.append(" §b")
                            .append(ae.getStackSize())
                            .append('x')
                            .append(
                                ae.getItemStack()
                                    .getDisplayName());
                        n++;
                    }
                } catch (Throwable ignored) {}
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
        long avail = 0;
        for (MTEHatchEnergy hatch : mEnergyHatches) {
            if (hatch == null || !hatch.isValid() || hatch.getBaseMetaTileEntity() == null) continue;
            avail += hatch.getBaseMetaTileEntity()
                .getStoredEU();
        }
        if (avail >= eu && drainEnergyInput(eu)) return true;
        return ExoticEnergyInputHelper.drainEnergy(eu, mExoticEnergyHatches);
    }

    /** 物品消耗：GT 常规路径（输入总线/输入仓）→ 双输入仓（可编程大仓）兜底。 */
    /** 反射取任意 AE 输入总线的物品 monitor（GT/进阶/其他mod 通用）。 */
    @SuppressWarnings("unchecked")
    private appeng.api.storage.IMEMonitor<appeng.api.storage.data.IAEItemStack> meMonitor(MTEHatchInputBus bus) {
        try {
            Object proxy = bus.getClass()
                .getMethod("getProxy")
                .invoke(bus);
            Object storage = proxy.getClass()
                .getMethod("getStorage")
                .invoke(proxy);
            return (appeng.api.storage.IMEMonitor<appeng.api.storage.data.IAEItemStack>) storage.getClass()
                .getMethod("getItemInventory")
                .invoke(storage);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 有标记槽则只认标记；无过滤的 ME 输入总线按其设计暴露全网络。 */
    private boolean meMarked(MTEHatchInputBus bus, ItemStack need) {
        boolean hasFilter = false;
        for (int i = 0; i < bus.getSizeInventory(); i++) {
            ItemStack cfg = null;
            try {
                cfg = (ItemStack) bus.getClass()
                    .getMethod("getSlotConfig", int.class)
                    .invoke(bus, i);
            } catch (Throwable ignored) {}
            if (cfg == null) continue;
            hasFilter = true;
            if (GTUtility.areStacksEqual(need, cfg)) return true;
        }
        return !hasFilter;
    }

    private long countMEItems(MTEHatchInputBus bus, ItemStack need) {
        appeng.api.storage.IMEMonitor<appeng.api.storage.data.IAEItemStack> sg = meMonitor(bus);
        if (sg == null || !meMarked(bus, need)) return 0;
        try {
            long t = 0;
            for (appeng.api.storage.data.IAEItemStack ae : sg.getStorageList()) {
                if (ae != null && GTUtility.areStacksEqual(need, ae.getItemStack())) t += ae.getStackSize();
            }
            return t;
        } catch (Throwable t) {
            return 0;
        }
    }

    private int extractMEItems(MTEHatchInputBus bus, ItemStack need, boolean simulate) {
        appeng.api.storage.IMEMonitor<appeng.api.storage.data.IAEItemStack> sg = meMonitor(bus);
        if (sg == null || !meMarked(bus, need)) return 0;
        try {
            appeng.api.storage.data.IAEItemStack ae = appeng.api.AEApi.instance()
                .storage()
                .createItemStack(need.copy());
            appeng.api.storage.data.IAEItemStack res = sg.extractItems(
                ae,
                simulate ? appeng.api.config.Actionable.SIMULATE : appeng.api.config.Actionable.MODULATE,
                new appeng.api.networking.security.BaseActionSource() {});
            return res == null ? 0 : (int) res.getStackSize();
        } catch (Throwable t) {
            return 0;
        }
    }

    private boolean consumeInputItem(ItemStack need, boolean simulate) {
        if (need == null || need.stackSize <= 0) return true;
        int amount = need.stackSize;
        // 精确统计：跨输入总线所有槽 + 双输入仓 + 物品缓存仓
        int available = 0;
        for (MTEHatchLinePackCache cache : mItemCaches) {
            available += cache.extractItem(need, true);
        }
        for (MTEHatchInputBus bus : mInputBusses) {
            if (bus == null || !bus.isValid() || bus instanceof MTEHatchInputBusME) continue;
            for (int i = 0; i < bus.getSizeInventory(); i++) {
                ItemStack slot = bus.getStackInSlot(i);
                if (slot != null && GTUtility.areStacksEqual(need, slot)) available += slot.stackSize;
            }
        }
        for (MTEHatchInputBus bus : mInputBusses)
            if (bus instanceof MTEHatchInputBusME) available += countMEItems(bus, need);
        for (IDualInputHatch hatch : mDualInputHatches) {
            if (hatch == null) continue;
            java.util.Iterator<? extends IDualInputInventory> it = hatch.inventories();
            while (it.hasNext()) {
                ItemStack[] slots = it.next()
                    .getItemInputs();
                if (slots == null) continue;
                for (ItemStack slot : slots) {
                    if (slot != null && GTUtility.areStacksEqual(need, slot)) available += slot.stackSize;
                }
            }
        }
        if (available >= amount) {
            if (simulate) return true;
            int remaining = amount;
            for (MTEHatchLinePackCache cache : mItemCaches) {
                if (remaining <= 0) break;
                ItemStack take = need.copy();
                take.stackSize = remaining;
                int got = cache.extractItem(take, false);
                remaining -= got;
            }
            for (MTEHatchInputBus bus : mInputBusses) {
                if (remaining <= 0) break;
                if (bus == null || !bus.isValid() || bus instanceof MTEHatchInputBusME) continue;
                for (int i = 0; i < bus.getSizeInventory() && remaining > 0; i++) {
                    ItemStack slot = bus.getStackInSlot(i);
                    if (slot == null || !GTUtility.areStacksEqual(need, slot)) continue;
                    int take = Math.min(remaining, slot.stackSize);
                    slot.stackSize -= take;
                    remaining -= take;
                    bus.setInventorySlotContents(i, slot.stackSize <= 0 ? null : slot);
                }
            }
            for (MTEHatchInputBus bus : mInputBusses) {
                if (remaining <= 0) break;
                if (!(bus instanceof MTEHatchInputBusME)) continue;
                ItemStack take = need.copy();
                take.stackSize = remaining;
                remaining -= extractMEItems(bus, take, false);
            }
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
                        slot.stackSize -= take;
                        remaining -= take;
                        if (remaining <= 0) break;
                    }
                }
            }
            return remaining <= 0;
        }
        // 物理槽不足：回退 GT（ME 总线 / 流体单元）
        return depleteInput(need, simulate);
    }

    /** 流体消耗：GT 常规路径（输入仓，跨仓累计）→ 双输入仓累计兜底（跨槽拆取）。 */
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
    private boolean tickRunning(LineModule mod, int rate) {
        long eu = mod.euPerTick;
        if (eu > 0 && !drainLinePower(eu)) {
            mod.state = LineModule.State.NO_POWER;
            return true; // 保持运行标志，等电
        }
        mod.state = LineModule.State.RUNNING;
        mod.progress += rate; // 加速只推进度，能量每 tick 只扣一次
        if (mod.progress < mod.duration) return true;
        // 暂存满 → 推迟完成（不丢弃产物），等 flush 腾出空间
        if (mod.holdItems.size() >= 128 || mod.holdFluids.size() >= 32) {
            mod.state = LineModule.State.WAITING;
            return true;
        }
        // 完成：产物入 hold（下一 tick 路由）
        gregtech.api.util.GTRecipe r = mod.match.recipe;
        int n = Math.max(1, mod.activeParallel);
        if (r.mOutputs != null) {
            for (int oi = 0; oi < r.mOutputs.length; oi++) {
                ItemStack out = r.mOutputs[oi];
                if (out == null || out.stackSize <= 0) continue;
                int chance = chanceAt(r, oi);
                if (chance < 10000 && mRandom.nextInt(10000) >= chance) continue;
                for (int k = 0; k < n; k++) mod.holdItems.add(out.copy());
            }
        }
        if (r.mFluidOutputs != null) {
            for (FluidStack out : r.mFluidOutputs) {
                if (out != null && out.amount > 0) {
                    FluidStack fo = out.copy();
                    fo.amount = out.amount * n;
                    mod.holdFluids.add(fo);
                }
            }
        }
        mod.stop();
        mod.state = LineModule.State.IDLE;
        return false;
    }

    /** 按拓扑层级从前到后尝试启动（前线配方优先拿料）。 */
    private void startModules() {
        // 高级仓：一台机器同一时刻只跑一条配方（自上而下，无料的跳过给下一条机会）
        java.util.HashSet<String> advBusy = new java.util.HashSet<>();
        for (LineModule mod : mModules) {
            if (mod.running && mod.bus instanceof com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus adv) {
                advBusy.add(adv.groupKey(mod.row));
            }
        }
        for (LineModule mod : mModules) {
            if (mod.state == LineModule.State.DISABLED) continue;
            if (mod.running || !mod.matchOk() || !mod.holdEmpty()) continue;
            String gk = null;
            if (mod.bus instanceof com.gtlinepack.common.machine.hatches.MTEHatchLinePackAdvBus adv) {
                gk = adv.groupKey(mod.row);
                if (advBusy.contains(gk)) continue;
            }
            if (tryStart(mod) && gk != null) {
                advBusy.add(gk);
            }
        }
    }

    /** 产物去处检查：有产物但既无输出口也无缓存仓 -> 返回原因，否则 null。 */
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

    /** 并行上限降档：按各输入可支持的份数取最小。 */
    private int achievableParallel(LineModule mod, gregtech.api.util.GTRecipe r, int cap) {
        int p = cap;
        if (r.mInputs != null) {
            for (ItemStack in : r.mInputs) {
                if (in == null || in.stackSize <= 0) continue;
                long avail = countAvailableItem(in);
                int byStock = (int) Math.min((long) cap, avail / in.stackSize);
                if (byStock < p) {
                    // 库存计数不足时全量模拟兜底（ME 总线等一次性来源）
                    ItemStack full = in.copy();
                    full.stackSize = in.stackSize * p;
                    if (consumeInputItem(full, true)) byStock = p;
                    p = Math.min(p, byStock);
                }
                if (p < 1) return 0;
            }
        }
        if (r.mFluidInputs != null) {
            for (FluidStack in : r.mFluidInputs) {
                if (in == null || in.amount <= 0) continue;
                long avail = countAvailableFluid(in.getFluid());
                int byStock = (int) Math.min((long) cap, avail / in.amount);
                if (byStock < p) {
                    FluidStack full = in.copy();
                    full.amount = (int) Math.min(Integer.MAX_VALUE, (long) in.amount * p);
                    if (consumeInputFluid(full, true)) byStock = p;
                    p = Math.min(p, byStock);
                }
                if (p < 1) return 0;
            }
        }
        return p;
    }

    private long countAvailableItem(ItemStack per) {
        long t = 0;
        for (MTEHatchLinePackCache cache : mItemCaches) t += cache.countItem(per);
        for (MTEHatchInputBus bus : mInputBusses) {
            if (bus == null || !bus.isValid() || bus instanceof MTEHatchInputBusME) continue;
            for (int i = 0; i < bus.getSizeInventory(); i++) {
                ItemStack slot = bus.getStackInSlot(i);
                if (slot != null && GTUtility.areStacksEqual(per, slot)) t += slot.stackSize;
            }
        }
        for (MTEHatchInputBus bus : mInputBusses) if (bus instanceof MTEHatchInputBusME) t += countMEItems(bus, per);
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

    private boolean tryStart(LineModule mod) {
        mod.blockReason = null;
        gregtech.api.util.GTRecipe r = mod.match.recipe;
        // 1) 不消耗输入（与并行无关）
        if (r.mInputs != null) {
            for (ItemStack in : r.mInputs) {
                if (in == null || in.stackSize > 0) continue;
                if (!hasNonConsumed(mod, in)) return markStarved(mod);
            }
        }
        // 2) 并行 = 上限：档位并行帽 + 按库存/电量自动降档（材料不足跑得起几份跑几份）
        int capP = Math.min(Math.max(1, mod.parallel), mod.special.parallelCap(mod.tierValue));
        int n = achievableParallel(mod, r, capP);
        if (n < 1) return markStarved(mod);
        // 2.5) 运行流体（炽焱/凛冰）：按本批时长一次性扣，缺则暂停
        final int runAmt = mod.special.runFluidAmountFor(mod.duration);
        if (runAmt > 0) {
            FluidStack runNeed = new FluidStack(mod.special.runFluid, runAmt);
            if (!consumeInputFluid(runNeed, true)) {
                mod.state = LineModule.State.STARVED;
                mod.blockReason = "缺运行液: " + mod.special.runFluidName() + "×" + runAmt + "mB";
                return false;
            }
        }
        if (mod.euPerTickBase > 0 && maxEU > 0) {
            long budget = maxEU - currentDraw;
            if (budget < mod.euPerTickBase) {
                mod.state = LineModule.State.OVERLOAD;
                return false;
            }
            long byPower = budget / mod.euPerTickBase;
            if (byPower < n) n = (int) Math.min(n, Math.max(1, byPower));
        }
        mod.activeParallel = n;
        mod.euPerTick = mod.euPerTickBase * n;
        // 1.5) 输出闸门：产物无处可去就不启动（防止静默丢弃）
        String outBlock = missingOutputDest(r);
        if (outBlock != null) {
            mod.state = LineModule.State.NO_OUTPUT;
            mod.blockReason = outBlock;
            return false;
        }
        mod.blockReason = null;
        // 2) 实际消耗
        if (r.mInputs != null) {
            for (ItemStack in : r.mInputs) {
                if (in == null || in.stackSize <= 0) continue;
                ItemStack need = in.copy();
                need.stackSize = in.stackSize * n;
                consumeInputItem(need, false);
            }
        }
        if (r.mFluidInputs != null) {
            for (FluidStack in : r.mFluidInputs) {
                if (in == null || in.amount <= 0) continue;
                FluidStack need = in.copy();
                need.amount = in.amount * n;
                consumeInputFluid(need, false);
            }
        }
        if (runAmt > 0) consumeInputFluid(new FluidStack(mod.special.runFluid, runAmt), false);
        mod.running = true;
        mod.progress = 0;
        if (mod.duration <= 0) mod.duration = Math.max(1, r.mDuration);
        if (mod.euPerTick <= 0) mod.euPerTick = Math.max(0, r.mEUt) * n;
        mod.state = LineModule.State.RUNNING;
        currentDraw += mod.euPerTick;
        return true;
    }

    private static int indexOf(ItemStack[] arr, ItemStack target) {
        for (int i = 0; i < arr.length; i++) {
            if (arr[i] == target) return i;
        }
        return 0;
    }

    private static int chanceAt(gregtech.api.util.GTRecipe r, int idx) {
        try {
            if (r.mOutputChances != null && idx >= 0 && idx < r.mOutputChances.length) {
                return r.mOutputChances[idx];
            }
        } catch (Throwable ignored) {}
        return 10000;
    }

    private boolean markStarved(LineModule mod) {
        mod.state = LineModule.State.STARVED;
        return false;
    }

    /** 不消耗输入：模块辅助槽 / 输入总线 / 双输入仓里存在同物品（都不扣）。 */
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
