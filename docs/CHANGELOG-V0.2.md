# 错题猎人 V0.2 —— 变更说明（可用性重构）

> 目标：不加功能，把 V0.1 工程原型重构为家庭日常可用的安卓 APP。
> 分支：`v0.2`（main 保留 V0.1 不动）。版本：0.2.0（versionCode 2）。
> 锁定版本不变：AGP 8.5.2 / Kotlin 1.9.24 / serialization 1.6.3 / Room 2.6.1 /
> Compose BOM 2024.06.00，minSdk 24 / targetSdk 34。

## 阶段 1 —— 修复阻断性缺陷（P0）

- **拍照闪退**：运行时请求 CAMERA 权限（V0.1 从未请求，Android 6+ 上无权限调
  TakePicture 会抛 SecurityException）；相机临时文件、已处理图、干净题图路径改用
  `rememberSaveable`，旋转与进程重建后可恢复；FileProvider 配置复核无改动
  （cache-path 已有）。根因为代码走查定位，无真机 Logcat，须真机复核。
- **禁止正式版自动 Mock**：`AiSettingsStore` 增加 `mockEnabled` 显式开关（默认关）；
  纯函数 `selectAnalyzer`：已配置代理 → REAL，仅开关开 → MOCK，否则 NONE（仅手动录入）。
  教材目录 Mock 同样只在开关开时可用。
- **代理无 Key 不再返回 Mock**：`MOCK_MODE` 默认由 true 改为 false；真实模式缺 Key 时
  `/v1/analyze` 与 `/v1/textbook/toc` 返回 503 `server_misconfigured`，绝不返回 Mock；
  Mock 只走显式 `MOCK_MODE=true`；`/health` 增加 `key_configured`；
  `/v1/textbook/toc` 接通真实调用 + 结构校验（字段齐全、层级 1–3、页码在 [1, page_count] 内）。
- **AI 连接检测**：`AiConnectionChecker` 调代理 GET /health，返回 provider / model /
  mock 模式 / Key 配置 / 月度用量 / 预算与中文结论；设置页“我的 → AI 设置”可一键检测。
- **模拟错题隔离**：`question.source`（manual/mock/real）+ `analysis_usage.source`；
  列表打标、设置页可查看数量并清理（只删模拟数据与图片，真实数据不动）。
- **原始图与干净题图分离**：`images/original/` 与 `images/clean/` 独立目录；
  `createDraft` 不再把原图默认当干净题图；新增 `saveCleanImage` / `enhanceImage`
  （对比度 1.25 + 亮度 +8 + 饱和度 1.1）/ `maskImage`（框选涂黑）；
  拍照页新增增强、遮挡答案、“设为干净题图”。
- **分析结果按 question_id 持久化**：新增 `analysis_result` 表（questionId 主键、
  analysisJson、source、model、requestId、createdAt，删题级联）+ 非破坏性 Migration 1→2；
  删除 `AppContainer.lastAnalysis`；确认页改为从 Room 读取，进程重启仍可恢复。
- **网络与交互**：`ProxyQwenAnalyzer` 在 `Dispatchers.IO` 执行、可取消（OkHttp
  `call.cancel()`），异常分级为中文提示（超时/断网/401/429/422/502–504）；
  拍照页分析 Job 可取消，取消时告知“上游可能已计费”；提交防抖沿用 analyzing 守卫。
- **PIN 改为可选**：默认关闭，不阻碍启动与使用；已设 PIN 哈希保留，开启后继续有效；
  Onboarding 的 PIN 改为可留空（留空不开启）。

## 阶段 2 —— 全局 UI 重构

- **视觉规范写进 Theme**：主色 #2563EB、页面背景 #F5F7FB、卡片 #FFFFFF、正文
  #172033、辅助文字 #5B6B82、正确 #16A34A、错误 #DC2626、辅助强调 #F59E0B；
  卡片圆角 16dp、页面边距 16dp、正文 16sp、页面标题 24sp；首版统一浅色主题。
  对比度：正文/辅助文字/主色在白色卡片与页面背景上均 ≥ 4.5:1（正确色 #16A34A 仅用于大号/粗体标识与图标）。
  偏离说明：任务给定辅助文字 #64748B 在页面背景 #F5F7FB 上实测为 4.44:1，未达
  4.5:1（ThemeContrastTest 验算发现，CI run 46004038180 首轮因此失败），故加深为
  #5B6B82（白卡 5.4:1、页面背景 5.1:1），其余色值不变。
