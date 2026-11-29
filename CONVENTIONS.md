
## 删除保护规则（2026-11-29，用户指定）
- 任何删除（文件/目录/历史文件工作区副本）一律 `mv` 到 `/data/dsh/workspace/gtnh/trash/<时间戳>_原名`，禁止直接 rm。
- 执行后必须向用户报告删了什么、去了哪。

## 推送纪律（2026-11-29，用户指定）
- 每完成一个功能更新或修复：**commit → push github dev**（不等用户提醒）。
- 发正式版（用户说"发布 vX.Y.Z"）：dev→master ff → tag → push master+tag → Release。
- 客户端测试包：构建后跑 tools/deploy-client.sh 自动 FTP 推送（游戏关闭时）。

## Workflows 与发版（2026-11-29）
- `.github/workflows/*` 属跟踪文件，任何修改随功能提交一起 push（dev/master）。
- 现存：build-and-test.yml（client-only，编译+格式+产物）、release-tags.yml（tag push 自动构建+Release+jar）。
- 发正式版流程：push tag → release-tags CI 自动出 Release/jar → API PATCH 正文为双语；不手动重复创建 Release。

## 文字颜色规定（2026-11-29，用户指定）
- **描述性文字禁止灰色**（§7/§8）。描述/tooltip/GUI 标签一律用 §f(白)/§e(黄)/§b(青)/§a(绿)/§c(红) 等高对比色。
- 灰色仅允许用于纯诊断 dump 的次要分隔（非面向玩家描述）。

## 提交说明规定（2026-11-29，用户指定）
- git commit / 推送说明一律**精简中文**，一句话说清改了什么（≤约40字），不写长段英文。
- 例：`修复: 缓存仓流体只出不进`、`新增: 高级模块仓多配方轮转`。

## 后台任务防卡死（2026-11-30，用户澄清）
- 允许后台任务，但**任何一条网络/长操作必须有硬超时**，整条流程不得出现无界等待。
- curl/ssh/gradle 一律 `timeout N` 或 `-m`；轮询循环设最大次数+每次短超时；不探测未知/不可达主机。
- 等待后台结果用带超时的 job_output(wait,timeout)，不用无限 sleep/poll；卡住立即 job_kill。
