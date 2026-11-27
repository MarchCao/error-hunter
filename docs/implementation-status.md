# 错题猎人 V0.1 —— 实施状态（实际结果为准）

> 四栏口径：**已实现**（代码已写）/ **已实测**（实际跑过，附命令与结果）/ **未实测**（无真机/打印机/凭据，绝不写成通过）/ **待家长确认**。
> 唯一需求基准：`docs/design-doc.txt`（设计书 V0.1）与 `docs/textbook-module-supplement.md`（补充规格）。

## 环境（2026-11-27 实测）

- 开发机：Linux VM，无 Java/Android SDK；sudo 可用；磁盘 141G 空闲；内存 7.7G（构建时可用仅 ~400–600M）。
- 本地安装尝试：Temurin JDK 17.0.21.1（Adoptium tarball）安装成功（`~/jdk17`）；cmdline-tools 11076708 下载成功；
  但 `sdkmanager` 经出口代理间歇失败（`HttpURLConnection.doTunneling` 抛 `NoSuchElementException`，偶发成功一次），
  且 `/tmp`（512M tmpfs）曾被下载占满导致中断。
- **按用户新指令停止本地安装，改走 GitHub Actions 云端构建**：私有仓库 `MarchCao/error-hunter`（已建），
  工作流 `.github/workflows/android.yml`（ubuntu-latest + setup-java Temurin 17 + setup-android v3，
  `./gradlew assembleDebug testDebugUnitTest`，上传 APK 与测试报告为 Artifacts）。
- **阻塞（进行中）**：`gh` 令牌 scopes 为 `gist, read:org, repo`，缺 `workflow` scope，
  push 含 `.github/workflows/` 被远程拒绝（`refusing to allow an OAuth App to create or update workflow ... without workflow scope`）。
  授权步骤（需用户/主代理在浏览器完成，设备码 15 分钟有效）：
  打开 https://github.com/login/device ，输入设备码 **`593E-70D7`**（2026-11-27 约 12:00 生成，过期请重跑 `printf 'n\n' | gh auth refresh -s workflow -h github.com` 取新码），
  授权后执行：`git checkout ci-workflow && git push origin ci-workflow:main`（或 `git cherry-pick` workflow 提交到 main 再推），随后 `gh run watch` 跟踪构建。
  工作流提交已保存在本地分支 `ci-workflow`（commit ea4df5f，内容与 `~/dl/workflow-pending/android.yml` 一致）；`main` 分支已推送全部代码（不含 workflow 文件）；CI 尚未跑过（`gh run list` 为空）。

## 锁定版本（CI run 45991004826 已验证通过）

AGP 8.5.2 / Kotlin 1.9.24 / Gradle 8.7 / Compose BOM 2024.06.00（compiler 1.5.14）/
Room 2.6.1 / Navigation Compose 2.7.7 / kotlinx-serialization 1.6.3 /
minSdk 24 / compileSdk=targetSdk=34。

## M0 技术验证

| 项 | 状态 |
|---|---|
| 项目骨架（单模块、version catalog、Gradle Wrapper） | 已实现 |
| 空 Compose APP 可编译 | 已实测通过（CI run 45991004826，见下） |
| 模拟拍照/PDF/Room | 已实现（代码层）；真机未实测 |
| 百炼接口核查 | 未实测（无凭据；代理为 Mock 模式） |

## M1 本地最小闭环