- **统一组件**（`ui/Common.kt`）：`EhCard`、`EhSectionTitle`、`ScreenTitle`、
  `EhLoadingState`、`EhEmptyState`、`EhErrorState`。
- **Scaffold + 底部导航**：首页、错题本、拍照、复习、我的；仅一级页面显示，
  学生模式与详情/流程页不显示。图标取自 material-icons-core（Home/List/AddCircle/
  Refresh/Person），未新增图标依赖。
- **新增复习专区路由** `review_home`（今日任务、当天新错题订正、自由练习、学习进步）。

## 阶段 3 —— 核心页面重构

- **首页**：今日复习卡片、错题统计（已确认/已掌握/待确认草稿三数）、拍照/相册/
  打印/错题本/教材/纸质批改登记快捷入口。
- **图片处理**：拍照页已含裁剪（拖动框选）、旋转、增强、手动遮挡答案、独立干净题图；
  本阶段统一样式（卡片提示区、标题、边距）。
- **AI 确认**：默认以可读卡片展示识别结果、正确答案、知识点、错点总结，仅点击
  “编辑分析结果”时显示表单；加载/不存在状态齐全；模拟来源继续打标警告。
- **错题库**：全部错题与可展开知识树两种浏览；搜索（题干/答案）、状态筛选
  （全部/草稿/已确认/模拟数据）、模拟打标、批量打印入口（→ PDF 导出）。
- **错题详情**：六区——题面、原始作答（家长端可见）、答案、错点卡、教材关联、复习进度
  （含复习历史与“开始复习这道题”）。
- **复习专区**：今日任务（今日队列前 3 道直达）、当天新错题订正（已确认且未开始复习）、
  自由练习（随机一道 / 去错题库自选）、学习进步（已确认/已掌握/今日待复习）。
- **设置页（“我的”）**：AI 设置（当前模式、用量、保存/清除、一键检测连接）、
  测试模式（模拟开关、模拟数量、查看、清理）、儿童保护 PIN 开关（默认关闭，未设 PIN
  时先设 PIN 再开启）、教材入口、备份/恢复、删除数据；版本号更新为 0.2.0。
- **学生首页 / 复习页**：统一样式与加载/空/错误态；复习页修复了首次加载时
  question 尚未返回即误判“题目不存在”的闪烁问题（加 loaded 守卫）。

## 阶段 4 —— 真实业务验收

- **手动模式全闭环**（CI 单元测试 + 代码级验证）：拍照/相册 → 裁剪/增强/遮挡 →
  手动录入 → 确认保存 → 复习 → 打印，见 implementation-status.md。
- **旧数据迁移验证**：Migration 1→2 非破坏性（ADD COLUMN DEFAULT + 新表）；
  `MigrationTest`（sqlite-jdbc，与迁移同源 SQL）覆盖旧题保留、source 默认 manual、
  用量 source 按 model 前缀回填、analysis_result 字段、删题级联、幂等性。
- **真实千问联调：未完成（BLOCKED——Key 有效、账号在 qwen-turbo 上限流 429）**。
  用户 2026-11-27 先提交一把百炼 Key，两次实测均被 DashScope 以
  `invalid_api_key`（HTTP 401）拒绝；随后新给一把 sk- Key，已验证通过认证，
  但账号在 qwen-turbo 上触发限流：三次调用全部返回 HTTP 429 `limit_requests`，
  含一次等待 120 秒后的重试（request_id：b0d7e8af-7168-9c85-8dd7-bbff8b0cf285、
  9921ee8c-d45d-902f-993a-656c80765b0a、06038b2a-5f3e-9ffa-9cf3-eed46bbaea42）。
  按限流规则已停止调用，不再重试；待账号配额/限流恢复后重跑。不编造真实分析
  证据；交付手动录入 + AI 配置界面（含连接检测），真实联调列入真机验收清单。
  新 Key 仅一次性验证使用、未落盘；用户会把同一把 Key 存进 custom.dashscope
  连接器，存好后先跑连接器验证脚本（`bin/dashscope_chat.py qwen-turbo`）确认
  再执行 Q01 的 3 题；国际站 Key 需另注册 `dashscope-intl.aliyuncs.com` 主机。
