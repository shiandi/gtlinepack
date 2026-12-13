package com.gtlinepack.common.machine;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;

/**
 * 调度器的运行模块：模块仓的一个 (bus, row) = 一个模块。
 * <p>
 * 配置（机器/样板/电路/辅助/启停）来自模块仓，服务器侧解析；
 * 运行状态（匹配结果、拓扑层级、进度、待发产物）在这里。
 */
public final class LineModule {

    public enum State {
        /** 机器槽空。 */
        EMPTY,
        /** 缺样板 / 无法解码 / 无配方池。 */
        NO_RECIPE,
        /** 样板与机器配方池不匹配。 */
        MISMATCH,
        /** 已停用（玩家关闭）。 */
        DISABLED,
        /** 就绪，等待原料。 */
        IDLE,
        /** 运行中。 */
        RUNNING,
        /** 有电有料但在等上游产物空间？（预留）。 */
        WAITING,
        /** 缺料。 */
        STARVED,
        /** 缺电。 */
        NO_POWER,
        /** 过载：启动会超过主机最大输入电流（防跳电）。 */
        OVERLOAD,
        /** 产物没有去处（无输出总线/仓且无缓存仓）。 */
        NO_OUTPUT,
        /** 自动模式多池命中，需手动选池。 */
        POOL_CONFLICT
    }

    public final MTEHatchLinePackBus bus;
    public final int row;

    /** 配置缓存引用（变化时重解析）。 */
    ItemStack lastMachine, lastPattern, lastAux, lastTier;
    String lastPool;
    public String poolOverride;
    int lastCircuit;
    boolean lastEnabled;

    public IMetaTileEntity machineMte;
    /** 阶段九：特殊机器适配（线圈档位/运行流体）。 */
    public SpecialMachine special = SpecialMachine.NONE;
    public int tierValue = -1;
    public RecipeMatch match;
    public State state = State.EMPTY;

    /** 运行状态。 */
    public int progress;
    public int duration;
    public long euPerTick;
    public boolean running;
    /** 产物暂存（下游/输出总线满时）。 */
    public final List<ItemStack> holdItems = new ArrayList<>();
    public final List<FluidStack> holdFluids = new ArrayList<>();
    /** 拓扑层级：0 = 只吃外部原料；越大越靠后。 */
    public int level;
    /** 无法启动的具体原因（如"缺输出: 无物品输出总线"）。 */
    public String blockReason;

    /** 本轮实际并行（tryStart 按库存降档；≤ 设定 parallel）。 */
    public int activeParallel = 1;
    /** 单份耗电（computePower 按并行=1 计算）。 */
    public long euPerTickBase;
    /** 电力/超频/并行（computePower 计算）。 */
    public boolean isMultiblock;
    public int machineTier = -1;
    public int voltageTier;
    public int parallel = 1;
    public int ocCount;
    int lastVoltage, lastParallel;

    public LineModule(MTEHatchLinePackBus bus, int row) {
        this.bus = bus;
        this.row = row;
    }

    /** 读取仓内配置并按需重解析匹配。返回是否发生变化。 */
    public boolean refreshConfig(World world) {
        ItemStack m = bus.getStackInSlot(bus.moduleSlot(row));
        ItemStack p = bus.getStackInSlot(bus.patternSlot(row));
        ItemStack a = bus.getStackInSlot(bus.auxSlot(row));
        ItemStack t = bus.getStackInSlot(bus.tierSlot(row));
        int c = bus.moduleCircuit[row];
        boolean e = bus.moduleEnabled[row];
        int v = bus.moduleVoltage[row];
        int pa = bus.moduleParallel[row];
        if (
            m == lastMachine && p == lastPattern
                && a == lastAux
                && t == lastTier
                && java.util.Objects.equals(bus.modulePool[row], lastPool)
                && c == lastCircuit
                && e == lastEnabled
                && v == lastVoltage
                && pa == lastParallel
        ) {
            return false;
        }
        boolean slotsChanged = m != lastMachine || p != lastPattern || a != lastAux || t != lastTier;
        // 仅物理槽变化才立即停止重跑；电压/并行/池等变化等本批结束后重算，避免每tick重置导致不扣料
        if (slotsChanged) stop();
        lastMachine = m;
        lastPattern = p;
        lastAux = a;
        lastTier = t;
        lastPool = bus.modulePool[row];
        poolOverride = lastPool;
        lastCircuit = c;
        lastEnabled = e;
        lastVoltage = v;
        lastParallel = pa;

        // 配置变更：先释放旧暂存产物（缓存→总线池→输出口，余量丢弃），避免"仓已清空仍挂着缓存"
        if (!holdEmpty() && slotsChanged) {
            try {
                gregtech.api.interfaces.tileentity.IGregTechTileEntity base = bus.getBaseMetaTileEntity();
                if (base != null && base.getMetaTileEntity() instanceof MTELinePackUnit unit) unit.releaseHold(this);
            } catch (Throwable ignored) {}
        }
        machineMte = MachineRecognition.resolve(m);
        isMultiblock = machineMte instanceof MTEMultiBlockBase;
        machineTier = MachineRecognition.validate(m).tier;
        PatternInfo info = PatternInfo.decode(p, world);
        if (info == null) {
            state = e ? State.NO_RECIPE : State.DISABLED;
            match = null;
            stop();
            return true;
        }
        special = SpecialMachine.of(machineMte);
        tierValue = special.readTierValue(t);
        match = RecipeMatch.match(info, machineMte, world, c, listOf(a), special, tierValue, poolOverride);
        if (!e) {
            // 停用：保留匹配结果（产物仍按"下游需要"入缓存），但禁止启动
            state = State.DISABLED;
            euPerTick = 0;
            stop();
            return true;
        }
        state = match != null && match.status == RecipeMatch.Status.OK ? State.IDLE
            : match != null && match.status == RecipeMatch.Status.POOL_CONFLICT ? State.POOL_CONFLICT : State.MISMATCH;
        if (state != State.IDLE) stop();
        return true;
    }