| 项 | 状态 |
|---|---|
| Room v1：child/question/question_attempt/error_summary/review_state/review_history/print_batch/print_batch_item/analysis_usage/knowledge_node（§6 字段基准，UUID 主键、child_id 隔离、display_no 孩子内唯一不复用） | 已实现 |
| 知识树种子 math-g5-v1：66 节点 / 51 叶，覆盖设计书 §5 全部主题；`curriculum_id=PEP_PROVISIONAL`，明确标“暂定/待核对”；导入校验（ID 唯一/父存在/无环/叶标记） | 已实现；种子 JSON 已过 JVM 单元测试 |
| S01 初次配置（昵称/年级/教材/家长 PIN，PBKDF2 加盐哈希存 EncryptedSharedPreferences） | 已实现 |
| S02 家长首页 | 已实现 |
| S03 拍照/相册/裁剪（TakePicture+FileProvider、Photo Picker、拖动框选裁剪、旋转 90°、EXIF 校正、脱敏副本） | 已实现 |
| S04 分析确认（MockAnalyzer 返回 §4.3 示例结构；可编辑题干/原作答/答案/错点/知识点；草稿 DRAFT→ANALYZING→NEED_CONFIRM→CONFIRMED；SHA-256 图+题干 hash 判重提示不覆盖） | 已实现 |
| S05 知识树与错题库/详情 | 已实现 |
| S06 学生首页与复习（今日最多 3 道，仅最小展示；完整状态机在 M3） | 已实现 |
| S07 学生版 PDF 导出（PdfDocument+Canvas，A4、无答案、无原错图、按节点分组、SAF 保存 + FileProvider 分享 + 系统打印） | 已实现 |
| 手动录入（无网可用） | 已实现 |
| MockAnalyzer 与 ProxyQwenAnalyzer 同接口；代理契约 POST /v1/analyze；proxy/ FastAPI 骨架 + .env.example + 部署说明 + 健康检查 | 已实现 |
| `./gradlew assembleDebug` / `testDebugUnitTest` | 已实测通过：assembleDebug 成功，单元测试 29/29（CI run 45991004826） |
| JVM 单元测试（ReviewEngine/哈希/知识树/Mock 分析/教材页码/TOC 校验/备份加解密） | 已实现；待 CI 运行 |
| 代理测试 `pytest test_proxy.py` | **已实测：6 passed**（2026-11-27 本地 venv：`python -m pytest test_proxy.py -v`，0.54s） |
| 离线录入一题、归类、打印无答案练习卷；重启后数据保留 | 未实测（无真机/模拟器） |

## 教材模块（补充规格，M1 部分）

| 项 | 状态 |
|---|---|
| 三张表（textbook/textbook_chapter/textbook_knowledge_mapping）并入 Room v1 初始 schema（M1 代码尚未提交入库，按补充规格 §4 直接并入 v1，无需 Migration 1→2） | 已实现 |
| SAF 导入 → 私有目录复制 → SHA-256 判重 → PdfRenderer 校验（页数>0，失败不留孤儿文件） | 已实现 |
| 离线阅读（PdfRenderer 翻页/缩放按钮/印刷页码跳转/偏移换算/反查当前页章节与节点） | 已实现 |
| 手动章节/映射（按需细化、多页映射、手动改页码、未映射不阻塞） | 已实现 |
| 错题详情教材跳转入口（多处映射列出由家长选） | 已实现 |
| AI 目录识别 Mock（MockTocRecognizer + TOC 三重关卡 ①②；③ 家长确认在 UI 层） | 已实现 |
| 代理 POST /v1/textbook/toc（Mock 模式） | 已实现；代理测试已实测通过 |
| 家长版 PDF 教材章节/页码 | 已实现（M3 提前完成：家长版有映射即显示；学生版默认不显示，导出时可 opt-in） |
| 备份恢复含教材文件 | 快照已含教材三表；教材 PDF 文件本身随备份归档另行处理，M4 完善 |
| 真实教材导入/阅读流畅度/跳转准确性 | 未实测（待家长真机验收；真实教材绝不进 Git） |

## M2 AI 闭环（可执行部分已实现，真实调用待凭据）

- 拍照裁剪脱敏（已实现）、代理严格校验（客户端 AnalysisValidator + 代理端 validate_analysis，已实现）、
  草稿/错误恢复（草稿状态机已落盘：DRAFT→ANALYZING→NEED_CONFIRM→CONFIRMED；失败/取消回 DRAFT；启动时 ANALYZING 复位为 DRAFT；已实现）、
  预算限流（代理端月度 10 元已实现并计入 usage；APP 端调用前预检、超限阻止新分析、用量记录已实现）。
