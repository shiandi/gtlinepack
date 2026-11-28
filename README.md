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
2. Build the **5×5×5 hollow shell** around it (see the in-game `@`/structure tooltip). At least one energy hatch, one maintenance hatch, one module bus, and one matching casing are required; other hatches are optional.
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