    private static List<ItemStack> listOf(ItemStack stack) {
        List<ItemStack> list = new ArrayList<>();
        if (stack != null) list.add(stack);
        return list;
    }

    /** 按电压档计算超频/并行/耗电。全部完美（无损）超频；并行仅多方块，随主机档钳制。 */
    public void computePower(long controllerVoltage, int capTier, int hostParallelCap) {
        if (state == State.DISABLED || !matchOk()) {
            euPerTick = 0;
            euPerTickBase = 0;
            ocCount = 0;
            parallel = 1;
            voltageTier = 0;
            return;
        }
        gregtech.api.util.GTRecipe r = match.recipe;
        int tier;
        if (isMultiblock) {
            int set = bus.moduleVoltage[row];
            if (set > capTier) set = capTier; // 上限 = 能源仓等级 + 1
            tier = set > 0 ? set : GTUtility.getTier(controllerVoltage);
            // 自动档同样只能升一次：多仓电压求和会把档位抬过头，这里统一钳到上限
            if (tier > capTier) tier = capTier;
        } else {
            tier = machineTier >= 0 ? machineTier : GTUtility.getTier(controllerVoltage);
        }
        // 并行：仅多方块可调（上限固定 1024）；单方块固定 1
        if (isMultiblock) {
            int par = Math.max(1, bus.moduleParallel[row]);
            if (hostParallelCap > 0 && par > hostParallelCap) par = hostParallelCap;
            parallel = par;
        } else {
            parallel = 1;
        }
        if (tier < 0) tier = 0;
        if (tier >= GTValues.V.length) tier = GTValues.V.length - 1;
        voltageTier = tier;
        long voltage = GTValues.V[tier];
        try {
            OverclockCalculator calc = new OverclockCalculator().setRecipeEUt(Math.max(0, r.mEUt))
                .setDuration(Math.max(1, r.mDuration))
                .setEUt(voltage)
                .setAmperage(1)
                .setParallel(1);
            // 用户规则：全部无损（完美）超频，单方块同样
            calc.enablePerfectOC();
            calc.calculate();
            euPerTickBase = Math.max(0, calc.getConsumption());
            euPerTick = euPerTickBase * parallel;
            duration = Math.max(1, calc.getDuration());
            ocCount = calc.getPerformedOverclocks();
        } catch (Throwable t) {
            euPerTickBase = Math.max(0, r.mEUt);
            euPerTick = euPerTickBase * parallel;
            duration = Math.max(1, r.mDuration);
            ocCount = 0;
        }
    }

    public boolean matchOk() {
        return match != null && match.status == RecipeMatch.Status.OK && match.recipe != null;
    }

    public boolean holdEmpty() {
        return holdItems.isEmpty() && holdFluids.isEmpty();
    }

    public void stop() {
        running = false;
        progress = 0;
        duration = 0;
        activeParallel = 1;
    }

    public GTRecipeView recipe() {
        return match == null || match.recipe == null ? null : new GTRecipeView(match.recipe);
    }

    /** 产物是否与目标物品需求匹配（调度器链线判断用）。 */
    public static boolean itemMatches(ItemStack have, ItemStack need) {
        if (have == null || need == null) return false;
        if (need.getItem() != have.getItem()) return false;
        if (need.getItemDamage() != OreDictionary.WILDCARD_VALUE && need.getItemDamage() != have.getItemDamage()) {
            return false;
        }
        // NBT 敏感的只有电路（按 damage 已区分）与模具，这里放宽 NBT
        return true;
    }

    /** 轻量包装，避免上层到处判 null。 */
    public static final class GTRecipeView {

        public final gregtech.api.util.GTRecipe recipe;

        GTRecipeView(gregtech.api.util.GTRecipe recipe) {
            this.recipe = recipe;
        }

        public long eu() {
            return Math.abs(recipe.mEUt);
        }

        public int duration() {
            return recipe.mDuration;
        }
    }
}