- 接通真实 TOC 接口（严格校验 + 家长确认 + 预算计入）：代理端路由已就位（Mock 模式），真实千问调用待凭据（M2 后续）。
- 合成图真实调用：未实测（无凭据）。

## M3 复习闭环（可执行部分已实现）

- PIN、学生模式：已实现。
- 复习状态机 D1/D3/D7/D14：引擎已实现并经 JVM 单元测试（T08/T09 场景）；APP/纸质共用提交路径（event_id 幂等、state_revision 核对、冲突仅记历史）：已实现。
- 家长版 PDF：已实现，含教材章节/印刷页码行（有映射才显示）；学生版默认不显示教材章节名，导出时家长可 opt-in。
- 复习页教材反查入口：已实现（复习页显示相关教材跳转按钮）。
- 纸质批次登记：已实现。
- 自动化测试通过、批改不重复推进、答案不泄露：单元测试待 CI；真机未实测。

## M4 真实家庭试用准备（未开始）

安全备份恢复（导出/恢复已实现，跨安装恢复测试未做）、删除（已实现）、真机测试、隐私检查、教材人工核对、20 道作业质量评估：均未实测/待家长确认。

## CI 修复记录（2026-11-27）

- run 45989118249（失败）：`android-actions/setup-android@v3` 在 cmdline-tools 16.0 下尝试安装已下架的 `tools` 包，sdkmanager exit 1。修复：删除该步骤，改用 ubuntu-latest runner 自带 Android SDK（commit 6bf277c）。
- run 45989255692（失败，编译错误 125 处）：根因三类，分三批修复（commits 46bb168 / 9fedbcc / 73434bd）：
  1. kotlinx-serialization 1.7.1 要求 Kotlin ≥ 2.0.0-RC1，与锁定的 Kotlin 1.9.24 冲突。决策：serialization 降到 1.6.3，保持 Kotlin 1.9.24 + Compose compiler 1.5.14 + BOM 2024.06.00 + KSP 1.9.24-1.0.20 整套不变（改动最小）；retrofit 转换器 1.0.0 要求 serialization 1.6.x，1.6.3 满足。升级 Kotlin 到 2.0.21 会连带改 Compose compiler/BOM/KSP，波及面大，不采纳。理由见 docs/ADR.md ADR-CI-01。
  2. Compose 调用错误：OutlinedTextField 位置调用把 label lambda 传到第 3 位形参 modifier 的位置，导致重载解析失败并连锁报 `Unresolved reference: it`（27 处）；Button/OutlinedButton 在已具名 `enabled`（第 3 形参）后又位置传 Modifier（第 2 形参），报 Mixing named and positioned arguments（5 处）。修复：全部改为具名参数调用。其余同形调用（仅具名 onClick 后位置传 Modifier）编译器可正常解析，按最小改动原则未动。
  3. `kotlinx.coroutines.flow.first(flow)` 非法调用（first 是 Flow 扩展函数）：改为 `flow.first()` 并加 import（4 处，均在 LaunchedEffect/scope.launch 挂起上下文内）；ReviewHistoryEntity 是备份快照中唯一缺 `@Serializable` 的实体，补上。
- run 45990375851（编译通过，测试 29 完成、1 失败）：`KnowledgeTreeValidatorTest.bundled seed asset is valid` 报 MissingFieldException。根因：契约 JSON（设计书 §4.3、代理 pydantic、知识树种子）全是 snake_case，Kotlin 类用驼峰属性且无 `@SerialName`、无命名策略，解码缺字段；编码也会发驼峰字段、代理会拒收。1.6.3 没有 JsonNamingStrategy.SnakeCase（1.7.0 才引入），故逐字段加 `@SerialName`：KnowledgeTree 4 处、Analysis 28 处、Toc 13 处（commit 2fd1522）。Room 实体是备份内部往返、两侧一致，未动。
- run 45991004826（✅ 通过，3m55s）：assembleDebug 成功，单元测试 29/29（0 失败 0 错误），APK 与测试报告已上传为 Artifacts。
- APK：`~/workspace/wrong-question-hunter/error-hunter-APK/app-debug.apk`（11 MB，SHA-256 `dbd9fa3f8fc82cf8caa392add75fe65234860a5c27b9950f5465f89c4f8a9f63`；另存 `run-45991004826/app-debug.apk`）。已验证：zip 完整，含 AndroidManifest.xml、14 个 dex、assets/knowledge/math_grade5.json。**未发布到任何网站**（分发位置待家长定；本地交付）。

