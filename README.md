# GTLinePack (GT 产线装箱)

[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)

A **[GregTech: New Horizons](https://github.com/GTNewHorizons/GT-New-Horizons-Modpack)** (Minecraft 1.7.10) addon that packs an entire production line into a **single multiblock**. Install production machines into the controller's *Module Buses*, feed each one an **AE2 encoded pattern**, supply raw materials, and the multiblock runs the whole chain front-to-back automatically.

<!-- omit in toc -->
## Table of Contents

- [Concept](#concept)
- [Features](#features)
- [Requirements](#requirements)
- [Installation](#installation)
- [Usage](#usage)
- [Configuration](#configuration)
- [Commands](#commands)
- [Building from source](#building-from-source)
- [License](#license)

## Concept

GTLinePack turns a wall of individual GregTech machines into one self-contained multiblock "line packager". Each module row is configured with:

1. **One machine** (single-block or multiblock controller item) placed in the module bus's machine slot.
2. **One AE2 encoded pattern** in that row's pattern slot. The pattern is decoded and matched against an exact `GTRecipe` in the machine's recipe map — this defines precisely what the row does.

The controller then schedules the rows as a dependency chain: **materials allocated front-to-back**, so an upstream row's output automatically feeds the next row that needs it. A per-row **enable/disable** toggle lets you prevent earlier recipes from "stealing" materials a later stage needs.

> Recipes are matched against **original** pattern quantities. Doubled/scaled AE2 patterns are not solved — there is no ratio/multiplier solver by design.

## Features

- **Modular machine installation** — up to 8 / 16 / 32 machine rows per bus, via three tiers of Module Bus (T1 / T2 / T3).
- **AE2 encoded patterns as the recipe source** — reuse AE2's data model; players never place circuits inside patterns.
- **Native GT-style circuit selector** — per-row ghost circuit slot with scroll-wheel + shift-click selector panel (reuses ModularUI2 / GregTech widgets).
- **Per-row voltage tier & custom parallel** (multiblock machines only) using GT5U's `OverclockCalculator`:
  - Single-block machines overclock with vanilla logic at their own tier.
  - Multiblock controllers overclock off the host's energy tier, with perfect OC and configurable parallelism.
- **Amperage-aware power** — the host tracks max vs. current draw across all buses and refuses to start a recipe that would trip the energy supply (`OVERLOAD`).
- **Runtime maintenance checks** — faults can occur and must be repaired, like real GT multiblocks.
- **Broad hatch support** — energy (incl. exotic), input/output buses, fluid in/output hatches, and programmable dual-input hatches all plug into the shell.
- **Rich diagnostics** — in-world tooltips and `/gtlinepack dump` show per-module state, missing materials, non-consumed input sourcing, and power usage.
- **3 tiers of controller** (T1 = LV, T2 = HV, T3 = IV) with matching casings and assembler recipes (obscure circuit #23 to avoid recipe collision).

---

## 中文说明

**GTLinePack（GT 产线装箱）** 是一个 GTNH（GregTech: New Horizons，Minecraft 1.7.10）附属 mod：把整条产线打包进**一个多方块结构**。在模块仓的每一行放入一台机器和一个 **AE2 编码样板**，样板决定该行的精确配方；玩家只需供应原料，控制器按"从前到后"的物料分配自动跑完整条链。

### 特性
- **AE2 编码样板作为配方来源**——解码样板并精确匹配机器配方池中的 GTRecipe（按原配方数量，不支持翻倍样板）。
- **三档模块仓**：T1=8 行 / T2=16 行 / T3=32 行；**三档主机**：T1=LV / T2=HV / T3=IV，外壳各自对应，向下兼容模块仓。
- **整线批次调度**：空闲时一次算完整条链（含链式合成），上游产物在同批内直接供下游、不落地不重复扣；**全部输入齐备才整批启动**，同批同时跑，**批次时长取最长配方**；短配方本批只跑一次、跑完空等，缺料则整批不动。计划/启动/运行/原子性四段语义见文档。
- **每模块电压档与自定义并行**（多方块主机才能设置）：电压上限 = 最高能源仓档位 **+1（只升一次）**；单方块与多方块统一**无损（完美）超频**（时长 ÷4、EUt ×4）；并行上限 1024，按钮 Click ±1 / Shift ±10 / Ctrl ±100；电路/不消耗输入由模块本地配置优先、mod 自动兜底。
- **防跳电**：整批总耗电必须一次满足，超限整批显示"过载"拒启；运行中掉电整批"缺电"暂停。
- **维护仓**：为成型刚需；运行期不做随机磨损、不会因维护老化停机。
- **仓室全支持**：能源仓（含稀有）、输入/输出总线、流体输入/输出仓、可编程双输入仓、ME 输出仓/总线。
- **丰富诊断**：模块槽悬停 tooltip 与 `/gtlinepack dump` 显示每模块状态、缺料明细、电路/辅助槽来源、耗电与过载原因。

### 使用
1. 组装机合成主机（注意配方使用电路 #23 防串）。
2. 手持主机可预览结构：**竖直塔式** 3×3 底面（控制器在正面）+ 若干中空层 + 实心顶，高度 3–12（越高可放仓室越多）；至少 1 能源仓、1 维护仓、1 模块仓、1 对应档位外壳，其余外壳位置均可放置总线/仓室。
3. 打开模块仓：每行放机器 + 编码样板；左键电压 ◀▶ / 并行 ◀▶ 调整档位与并行（Shift ±10，Ctrl ±100）；启停按钮可按行停用防止前线配方抢料。
4. 原料经输入总线/输入仓供应，中间产物自动回流。

### 配置
`config/gtlinepack.cfg` → `[ids] idRangeStart`（默认 **32620**）：与其它 mod 撞号时修改此值错开；**改动后旧机器物品/方块需重新 give 放置**。

### 命令
```
/gtlinepack give controller [2|3]   # 主机 T1-T3
/gtlinepack give bus [2|3]          # 模块仓 T1-T3
/gtlinepack dump                    # 输出主机与每模块诊断信息
```

---

## Requirements

| Component | Version |
|---|---|
| Minecraft | 1.7.10 |
| Forge | 10.13.4.1614 |
| GregTech: New Horizons | 2.9.1+ |
| GT5-Unofficial | 5.09.54.275+ (compile-time; provided by the pack at runtime) |
| StructureLib | 1.5.0+ |
| Applied Energistics 2 (Unofficial) | rv3-beta (for encoded patterns) |

This is a **GregTech addon** intended for GTNH 2.9.1+; it does not bundle GT5U or AE2.

## Installation

1. Download the `gtlinepack-<version>.jar` from the [latest release](../../releases).
2. Place it into your Minecraft `mods/` folder.
3. Launch the game. The controller and module buses register themselves on world load.

## Usage

1. Craft a **Line Packager Controller** (assembler).
2. Build the **vertical tower**: a 3×3 base (controller on the front) + hollow layers + solid top, height 3–12 (taller = more hatch positions). At least one energy hatch, one maintenance hatch, one module bus, and one matching casing are required; other hatches are optional.
3. Open a **Module Bus**, and for each row place a machine + an AE2 encoded pattern.
4. Set each row's voltage tier / parallel (multiblock machines) and enable toggle.
5. Supply raw materials via input buses / hatches. The line runs automatically.

## Configuration

`config/gtlinepack.cfg`

| Key | Default | Description |
|---|---|---|
| `ids > idRangeStart` | `32620` | Starting `MetaTileEntity` ID used to allocate the controller / module buses. Change this if it collides with another mod in a heavy pack. |
| `modules > moduleBlacklist` | *(empty)* | Machine MTE class names or recipe-map IDs excluded from the module slots. |

> Changing `idRangeStart` invalidates previously-given items / placed blocks; re-obtain them from `/gtlinepack give` or creative.

## Commands

OP / single-player only (debug helpers):

```
/gtlinepack give controller [2|3]      # host controllers, tiers 1-3
/gtlinepack give bus [2|3]             # module buses, tiers 1-3
/gtlinepack dump                        # print host power + per-module diagnostics to chat
```

## Building from source

Requires JDK 17+ (toolchain-managed).

```
./gradlew spotlessApply build
```

The output jar lands in `build/libs/`.

## License

Released under the **MIT License**. See [LICENSE](LICENSE).
