# ModularUI2 (MUI2) API 与使用场景指南（GTLinePack）

原则：**有轮子就用轮子**。优先复用 MUI2 现成 widget / GT 基类 GUI，不要自绘容器、自造玩家栏、自写同步。

## 0. 打开界面（选对入口，别自造 GuiContainer）
| 场景 | 轮子 | 说明 |
|---|---|---|
| GT 机器/仓室 | 继承 `MTEHatchBaseGui` / `MTEMultiBlockBaseGui` / `MTETieredMachineBlockBaseGui`，覆写 `createContentSection` | 自动带玩家栏、结构错误面板、NEI、同步 |
| 非 GT 方块/TE | `TileEntity implements IGuiHolder<PosGuiData>` + `GuiFactories.tileEntity().open(player, te)` | 见 `TilePatternEncoder` |
| 物品右键 | `ItemGuiFactory` / `GuiFactories.itemStack()` | |
| 实体 | `EntityGuiFactory` | |

- 玩家物品栏：**`panel.bindPlayerInventory()`**（注册玩家槽进容器）。不要手动 `SlotGroupWidget.playerInventory` 当普通 child（不注册槽→空白）。
- 面板尺寸：`panel.size(w,h)` / `defaultPanel(name)`；GT 基类用 `getBasePanelWidth/Height`。

## 1. 槽位（全部用现成 slot widget）
| 需求 | 轮子 |
|---|---|
| 真实物品槽 | `ItemSlot().slot(new ModularSlot(handler, idx).slotGroup(...))` |
| 幽灵/预览输入槽（不耗真实物品） | `PhantomItemSlot` |
| 流体槽 | `FluidSlot` + `FluidSlotSyncHandler(tank)` |
| 只读物品展示 | `ItemDisplayWidget.item(IValue<ItemStack>)` |
| 只读流体展示 | `FluidDisplayWidget` |
| 电路选择 | GT `GhostCircuitSlotWidget` / 自建 `CircuitSelectorWidget`（构建期 syncedPanel） |
| 槽位上限/过滤 | `ModularSlot.slotGroup` + TE `allowPutStack/getSlotLimit` |

- 可能为空的展示值：用固定 `getValueType()` 的 `IValue`（如 `NullableItemValue`），别用默认 DynamicValue（NPE）。

## 2. 布局 / 容器
| 需求 | 轮子 |
|---|---|
| 行/列流式 | `Flow.row()/column()` |
| 绝对坐标 | `ParentWidget` + `.left/.top` |
| 网格 | `Grid` |
| 翻页 | `PagedWidget` + `Controller`（`addPage`/`setPage`），别用 disable 隐藏 |
| 滚动列表 | `ListWidget`（`scrollDirection`） |
| 进度条 | `ProgressWidget` / GT `GTProgressWidget.neiTransferRect(recipeMap)` |

## 3. 文本 / 按钮 / 交互
| 需求 | 轮子 |
|---|---|
| 静态文本 | `TextWidget(IKey.str("..."))` |
| 动态文本 | `IKey.dynamic(() -> ...)`（每帧重读，适合状态/页码） |
| 本地化 | `IKey.lang(key)` |
| 按钮 | `ButtonWidget.onMouseTapped(b -> {...; return true;})` |
| 悬浮提示 | `.tooltipDynamic(tt -> tt.addLine(...))`；需即时刷新时 `markTooltipDirty()` |
| 开关 | `ToggleButton` / `SwitchWidget` |

配色规则：数字/操作文字用 `§f` 高对比；`§7/§8` 只给分隔符。

## 4. 客户端/服务端同步（别自己写包）
| 需求 | 轮子 |
|---|---|
| int/bool/string 同步 | `IntSyncValue`/`BoolSyncValue`/`StringSyncValue` + `syncManager.syncValue(key, v)` |
| 客户端→服务端 | `.allowC2S()`，服务端 setter 里改 TE 并 `markDirty()` |
| 服务端→客户端推送 | 4 参构造 (clientGetter, clientSetter, serverGetter, serverSetter) |
| 物品堆同步 | `ItemCodecs`(Base64 NBT) + StringSyncValue；或真实槽自动同步 |
| 子面板/弹窗 | **构建期** `syncedPanel(...)`，点击只 `openPanel()`（回调里注册会崩） |

状态型布尔（如"主机在不在"）必须双向写 0/1 或实时 getter，不能只写 1。

## 5. NEI 集成
- GT 机器：`GTProgressWidget.neiTransferRect(recipeMap)` 自动接 NEI 转移。
- 非 GT 面板：注册 `IOverlayHandler` 到 `GuiContainerWrapper`，在 `transferRecipe` 里判断面板名后填槽，其余委托 `NEIModularUIConfig.overlayHandler`。（自建编码台已删除，样板获取改走 AE2 扩展样板终端便宜合成。）
- 读配方输入/输出：`handler.getIngredientStacks(r)` / `getResultStack(r)`。

## 6. 常见坑（已踩）
- 玩家栏空白 → 用 `bindPlayerInventory()`。
- 预览 NPE → 固定 getValueType 的 IValue。
- 回调里 syncedPanel → 崩；构建期注册。
- tooltip 不刷新 → markTooltipDirty。
- 文本替换加代码被 spotless 改格式静默失败 → 用 edit 精确插入并 grep 验证。