## V0.2 可用性重构（分支 v0.2，PR #1，禁止直接合 main）

> 任务单：`~/workspace/wrong-question-hunter/docs/project-spec.txt`（Google Doc
> 1sU6k6IenXaYTm14-Yjn37oqpxwZSfRwK）。验收分三层：B01（每 PR）/
> A01–A04（模拟器 API 24 与 34）/ Q01（真实千问独立跑）/ T01–T02（教材）。
> 详细变更见 `docs/CHANGELOG-V0.2.md`；逐用例证据见 QA 报告
> `docs/qa/ErrorHunter_V0.2_QA_Report_20261127_<short-sha>.md`。

### 基线（V0.1，固定）

- CI run 45991004826 成功，单元测试 29/29；APK 11MB，
  SHA-256 `dbd9fa3f8fc82cf8caa392add75fe65234860a5c27b9950f5465f89c4f8a9f63`。
- 拍照闪退复现（代码证据，无真机 Logcat）：V0.1 从未在运行时请求 CAMERA 权限，
  Android 6+ 上无权限调 TakePicture 抛 SecurityException；相机临时文件 URI 只存在
  remember 里，旋转/进程重建会丢失。模拟器无法复现真实相机，如实记录；
  权限拒绝路径由 A01 仪器测试在模拟器上验证，真机复现列入最终 5 分钟验收。
- 固定小数除法结果（钉住）：3.6 ÷ 0.4 = 9，节点 M_DEC_DIV_02（设计书 §4.3 示例）；
  MockAnalyzerTest 与代理 `test_analyze_mock_returns_example` / Q01
  `test_mock_response_is_labeled_mock` 均断言该结果。

### V0.2 候选包（commit 7b75f39，CI run 46008280664 / 46008290865）

- run 46008280664（push）与 46008290865（PR）build ✅ 成功：assembleDebug 成功，
  JVM 单测 **44/44**（0 失败），Lint 0 错误。APK：`error-hunter-v0.2-7b75f39.apk`
  11,488,367 字节，SHA-256
  `0bbebfc6537360b589a9b42aab8b6815be8bb5e9eefe0caef9bf1544dcbfdc45`
  （PR 轮 artifact；push 轮同 commit APK 内容等价，仅 dex 差 4 字节，
  SHA-256 `a20de11626656458f7dac6912879c0da98b96005b5dc2b24affc60a40581397a`）。
  本地 `~/workspace/wrong-question-hunter/error-hunter-APK-v0.2/`。未发布到任何网站；
  不覆盖现有 app-debug.apk。
- 上一候选（commit 8b69137，run 46002969873）：assembleDebug 成功，单元测试 39/39；
  APK 10,646,344 字节，SHA-256
  `f0b81abe489281b1647c9f6da7558c7ca14c63ea1a343473206c5095f91e35a8`。
- run 46008290865 模拟器任务：**API 24 任务“success”是假绿**——
  `compileDebugAndroidTestKotlin` FAILED（3 处未解析引用）、BUILD FAILED，
  但任务结论 success（工作流 script 按行拆成多个 sh -c，`exit $TEST_EXIT`
  在新 shell 展开为空→exit 0，失败被吞掉）。**API 34 任务失败**：TCG 下
  1200 秒内未完成启动（`Timeout waiting for emulator to boot`）。
  仪器测试在本轮从未真正执行，A01–A04/T01 不得以本轮为准。
  修复已在 commit d843298（见下），新轮 PR run 46014921637 / push run
  46014915008 在跑；2026-11-27 14:22 UTC 起 gh CLI 轮询触发 GitHub API
  限流（403 rate limit），已按硬停规则停止查询，待限流恢复后由主代理或
  后续执行核对新轮结果。QA 报告草稿在 `docs/qa/`（候选 SHA 待新轮绿后
  改名定稿）。