- **不造假**：无编造题目、固定测试答案或虚假接口作为真实 AI 接入证据。

## 测试证据

- 代理：`proxy/.venv/bin/python -m pytest test_proxy.py -q` —— **20 passed**
  （本地实测，2026-11-27；含 Q01 契约：错误令牌 401、预算归零 429、节点白名单
  与结构校验、Mock 打标、上游替身直通/非 JSON/500/超时、无 Key 503 不回退）。
- Android：GitHub Actions `v0.2` 分支，`./gradlew assembleDebug testDebugUnitTest
  lintDebug`，见 implementation-status.md 的 CI 记录（run 号与测试数以该文件为准）。
  当前候选 commit 7b75f39：run 46008280664 / 46008290865 build ✅，JVM 单测
  **44/44**，Lint 0 错误；APK 11,488,367 字节，SHA-256
  `0bbebfc6537360b589a9b42aab8b6815be8bb5e9eefe0caef9bf1544dcbfdc45`。
- 模拟器（进行中）：run 46008290865——API 24 任务 `compileDebugAndroidTestKotlin`
  FAILED（`ui-test`/`ui-graphics` 依赖未显式声明 + A04 缺 import）且被工作流
  脚本缺陷误标 success（失败被吞掉，见 implementation-status.md）；API 34 在
  TCG 下 1200 秒内未完成启动。仪器测试本轮未执行。修复在 commit d843298
  （显式声明测试依赖、单行脚本、API 34 改走 macOS/HVF），新轮
  run 46014921637（PR）/ 46014915008（push）在跑；2026-11-27 14:22 UTC 起
  gh CLI 轮询触发 GitHub API 限流（403），已硬停查询，待限流恢复后核对新轮结果。
- 过程说明：阶段 1 首轮 CI（run 46001295516）因 `AnalyzerChoice` 导入包名写错
  （定义在 platform，误从 ai 包导入）编译失败，已修复；第二轮（run 46001854311）
  因底部导航图标 `Book/CameraAlt/School` 属于未引入的 material-icons-extended
  编译失败，已改用核心图标库图标。两次修复提交因 `git add -A` 顺带带上了当时
  工作区内已写好的下一阶段改动，阶段边界以本文件与 implementation-status.md
  的内容划分为准，不以提交划分为准。

## 已知缺陷

- 拍照闪退根因无真机 Logcat 佐证，须真机复核（见真机验收清单）。
- 真实千问联调未完成（BLOCKED——Key 有效、账号在 qwen-turbo 上限流 429，待配额恢复后重跑）；代理真实 TOC 调用未实测（无 Key）。
- 仪器测试（A01–A04/T01）尚未在模拟器上跑通：run 46008290865 编译失败 + API 34 TCG 启动超时；修复在 commit d843298，新轮在跑，待限流恢复后核对。
- API 34 模拟器改走 macOS runner（HVF），分钟按 10 倍计费（约 15 分钟任务 ≈ 150 计费分钟）。
- Room schema 导出目录 `app/schemas` 需一次成功构建后生成。
- 备份恢复：快照含全部实体与教材三表，但教材 PDF 文件本体不在快照 JSON 内
  （V0.1 已知问题，未改）。
- 忘记家长 PIN 仍无找回入口，需清数据重配（V0.1 已知问题，未改）。

## 真机验收清单（待家长）

按“已实现 / 已实测 / 未实测 / 待家长确认”四栏，见 implementation-status.md
“V0.2”一节。关键项：拍照闪退真机复核、手动模式全闭环真机走通、真实千问联调
（Key + 两道不同类型真题）、旧数据从 V0.1 升级验证、打印实测。
