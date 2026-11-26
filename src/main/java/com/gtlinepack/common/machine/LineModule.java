package com.gtlinepack.common.machine;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import com.gtlinepack.common.machine.hatches.MTEHatchLinePackBus;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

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
        NO_POWER
    }

    public final MTEHatchLinePackBus bus;
    public final int row;

    /** 配置缓存引用（变化时重解析）。 */
    ItemStack lastMachine, lastPattern, lastAux;
    int lastCircuit;
    boolean lastEnabled;

    public IMetaTileEntity machineMte;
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

    public LineModule(MTEHatchLinePackBus bus, int row) {
        this.bus = bus;
        this.row = row;
    }

    /** 读取仓内配置并按需重解析匹配。返回是否发生变化。 */
    public boolean refreshConfig(World world) {
        ItemStack m = bus.getStackInSlot(bus.moduleSlot(row));
        ItemStack p = bus.getStackInSlot(bus.patternSlot(row));
        ItemStack a = bus.getStackInSlot(bus.auxSlot(row));
        int c = bus.moduleCircuit[row];
        boolean e = bus.moduleEnabled[row];
        if (m == lastMachine && p == lastPattern && a == lastAux && c == lastCircuit && e == lastEnabled) {
            return false;
        }
        lastMachine = m;
        lastPattern = p;
        lastAux = a;
        lastCircuit = c;
        lastEnabled = e;

        machineMte = MachineRecognition.resolve(m);
        PatternInfo info = PatternInfo.decode(p, world);
        if (!e) {
            state = State.DISABLED;
            match = null;
            stop();
            return true;
        }
        if (info == null) {
            state = State.NO_RECIPE;
            match = null;
            stop();
            return true;
        }
        match = RecipeMatch.match(info, machineMte, world, c, listOf(a));
        state = match != null && match.status == RecipeMatch.Status.OK ? State.IDLE : State.MISMATCH;
        if (state != State.IDLE) stop();
        return true;
    }

    private static List<ItemStack> listOf(ItemStack stack) {
        List<ItemStack> list = new ArrayList<>();
        if (stack != null) list.add(stack);
        return list;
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