### 阶段 1–4（已实现，见 CHANGELOG-V0.2.md）

- P0 缺陷修复、全局 UI（Theme + 底部导航 + 复习专区路由）、核心页面重构
  （首页/图片处理/AI 确认卡片/错题库双浏览/详情六区/复习专区/设置页）、
  PIN 可选默认关闭、Migration 1→2 非破坏性验证。
- 过程说明：阶段 1 首轮 CI（run 46001295516）因 `AnalyzerChoice` 导入包名写错
  编译失败，已修复；第二轮（run 46001854311）因底部导航图标属于未引入的
  material-icons-extended 编译失败，已改用核心图标库图标；第三轮
  （run 46002323153）因 CaptureScreen 批量替换 import 未命中编译失败，已补齐。
  两次修复提交因 `git add -A` 顺带带上了当时工作区内已写好的下一阶段改动，
  阶段边界以 CHANGELOG 与本文件的内容划分为准，不以提交划分为准。

### 任务单新增测试（commit bd187d2，CI 进行中）

- B01：工作流新增 lintDebug 与代理 pytest，上传 APK / 单测报告 / Lint 报告 /
  代理测试日志；关键步骤无 continue-on-error。
- Q01 契约（测试替身）：代理测试 10 → **20 passed**（本地实测 2026-11-27，
  `proxy/.venv/bin/python -m pytest test_proxy.py -q`）。
  真实千问：**BLOCKED——Key 有效、账号在 qwen-turbo 上限流（429），待账号配额/限流
  恢复后重跑**。过程：用户 2026-11-27 先通过安全通道提交一把百炼 Key，两次
  实测均被 DashScope 以 `invalid_api_key`（HTTP 401）拒绝；随后用户新给一把
  sk- Key，已验证通过认证（不再是 401），但账号在 qwen-turbo 上触发限流：
  三次调用全部返回 HTTP 429 `limit_requests`，含一次等待 120 秒后的重试，
  request_id 分别为 b0d7e8af-7168-9c85-8dd7-bbff8b0cf285、
  9921ee8c-d45d-902f-993a-656c80765b0a、06038b2a-5f3e-9ffa-9cf3-eed46bbaea42。
  按限流规则已停止调用，不再重试。绝不造假。另记一条 Key 口径（2026-11-27 备忘）：
  千问只认百炼控制台（华北2）创建的 sk- API Key，RAM 控制台建的 Key 调不了
  千问；用户曾误贴阿里云 AccessKey 到聊天，未保存、未使用，已建议在 RAM
  禁用/重建。新 Key 本次仅一次性验证使用、未落盘；用户会把同一把 Key 存进 custom.dashscope 连接器，存好后先跑
  `python3 ~/workspace/custom-connectors/custom.dashscope/bin/dashscope_chat.py qwen-turbo "Reply with the single word: ok"`
  验证一次（注意：限流未恢复前验证调用本身也可能 429，以脚本实际返回为准），
  再执行 Q01 的 3 题；若 Key 是国际站的，需另注册
  `dashscope-intl.aliyuncs.com` 主机。本环境 Python urllib 到
  dashscope.aliyuncs.com 会超时，验证脚本走 curl，不要改回 urllib。
- A01–A04 / T01 仪器测试：`app/src/androidTest/`（A01 拍照流、A02 异常处理、
  A03 学生隔离与 PIN、A04 PDF 与截图、T01 教材导入），模拟器 API 24 与 34
  跑 `connectedDebugAndroidTest`；截图拉取为附件。
  状态：run 46008290865 仪器测试未执行（编译失败，见候选包一节）；修复在
  commit d843298——androidTest 显式声明 `ui-test`/`ui-graphics` 依赖
  （BOM 对齐）并补 A04 的 `asAndroidBitmap` import；工作流脚本改为单行
  （失败正常传播）；API 34 改走 macOS runner（HVF 硬件加速，arm64-v8a
  镜像），API 24 继续 ubuntu + TCG。**macOS 分钟按 10 倍计费**（约 15 分钟
  任务 ≈ 150 计费分钟），已记入 QA 报告 §8 与最终汇报。
