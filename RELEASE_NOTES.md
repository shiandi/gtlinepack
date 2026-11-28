**GTLinePack v0.1.0 — first public release / 首次发布**

[English] Pack an entire GTNH production line into a single multiblock: install machines into Module Buses, feed each row an AE2 encoded pattern, supply raw materials, and the controller runs the chain front-to-back automatically.

[中文] 把整条 GTNH 产线打包进一个多方块结构：在模块仓逐行放入机器 + AE2 编码样板，玩家只供应原料，控制器按“从前到后”的物料分配自动跑完全链。

### Highlights / 功能要点
- **AE2 encoded patterns as recipe source** / AE2 编码样板作为配方来源——exact recipe matching, original quantities only / 精确匹配原配方数量
- **Module Bus tiers T1/T2/T3 = 8/16/32 rows** / 三档模块仓（8/16/32 行）
- **Controller tiers T1(LV) / T2(HV) / T3(IV)**, tier-matched casings, downward bus compatibility / 三档主机，档位对应外壳，向下兼容模块仓
- **Per-module voltage tier + custom parallel** via GT5U OverclockCalculator (perfect OC for multiblocks, vanilla OC for single-blocks) / 每模块电压档与自定义并行：单方块原版超频，多方块主机超频+并行
- **Amperage-aware scheduling** — refuses to start a recipe that would trip the host power limit (OVERLOAD) / 电流防跳电：超限拒启并显示“过载”
- **Runtime maintenance checks** / 运行期维护检查（随机故障需维修）
- **Broad hatch support**: energy (incl. exotic), item buses, fluid hatches, programmable dual-input hatches, ME output hatch/bus / 仓室全支持（含稀有能源仓、可编程双输入仓、ME 输出仓）
- **Rich diagnostics**: per-row tooltips + `/gtlinepack dump` / 丰富诊断信息（悬停 tooltip 与 dump 命令）

### Requirements / 运行环境
- Minecraft 1.7.10 / Forge 10.13.4.1614
- GT: New Horizons 2.9.1+（GT5-Unofficial 5.09.54.275+、StructureLib 1.5.0+、AE2 rv3-beta）

### Notes / 注意事项
- Machine IDs are allocated from `idRangeStart` (default **32620**) in `config/gtlinepack.cfg`; adjust on mod collision (old items/blocks must be re-given after change) / 机器 ID 从配置 `idRangeStart`（默认 32620）起分配，撞号时修改，改后旧物品需重新 give。
- Assembler recipes use integrated circuit **#23** (obscure number, no collision with GT recipes) / 组装机配方统一使用电路 #23 防串配方。

MD5: `e9a345b1266ee1aa466d945b4fbd5692`