- A01 加固：相机/相册启动无对应应用时接住 ActivityNotFoundException 给提示，不崩溃。

## 待家长确认事项（V0.2 补充）

7. 真实千问测试密钥：用户 2026-11-27 先提交一把百炼 Key，两次实测均被上游以
   `invalid_api_key`（HTTP 401）拒绝；随后新给一把 sk- Key，已验证通过认证，
   但账号在 qwen-turbo 上触发限流（三次调用全部 HTTP 429 `limit_requests`，
   含一次等待 120 秒后的重试，request_id 已记入 Q01 一节）。Q01 真实部分继续
   BLOCKED，待账号配额/限流恢复后重跑。用户会把同一把 Key 存进 custom.dashscope
   连接器；存好后先跑连接器验证脚本确认，再执行 Q01 的 3 题（限流未恢复前
   验证调用本身也可能 429）。注意：不在聊天发明文密钥；Key 未落盘，不得向
   仓库/日志写 Key。
8. 最终候选包真机 5 分钟验收（同一包一次完成：拍一道 → 相机正常返回 →
   确认题面 → 孩子遮答案重做；覆盖有数据的旧版前先检查签名兼容与可用备份，
   不得为装测试包让家长卸载或清数据）。
9. 真实教材到位后才做 T02（未到位则 BLOCKED，不拖住无教材核心包）。
10. 打印机（A04 系统打印预览在模拟器上为 NOT RUN，留给真机验收）。

## 构建 / 测试命令与真实结果

| 命令 | 结果 |
|---|---|
| `cd proxy && python -m pytest test_proxy.py -v` | **6 passed**（2026-11-27，本地） |
| `./gradlew assembleDebug testDebugUnitTest`（Actions） | **已通过**：run 45991004826，assembleDebug 成功，单元测试 29/29 |
| `gh run download 45991004826 --name error-hunter-debug-apk` | 已取回 APK（见上），SHA-256 已核对，zip 完整 |
| `cd proxy && .venv/bin/python -m pytest test_proxy.py -q` | **20 passed**（2026-11-27，本地；Q01 契约测试后） |
| `./gradlew assembleDebug testDebugUnitTest`（Actions，v0.2） | **已通过**：run 46002969873，单元测试 39/39 |
| `./gradlew assembleDebug testDebugUnitTest lintDebug`（Actions，v0.2） | **已通过**：run 46008280664 / 46008290865 build，JVM 单测 **44/44**，Lint 0 错误；APK SHA-256 见候选包一节 |
| `connectedDebugAndroidTest`（模拟器 API 24/34，v0.2） | **未通过**：run 46008290865——API 24 编译失败且被误标 success，API 34 TCG 启动超时；修复在 commit d843298，新轮 run 46014921637（PR）/ 46014915008（push）在跑，待限流恢复后核对 |

## 待家长确认事项

1. 实际教材及版次（当前暂定人教版候选树，待核对后锁定）。
2. 真机型号、Android 版本、打印机。
3. 千问工作空间、具体模型（候选 qwen3-vl-plus）、价格与数据政策；凭据由家长在代理环境变量中提供。
4. 代理部署位置（先本地开发，长期用用户控制的认证 HTTPS 部署）。
5. `workflow` scope 授权已完成（2026-11-27，设备码流程；工作流已推送，CI 已跑通）。
6. 20 道真实脱敏作业质量评估与 30 天家庭试用目标。

## 已知问题

- `ParentHomeScreen`/`LibraryScreen` 曾用条件式 `collectAsState`，已改为 `LaunchedEffect` 收集，避免 Compose 规则违规。
- 备份恢复：快照含全部实体与教材三表，但教材 PDF 文件本体不在快照 JSON 内，恢复后需另行恢复文件（M4 完善）。
- 学生版 PDF：数学排版用 Unicode 文本 + 干净题图；复杂竖式/上下分数依赖题图（设计书 §8 已说明）。
- 忘记家长 PIN 目前无找回入口，需清数据重配（见 README）。
