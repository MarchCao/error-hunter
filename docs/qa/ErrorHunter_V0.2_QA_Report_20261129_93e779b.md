# 错题猎人 V0.2 QA 报告

> 报告命名：`ErrorHunter_V0.2_QA_Report_20261129_93e779b.md`
> 任务单：`docs/project-spec.txt`（Google Doc 1sU6k6IenXaYTm14-Yjn37oqpxwZSfRwK）
> 本报告交小g独立审核，不经家长转述。Mock / 真千问 / 模拟器 / 设备明确分开；
> 失败或缺证据不得标绿。
>
> **本版为预审稿（2026-11-29，commit `93e779b`）**：ConfirmRegressionTest 两项
> 已在离线入口跑过（run 46203883348，见 §4）：1 项 FAIL——确认后关 Activity
> 的崩溃已复现（与 run 46148255433 同一堆栈），1 项 NOT RUN（进程死后没轮到它）。
> 有与本报告同 SHA 的 APK（见 §2，版本化另存为预审包，附校验和与签名证据），
> 不覆盖旧包，**不承诺可升级、不可做家庭验收**：93e779b 与 V0.1 签名不同，
> 不能覆盖安装 V0.1（见 §2/§8）；应用侧导航崩溃未修。

## 1. 候选版本

| 项 | 内容 |
|---|---|
| 候选 Commit | `7b75f39`（分支 `v0.2`；含核心库脱糖修复，代码与 `2b6bd73` 相比仅增脱糖配置）；最新验证 commit `0b06fa0`（主代码与 7b75f39 相同，仅工作流/测试修复，见 §7；APK 见 §2 新增行） |
| 候选 Commit（最新，预审稿） | `93e779b`（qa_mode 互斥入口 + 重开用例分步断言；主代码与 7b75f39 相同，仅测试/工作流/报告，见 §7；有同 SHA 的 APK，见 §2） |
| PR | https://github.com/MarchCao/error-hunter/pull/1（draft，禁止直接合 main） |
| CI Run（PR） | https://github.com/MarchCao/error-hunter/actions/runs/46008290865 |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46019892446（commit `0f76ad7`；主代码与 7b75f39 相同，仅修仪器测试 2 处 import，见 §7） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46085305077（commit `ef05847`；主代码与 7b75f39 相同，仅工作流修复，见 §7） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46087287839（commit `7c75cbb`；build 失败，见 §7——我方类型错误） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46089141772（commit `6dd9ab9`；build 绿，仪器测试首次真正跑起来，见 §4/§6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46091164210（commit `0b06fa0`；build 绿，emulator 任务跑满 60 分钟被取消，0 测试产物，见 §6） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46097094796（commit `b7a7d96`；build 绿，拆分后的两半也双双跑满 60 分钟被取消，0 产物，见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46102489030（commit `1b56639`；build 绿，两个单类诊断任务也双双跑满 60 分钟被取消，0 产物，见 §6） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46107721182（commit `5e6ce44`；build 绿，单方法诊断：第 5 步先失败（timeout 设计起作用），但第 6 步 logcat 导出挂住、任务仍跑满 60 分钟被取消，0 产物，见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46112918364（commit `6ba1c42`；build 绿，emulator 任务 failure（非取消），job 日志可读——**根因：`--tests` 不被 connectedDebugAndroidTest 接受**，见 §6/§7） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46114832076（commit `d63dbeb`；build 绿（JVM 44/44、代理 20 passed），**过滤修好、测试终于真正跑起来**：A01 4 跑 2 过 2 失败、随后进程崩溃；A02 0 跑；a03-a04-t01 0 跑（安装失败），见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46117068099（commit `30e7ef8`；build 绿，两半安装都失败、0 测试，A01 修复没跑到，见 §6） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46119061844（commit `f8dec16`；build 绿；**AOSP 镜像 + 重试生效，两半都真正跑起来**：共 16 个测试执行、9 过 7 失败；A02 仍 0 跑（A01 崩溃截断），见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46121356868（commit `3c8e2b4`；build 绿，**两半模拟器任务都在编译测试代码时失败、0 测试**：A03 引了不存在的 fetchSemanticsNodes，见 §6） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46123341647（commit `a141ffb`；**build 任务失败**：A03 引了不存在的 assertExists——但新加的 compileDebugAndroidTestKotlin 步骤 8 秒就拦住了它，机制已证实有效，见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46125330942（commit `d703202`；build 绿；两半都跑起来：共 16 测试执行、10 过 6 失败；A04 截图已过，A01/A03 仍失败，T01 崩溃在新模拟器上复现，见 §6） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46127590811（commit `b5e536f`；**build 任务失败**：A03 的 waitForNode 改动漏了 import（ComposeTimeoutException 与 onRoot）——编辑脚本的 import 替换因文件中夹了注释行而静默未命中；新加的编译检查 7 秒拦住，见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46129621714（commit `3bfc4c9`；**build 任务失败**：A03 的 printToString 同样要 import（它是 androidx.compose.ui.test 的顶层扩展，不是成员函数）——ComposeTimeoutException 与 onRoot 的 import 已对；编译检查 9 秒拦住，见 §6） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46130708257（commit `81cdf6a`；build 绿；两半都跑起来：共 23 测试执行、17 过 6 失败；A02 终于跑起来、T01 拆分后 5 个全过；A01 权限两处与 A03 三处仍失败，根因已定，见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46132967375（commit `de58083`；build 绿；两半都跑起来：共 23 测试执行、20 过 3 失败；permissionDenied 与 A03 两处已过；剩 3 处根因已定，见 §6） |
| CI Run（PR，再新） | https://github.com/MarchCao/error-hunter/actions/runs/46135188265（commit `b2c4309`；build 绿；a03-a04-t01 整半 13 个全过；a01-a02 半 10 个里剩 2 个，根因已定，见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46137334310（commit `c25daf9`；build 绿；两半都跑起来：共 23 测试执行、21 过 2 失败，与上一轮相同 2 个；A02 根因已定案（见 §7），A01 permissionGranted 仍 15 秒超时，见 §6） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46139523086（commit `d74e76e`；build 绿；两半都跑起来：共 23 测试执行、22 过 1 失败；A02 已过；只剩 A01 permissionGranted，见 §7） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46142376214（commit `bc8b2c2`；build 绿；两半都跑起来：共 23 测试执行、22 过 1 失败；a03-a04-t01 整半 13 个全过（第六轮）；只剩 A01 permissionGranted，见 §7） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46143978613（commit `927fc15`；**build 失败**：E2EProxyTest 引了不存在的 assertDoesNotExist import，compileDebugAndroidTestKotlin 5 秒拦住，见 §7） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46146114938（commit `a7c21a0`；**success**：两半都跑起来，共 23 测试执行、22 过 0 失败 1 跳过——A01 permissionGranted 按设计跳过（模拟器相机返回限制），见 §7） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46154670486（commit `4b38d61`；三个 job 启动 2 秒失败、steps 为空，注解为 spending limit，见 §7） |
| CI Run（PR，最新） | https://github.com/MarchCao/error-hunter/actions/runs/46201705482（commit `93e779b`；build success，两组模拟器 success，confirm-regression/e2e skipped——隔离属实，见 §7） |
| CI Run（dispatch，离线回归） | https://github.com/MarchCao/error-hunter/actions/runs/46203883348（commit `93e779b`，`qa_mode=confirm-regression`；build success，confirm-regression **failure**——崩溃复现，见 §4/§7；e2e skipped） |
| CI Run（push） | https://github.com/MarchCao/error-hunter/actions/runs/46008280664 |
| 候选 APK | 见 §2（版本化保存，不覆盖现有 `app-debug.apk`） |
| 运行时间 | 2026-11-29（UTC+8，下同；离线回归 run 46203883348 于 2026-11-29 08:55–09:02 JST 执行） |
| 设备 / 模拟器 | 模拟器 API 24 与 API 34（GitHub Actions，TCG 软模拟，见 §6 说明）；无真机 |

## 2. 候选包

| 项 | 内容 |
|---|---|
| APK 文件 | `error-hunter-v0.2-7b75f39.apk`（由 CI run 46008290865（PR）的 `error-hunter-debug-apk` artifact 取回后改名；与 `app-debug.apk` 同一文件，不覆盖旧包；push 轮 run 46008280664 的同 commit APK 内容等价，仅 dex 差 4 字节，SHA-256 `a20de11626656458f7dac6912879c0da98b96005b5dc2b24affc60a40581397a`） |
| 大小 | 11,488,367 字节 |
| SHA-256 | `0bbebfc6537360b589a9b42aab8b6815be8bb5e9eefe0caef9bf1544dcbfdc45` |
| versionName / versionCode | 0.2.0 / 2 |
| APK 文件（0f76ad7） | `error-hunter-v0.2-0f76ad7.apk`（由 CI run 46019892446 的 `error-hunter-debug-apk` artifact 取回；主代码与 7b75f39 相同，仅 androidTest import 改动） |
| 大小（0f76ad7） | 11,488,371 字节 |
| APK 文件（ef05847） | `error-hunter-v0.2-ef05847.apk`（由 CI run 46085305077 的 `error-hunter-debug-apk` artifact 取回；主代码与 7b75f39 相同） |
| 大小（ef05847） | 11,488,371 字节 |
| SHA-256（ef05847） | `8194762fcfcceb5c7cc51be64a6533dda970c4d35b11b44d711e42c8756fc102` |
| APK 文件（6dd9ab9） | `error-hunter-v0.2-6dd9ab9.apk`（由 CI run 46089141772 的 `error-hunter-debug-apk` artifact 取回；主代码与 7b75f39 相同，仅工作流/测试修复） |
| 大小（6dd9ab9） | 11,488,263 字节 |
| SHA-256（6dd9ab9） | `730e30eebd91300d77156d6e2bd5ca6a2dd2e1d472d7e2e369d2979b4a0eedaa` |
| APK 文件（0b06fa0） | `error-hunter-v0.2-0b06fa0.apk`（由 CI run 46091164210 的 `error-hunter-debug-apk` artifact 取回；主代码与 6dd9ab9 相同，仅测试/工作流修复） |
| APK 文件（93e779b，预审包） | `error-hunter-v0.2-93e779b.apk`（由 dispatch run 46203883348 的 `error-hunter-debug-apk` artifact 取回后改名；不覆盖旧 `app-debug.apk`；主代码与 7b75f39 相同，仅测试/工作流/报告） |
| 大小（93e779b） | 11,489,607 字节 |
| SHA-256（93e779b） | `3397e896a4396a0d0dfedc4ee702245f05443eaa3761c56a095a2b5247334847` |
| versionName / versionCode（93e779b） | 0.2.0 / 2（V0.1 为 0.1.0-m1 / 1，见下） |
| 签名（93e779b） | v2 签名证书 SHA-256 `AF:20:E7:93:68:09:75:50:DE:DF:61:B1:E7:EA:0E:41:51:2E:6D:A9:9B:69:7C:BA:01:1B:8C:5A:10:FC:E6:30`（SHA-1 `76:AF:83:75:06:33:E3:7D:7A:D9:B4:E2:83:17:4B:1E:59:5C:90:65`）；无 v1 JAR 签名（keytool 报 Not a signed jar file）；仓库无固定 debug keystore，CI 每次生成临时 debug 密钥 |
| 签名比较（与 V0.1） | **不同**：V0.1 v2 证书 SHA-256 为 `4A:A8:03:F9:A6:CB:59:BE:6F:B4:FF:FC:76:B1:13:C8:BD:B8:76:F7:FB:F3:B3:7B:3A:62:0C:58:1A:73:6A:E8`（本地 V0.1 APK 核对，SHA-256 `dbd9fa3f…` 与记录一致）。**93e779b 包不能覆盖安装 V0.1**（Android 会因签名不同拒绝更新）；覆盖升级须用同一签名重新打包并另行证明，见 §8。**本预审包不标可升级。** |
| APK 文件（9506d8f） | **无**——CI 额度用完，`9506d8f` 未构建、无 artifact；不覆盖旧包，不承诺可升级 |
| 大小（0b06fa0） | 11,488,263 字节 |
| SHA-256（0b06fa0） | `77830af7d58405893dbd80bc60b08cd943b2f35bbbe375c5772936e9722d9c20` |
| SHA-256（0f76ad7） | `085730247b9f629311ad22f4e5b42d63710a3ffcb15e8839fb4e3bd984ba24d8` |
| 基线 V0.1（固定） | CI run 45991004826 ✅，单元测试 29/29；APK 11MB，SHA-256 `dbd9fa3f8fc82cf8caa392add75fe65234860a5c27b9950f5465f89c4f8a9f63`；versionName 0.1.0-m1 / versionCode 1；v2 签名证书 SHA-256 `4A:A8:03:F9:A6:CB:59:BE:6F:B4:FF:FC:76:B1:13:C8:BD:B8:76:F7:FB:F3:B3:7B:3A:62:0C:58:1A:73:6A:E8`（本地 APK 核对） |

## 3. 分层结果总览

| 层 | 内容 | 结果 |
|---|---|---|
| B01 | 构建、JVM 单测、Lint、代理单测 | build ✅（run 46091164210，0b06fa0，原始 XML 核对）；JVM 单测 **44/44**；Lint 0 错误；代理单测：**20 passed（CI，见 §4）** |
| A01 | 模拟器：首次启动、拍照 Intent、权限、相册、裁剪、旋转、系统返回、进程重启 | **4 跑 / 4 失败 / 其余 NOT RUN**（run 46089141772；进程崩溃后中断，见 §4 细表） |
| A02 | 模拟器：AI 异常降级、手动录入、并发/反序/重建不串题、重复提交幂等 | TBD |
| A03 | 模拟器：学生端防泄漏、几何题隔离、PIN 开关 | TBD |
| A04 | 模拟器：学生版/家长版 PDF、截图可读性 | TBD |
| Q01 | 代理契约（测试替身）+ 真实千问 | 契约：代理测试 20 passed（本地实测，见 §5）；真实千问 3 题：**PASS**（3/3 判定与节点正确，见 §4；Q1 解释有算术小瑕疵，已如实记录） |
| ConfirmRegression | 确认页回归（run 46148255433 崩溃复现）：Activity 开着时核对落库 + 确认返回后立刻重建重开 | **1 跑 / 1 失败 / 1 未跑**（run 46203883348，离线，见 §4）：`confirmSurvivesActivityRecreate` FAIL——进程崩溃，崩溃已复现（与 46148255433 同一堆栈）；`confirmPersistsWhileActivityOpen` NOT RUN（进程死后没轮到它）。**崩溃未修，不是 PASS。** |
| T01 | 自制 PDF 教材测试 | TBD |
| T02 | 真实教材 | **BLOCKED**（真实教材映射未验证：执行方访问受阻；不拖住无教材核心包） |

## 4. 逐用例结果

### B01（每个 PR：构建、JVM 单测、Lint、代理单测）

| 用例 | 执行步骤 / 命令 | 期望 | 实际 | 证据 | 结论 |
|---|---|---|---|---|---|
| B01-构建 | `./gradlew assembleDebug`（CI） | 成功出 APK | 成功；APK 11,488,263 字节，SHA-256 `77830af7…`（见 §2） | CI run 46091164210 build 任务（commit 0b06fa0） | PASS |
| B01-JVM 单测 | `./gradlew testDebugUnitTest`（CI） | 全部通过 | **44/44 通过，0 失败**（原始 XML 汇总，0 失败/0 错误/0 跳过，与上轮同分布） | `unit-test-reports` artifact（run 46091164210） | PASS |
| B01-Lint | `./gradlew lintDebug`（CI） | 无错误 | 0 错误（lintDebug 在错误时即失败构建；主代码与上轮相同） | `lint-report` artifact（run 46091164210） | PASS |
| B01-代理单测 | `python -m pytest proxy/test_proxy.py -v`（CI + 本地） | 全部通过 | **已验证：run 46085305077 的 `proxy-test-log` 为完整 pytest 输出，20 个用例全部 PASSED，`20 passed, 1 warning in 0.61s`（pytest 9.2.0）。**此前更正（run 46019892446 的 log 只有一行 `No module named pytest`，CI 从未跑过）已由工作流修复（`set -o pipefail` + 显式安装 pytest）解决。本地 20 passed 与之一致。 | `proxy-test-log` artifact（run 46091164210，`20 passed, 1 warning in 0.59s`）；本地命令见 §5 | **PASS（CI + 本地）** |

### A01（模拟器：相机 / 权限 / 相册 / 进程重启）

| 用例 | 执行步骤 / 命令 | 期望 | 实际 | 证据 | 结论 |
|---|---|---|---|---|---|
| A01-首次启动 | 模拟器安装候选 APK，首次启动 | 进首页，不崩溃 | `onNodeWithText("首页")` 命中 2 个节点（首页标题 + 底部导航页签，同名是设计如此）而失败；应用本身已进首页、无崩溃 | `instrumented-test-reports-api24`（run 46089141772） | FAIL（测试选择器歧义；已修为 `onAllNodesWithText("首页")[0]`） |
| A01-权限拒绝 | 撤销 CAMERA 权限 → 点“拍照” → 返回键拒绝 | 给“没有相机权限”提示，不崩溃，可改用相册 | 失败记录为空（`<failure/>` 无信息），用时仅 4.5 秒；随后测试进程崩溃（Process crashed），该用例未完成。崩溃原因未知（本轮无 logcat 产物） | 同上 | FAIL（进程崩溃中断；工作流已加 logcat 导出，新轮复查） |
| A01-拍照取消 | 授予权限 → 点“拍照” → 系统相机打开 → 返回键取消 | 显示“已取消拍照。”，不崩溃 | `onNodeWithText("拍照")` 命中 2 个节点（拍照页按钮 + 底部导航页签）而失败；相机 Intent 未发出 | 同上 | FAIL（测试选择器歧义；已修为 `hasText("拍照") and hasAnySibling(hasText("从相册选择"))`） |
| A01-相册取消 | 点“从相册选择” → 选择器打开 → 返回键取消 | 显示“已取消选择。” | 未执行（测试进程在前一用例后崩溃，中断） | 同上 | NOT RUN |
| A01-进程重启 | 错题库有题 → Activity 重建 → 仍可见；落盘重读 | 不丢草稿 | 未执行（测试进程崩溃后中断） | 同上 | NOT RUN |
| A01-系统返回 | 拍照页按系统返回 | 回首页 | `RootViewWithoutFocusException`：Espresso 等 10 秒窗口未获焦点。TCG 下相机/返回切换极慢是可疑点（本轮单用例 11–25 秒），未定性 | 同上 | FAIL（未定性；新轮复查是否复现） |
| A01-拍照成功返回真实照片 | 真实相机拍照并返回 | 照片导入成功 | 未在模拟器验证 | — | **NOT RUN**（模拟器为虚拟相机；设备验证由 Muse 在已授权设备上做，不让家长装包或试机——小g 2026-11-29 决定；做不了标阻塞） |
| A01-无相机应用 | 启动相机无对应应用 | 给提示，不崩溃 | 代码已加固（try/catch）；模拟器上存在相机应用，未触发该分支 | 代码：`CaptureScreen.launchCamera` | **NOT RUN**（分支未触发；真机无相机时才触发，极少见） |

### A02（模拟器：AI 异常降级与数据正确性）

| 用例 | 执行步骤 / 命令 | 期望 | 实际 | 证据 | 结论 |
|---|---|---|---|---|---|
| A02-未配置 | 未配置 AI → 拍照页 | 分析按钮置灰、手动录入可用 | TBD | instrumented 报告 | TBD |
| A02-两题不串 | 两题分析结果反序写读 | 各自对应自己的题 | TBD | 同上 | TBD |
| A02-重复提交 | 同一 eventId 提交两次 | 第二次不生效，历史仅 1 条，阶段不重复推进 | TBD | 同上 | TBD |
| A02-失败保草稿 | ANALYZING 失败回 DRAFT | 草稿保留，可手动录入 | TBD | 同上 | TBD |
| A02-网络分级 | 超时/401/429/断网/422 | 分级中文提示 | JVM 单测 AiGateTest（mapAnalyzeError）+ 代理 Q01 契约测试覆盖 | JVM 报告 + 代理日志 | PASS（单测层；见 B01） |

### A03（模拟器：学生端隔离与 PIN）

| 用例 | 执行步骤 / 命令 | 期望 | 实际 | 证据 | 结论 |
|---|---|---|---|---|---|
| A03-学生防泄漏 | 学生做题前 | 看不到正确答案与原作答；点“查看答案”后才可见 | TBD | instrumented 报告 | TBD |
| A03-今日新题可重做 | 复习专区 → 当天新错题订正 | 可打开并重做 | TBD | 同上 | TBD |
| A03-几何题隔离 | 无干净图的几何题到期 | 不进今日队列，标记 needsCleanImage | TBD | 同上 | TBD |
| A03-两题独立 | 录入两题 | 错题库各独立、题号 1/2 | TBD | 同上 | TBD |
| A03-PIN 关闭 | PIN 关闭时退出学生模式 | 直接回家长首页，不弹验证 | TBD | 同上 | TBD |
| A03-PIN 开启 | PIN 开启时退出学生模式 | 错 PIN 报错、对 PIN 返回 | TBD | 同上 | TBD |

### A04（模拟器：PDF 与可读性）

| 用例 | 执行步骤 / 命令 | 期望 | 实际 | 证据 | 结论 |
|---|---|---|---|---|---|
| A04-学生版/家长版 PDF | 各导出 10 道题 | 文件生成、PdfRenderer 可打开、家长版分页（≥2 页）、学生版页数 ≤ 家长版 | TBD | instrumented 报告 | TBD |
| A04-截图可读性 | 首页/错题本/详情截图 | 默认配色正文可读 | TBD（截图见 `qa-screenshots-api24/34` artifact；对比度数值：正文/辅助/主色/错误色在白卡与页面背景上均 ≥ 4.5:1，见 JVM ThemeContrastTest） | 截图 artifact + JVM 报告 | TBD |
| A04-系统打印预览 | 进系统打印预览 | 可打开打印预览 | 未在模拟器验证 | — | **NOT RUN**（需系统打印 UI；设备验证由 Muse 在已授权设备上做，不让家长装包或试机——小g 2026-11-29 决定；做不了标阻塞） |
| A04-备份恢复/覆盖安装 | 从旧版覆盖安装保留数据 | 错题/映射/复习历史保留 | 迁移逻辑由 MigrationTest（JVM）覆盖；整机覆盖安装未在模拟器验证；签名已核对：93e779b 与 V0.1 签名不同，不能覆盖安装，见 §8 | JVM 报告 + §2 签名比较 | **NOT RUN**（整机覆盖安装；覆盖升级须用同一签名重新打包并另行证明——设备验证由 Muse 做，不让家长装包或试机） |

### Q01（代理契约 / 真实千问）

| 用例 | 执行步骤 / 命令 | 期望 | 实际 | 证据 | 结论 |
|---|---|---|---|---|---|
| Q01-契约-认证 | 错误令牌 → 401；无令牌 → 401 | error code `unauthorized`，无 analysis | 本地 pytest 通过 | proxy 测试日志 | PASS |
| Q01-契约-预算 | 预算归零 → 429 | error code `budget_exceeded`，无 analysis | 本地 pytest 通过 | 同上 | PASS |
| Q01-契约-结构 | 节点白名单外、非法字段、超长提示、置信度越界 | validate_analysis 拦截 | 本地 pytest 通过 | 同上 | PASS |
| Q01-契约-上游替身 | 上游 200 有效 JSON 直通；非 JSON → 422；500 → 502；超时 → 504 | 状态码与 error code 正确；直通不打 mock 标 | 本地 pytest 通过 | 同上 | PASS |
| Q01-契约-Mock 打标 | Mock 模式响应 | model 以 `mock-` 开头，含“模拟”警告；固定小数除法 3.6 ÷ 0.4 = 9、节点 M_DEC_DIV_02 | 本地 pytest 通过 | 同上 | PASS |
| Q01-契约-无 Key 不回退 | 真实模式无 Key | 503 `server_misconfigured`，无 analysis/chapters | 本地 pytest 通过 | 同上 | PASS |
| Q01-真实千问-3 题 | 需已授权的测试密钥，3 题（草坪与小路面积题脱敏/等价自制题、小数运算、单位/图形题；至少一题只给最终作答） | 记录期望/实际题干/答案/节点、脱敏 request ID、时间、模型、状态、用量 | 已执行 2026-11-28 00:03–00:06 JST，模型 qwen3-vl-plus（文本直调，经 custom.dashscope2 连接器；qwen-turbo 仍限流 429，见下），每题间隔 65 秒。Q1 草坪面积：学生答 12×8=96，模型判错、正确答案 88 平方米、节点 M_AREA_04，request_id chatcmpl-2bb6e54d，用量 317 tokens。Q2 小数除法（只给最终答案 0.9，无步骤）：模型判错、正确答案 9、节点 M_DEC_DIV_02，未编造步骤，request_id chatcmpl-3998b538，用量 281 tokens。Q3 三角形面积+单位换算：学生答 12 平方分米=1.2 平方米，模型判错（面积对、换算错）、正确答案 12 平方分米=0.12 平方米、节点 M_AREA_02，request_id chatcmpl-752888b1，用量 336 tokens。3 题判定与节点全部正确。**如实记录的瑕疵**：Q1 的解释写“小路面积 12 平方米，96−12=88”，小路实际应为 8×1=8 平方米，且 96−12=84≠88——解释推理有算术口误，但最终答案与判定正确。 | `docs/qa/q01-raw-20261127.jsonl`（原始返回逐行）+ `docs/qa/q01-prompts/`（3 题题干） | **PASS**（3/3；Q1 解释口误已备注，不影响判定） |
| Q01-真实闭环 | 同一候选 APK 跑通一条真实闭环 | 端到端真实分析 | 已执行两次（run 46146111415、46148255433）：确认页断言、点“确认并加入错题库”、回到拍照页全部通过；失败在关 Activity 瞬间导航竞态（见 §7）；落库核对（保存后重开）尚未跑到 | §7 两轮 e2e 记录 | **未通过（执行过，不计通过）**：端到端真实闭环已执行、退出时崩了；保存和重新打开未验证。待 confirm-regression 入口验证导航竞态后重跑 |

### T01（无教材即可跑：自制 PDF）

| 用例 | 执行步骤 / 命令 | 期望 | 实际 | 证据 | 结论 |
|---|---|---|---|---|---|
| T01-正常导入 | 自制 3 页 PDF 导入 | 页数 3，SHA 一致 | TBD | instrumented 报告 | TBD |
| T01-判重 | 同一文件再次导入 | SHA 判重命中 | TBD | 同上 | TBD |
| T01-删除重导入 | 删除记录与文件后重导入 | 可重新导入 | TBD | 同上 | TBD |
| T01-损坏 PDF | 损坏文件导入 | 失败，不留孤儿文件 | TBD | 同上 | TBD |
| T01-缺失文件 | 删掉已导入文件后打开 | 报错（上层给“文件缺失”提示） | TBD | 同上 | TBD |
| T01-扫描式 PDF | 图片页为主的 PDF 导入 | 页数正确 | TBD | 同上 | TBD |
| T01-加密 PDF | 加密样本导入 | 明确报错 | 未执行 | — | **NOT RUN**（测试环境无 PDF 加密写出工具，无法自制加密样本） |
| T01-页码换算 | 非连续印刷页码、版本切换 | 换算正确 | JVM 单测 TextbookModuleTest 覆盖页码偏移与章节校验 | JVM 报告 | PASS（单测层） |

### T02（真实教材到位之后）

| 用例 | 结论 |
|---|---|
| 真实教材可读性、页数、渲染、目录/正文偏移、跨章节跳转 | **BLOCKED**（真实教材映射未验证：执行方访问受阻，不是“教材未到位”。教材整本不进仓库/CI/千问；可读后本地跑并记录出版社、年级、上下册、版次、来源文件名与 SHA-256） |

### ConfirmRegression（确认页回归，新增，run 46148255433 崩溃复现）

| 用例 | 执行步骤 / 命令 | 期望 | 实际 | 证据 | 结论 |
|---|---|---|---|---|---|
| ConfirmRegression-confirmPersistsWhileActivityOpen | 合成草稿走“手动录入（不联网）”进确认页，填表点确认、回拍照页；Activity 开着时按题 ID 核对状态 CONFIRMED、错点卡内容、复习状态仅一条；关 Activity 不 sleep | 落库正确；关 Activity 不崩 | 未执行：本轮 runner 先跑 `confirmSurvivesActivityRecreate`，进程在该用例中崩溃，instrumentation 中断，本用例没轮到。XML 只含 1 个 testcase | run 46203883348 的 `instrumented-test-reports-confirm-regression`（tests=1） | **NOT RUN** |
| ConfirmRegression-confirmSurvivesActivityRecreate | 同上确认后立刻 `recreate()`，从错题本打开同一题；重开断言改为先滚动断言题干、再单独滚动断言答案（93e779b，小g 决定） | 无崩溃、内容不丢、“正确答案：9”可见 | **进程崩溃**：`java.lang.IllegalStateException: State must be at least CREATED to move to DESTROYED, but was INITIALIZED`，NavBackStackEntry route=`confirm/{questionId}`，崩在 Activity 销毁时（ReportFragment.onDestroy → NavController.lifecycleObserver），**与 run 46148255433 的 e2e 崩溃同一堆栈、同一路由**。utp 日志：`Process crashed while executing confirmSurvivesActivityRecreate`。崩溃已在离线入口复现（不联网、不调千问、无 sleep）；**这是复现，不是 PASS，应用未修**。重试未重跑：attempt1 的 XML 与最终 XML 内容相同——有 XML 即不重试，机制正确 | run 46203883348 的 `instrumented-test-reports-confirm-regression`（tests=1, failures=1, 20.348s）+ `logcat-confirm-regression`（含崩溃报告） | **FAIL（崩溃复现）** |

独立入口：`confirm-regression` 任务（workflow_dispatch + `qa_mode` 必填 choice、默认 `confirm-regression`，与 e2e 互斥，只筛 `ConfirmRegressionTest`，不起代理、不调千问、不用 Secret；needs: build 先编译；一台 API 24 模拟器跑两项；验收附两条具名测试的 XML 与设备关闭前的 logcat）。小g 预审 9506d8f 指出旧矩阵白名单里没有该类、e2e 只跑 E2EProxyTest，额度重置后原样跑矩阵即使绿也不会验证这个崩溃，故单独立口。**本轮已执行一次**：run 46203883348（dispatch，`qa_mode=confirm-regression`，93e779b），build success，confirm-regression 任务 failure，e2e skipped——隔离与互斥在实践中属实。

## 5. 原始证据链接

- PR：https://github.com/MarchCao/error-hunter/pull/1
- CI run（PR）：https://github.com/MarchCao/error-hunter/actions/runs/46008290865
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46019892446（commit 0f76ad7）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46085305077（commit ef05847）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46089141772（commit 6dd9ab9）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46091164210（commit 0b06fa0）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46097094796（commit b7a7d96）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46102489030（commit 1b56639，诊断轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46107721182（commit 5e6ce44，诊断 2 轮；重复轮 46107695380 同样取消）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46112918364（commit 6ba1c42，诊断 3 轮，根因已定）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46114832076（commit d63dbeb，过滤修复轮）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46117068099（commit 30e7ef8，A01 修复轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46119061844（commit f8dec16，AOSP + 重试轮）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46121356868（commit 3c8e2b4，修复验证轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46123341647（commit a141ffb，assertExists 修复轮）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46125330942（commit d703202，UiDevice 前夜轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46127590811（commit b5e536f，UiDevice 修复轮）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46129621714（commit 3bfc4c9，printToString 轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46130708257（commit 81cdf6a，权限+折叠线轮）
- CI run（PR，再新）：https://github.com/MarchCao/error-hunter/actions/runs/46132967375（commit de58083，授权核查轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46135188265（commit b2c4309，测试种子轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46137334310（commit c25daf9，种子图+等待重试轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46139523086（commit d74e76e，onAllNodes+语义树快照轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46142376214（commit bc8b2c2，前台切换轮）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46143978613（commit 927fc15，E2E 接线轮——build 失败，见 §7）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46146114938（commit a7c21a0，import 修复轮——success，22 过 1 跳过）
- 端到端 run（workflow_dispatch）：https://github.com/MarchCao/error-hunter/actions/runs/46146111415（commit a7c21a0，第一次 e2e——测试失败，代理侧已跑通一次真实调用，见 §7）
- 端到端 run（workflow_dispatch）：https://github.com/MarchCao/error-hunter/actions/runs/46148255433（commit fca60fd，第二次 e2e——确认入库已成功，崩在 Activity 销毁时，见 §7）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46154670486（commit 4b38d61，三个 job 启动 2 秒失败，注解 spending limit，见 §7）
- CI run（PR，最新）：https://github.com/MarchCao/error-hunter/actions/runs/46201705482（commit 93e779b，build success，两组模拟器 success，confirm-regression/e2e skipped，见 §7）
- CI run（dispatch，离线回归）：https://github.com/MarchCao/error-hunter/actions/runs/46203883348（commit 93e779b，qa_mode=confirm-regression；build success，confirm-regression failure——崩溃复现，见 §4/§7；e2e skipped）
- CI run（push）：https://github.com/MarchCao/error-hunter/actions/runs/46008280664
- Artifacts（同次 CI）：`error-hunter-debug-apk`、`unit-test-reports`、`lint-report`、`proxy-test-log`、`instrumented-test-reports-api24`、`instrumented-test-reports-api34`、`qa-screenshots-api24`、`qa-screenshots-api34`
- 本地代理测试：`proxy/.venv/bin/python -m pytest test_proxy.py -q` → **20 passed**（2026-11-27）
- 本地 JVM 单测基线（上一候选）：run 46002969873，39/39

## 6. 环境与说明

- 构建：Gradle Wrapper + 锁定环境（AGP 8.5.2 / Kotlin 1.9.24 / serialization 1.6.3 / Room 2.6.1 / Compose BOM 2024.06.00，minSdk 24 / targetSdk 34），未为测试升级。
- 模拟器：GitHub Actions `reactivecircus/android-emulator-runner@v2`，API 24（ubuntu-latest，TCG 软模拟）与 API 34（macOS，arm64-v8a 镜像）。API 24 在 TCG 下可正常启动；API 34 在 TCG 下 1200 秒内未完成启动（run 46008290865 boot 超时），故改走 macOS runner——分钟按 10 倍计费（约 15 分钟任务 ≈ 150 计费分钟），成本影响见 §8。Linux runner 无 KVM（action 报告硬件加速不可用，以 `-accel off` 启动即被模拟器拒绝）。
- **API 34 在 macOS 上同样无法启动（run 46014921637 与 46019892446 两轮相同报错）**：macos-latest（macos-26-arm64，Hosted Compute Agent）上模拟器启动即报 `HVF error: HV_UNSUPPORTED`、`qemu-system-aarch64-headless: failed to initialize HVF: Invalid argument`，adb 始终找不到设备，空等 1200 秒 boot 超时。该镜像舰队不暴露 HVF，非偶发；2026-11-28 起改 pin macos-15 并把 macOS 的 boot 超时收紧为 300 秒（见 §7）。API 24 本轮编译已通过（2 处 import 修复有效），模拟器已启动，但在安装 APK 时 `ShellCommandUnresponsiveException`（设备无响应），0 个测试执行，属 TCG 基础设施问题（见 §8）。
- **run 46085305077 更新**：macos-15 第三轮仍报相同的 `HVF error: HV_UNSUPPORTED`（23:59:09 启动即死，300 秒超时后失败，仅烧 5 分钟），确认该舰队两个镜像均无 HVF；**API 34 模拟器已放弃**，矩阵只剩 API 24，API 34 行为改由 API 24 模拟器 + Muse 的设备验证覆盖（小g 2026-11-29 决定）。API 24 第二轮仍在安装阶段失败（`Failed to install split APK(s)` + `ShellCommandUnresponsiveException`，安装任务从 00:04:28 挂到 00:11:08 约 6.5 分钟后失败，0 测试；AGP 默认 adb 超时 5 分钟是可疑点，已在 `app/build.gradle.kts` 加 `adbOptions.timeOutInMs = 15 分钟`，新轮验证）。
- **run 46008290865 的 API 24 任务“success”是假绿**：`compileDebugAndroidTestKotlin` FAILED（3 处未解析引用）、`BUILD FAILED`，但任务结论为 success。根因是工作流脚本按行拆成多个 `sh -c` 执行，跨行 shell 变量不保留，`exit $TEST_EXIT` 在新 shell 里展开为空→ exit 0，失败被吞掉。已改为单行脚本，失败正常传播；本报告只认有原始报告/日志佐证的结论，不认该轮的 API 24“success”。
- 模拟器相机为虚拟相机/系统相机应用，不是真实相机；“拍照成功返回真实照片”与“系统打印预览”由 Muse 在已授权设备上验证，不让家长装包或试机（小g 2026-11-29 决定）；做不了标阻塞，不以编译或模拟器通过冒充真机通过。
- 固定小数除法结果钉住：3.6 ÷ 0.4 = 9，节点 M_DEC_DIV_02（MockAnalyzerTest、代理测试、Q01 契约测试均断言）。
- 拍照闪退基线：V0.1 从未在运行时请求 CAMERA 权限（Android 6+ 上无权限调 TakePicture 抛 SecurityException）；模拟器无法复现真实相机，如实记录；权限拒绝路径由 A01 在模拟器上验证；真机复现由 Muse 在已授权设备上验证（小g 2026-11-29 决定）。

## 7. 本轮修复记录（阻塞顺序）

- run 46004038180 build 失败：`ThemeContrastTest > body text on page background meets 4_5_to_1`（44 测试 1 失败）。根因是真实无障碍缺陷：辅助文字 #64748B 在页面背景 #F5F7FB 上为 4.44:1，未达 4.5:1。修复：辅助文字加深为 #5B6B82（白卡 5.4:1、页面背景 5.1:1），同步更新 Theme、测试与 CHANGELOG 的偏离说明。
- run 46004038180 emulator 失败：Linux runner 无 KVM，模拟器以 `-accel off` 启动即报错拒绝运行，adb 轮询至 600 秒超时。修复：`ANDROID_I_WANT_MY_TCG=yes` 强制 TCG 软模拟，boot timeout 1200、任务超时 60 分钟；模拟器任务只在 PR 上跑（避免 push+PR 双倍运行）。
- run 46005895301 build 失败（Lint）：`Could not find androidx.compose.ui:ui-test-junit4:`。根因：version catalog 的 ui-test-junit4 无版本号、依赖 BOM 对齐，但 platform(bom) 约束只声明在 implementation 配置上，androidTestImplementation 解析不到版本。修复：在 androidTestImplementation 再声明一次 platform(bom)。
- run 46006972552 / 46006980947 build 失败（Lint）：14 个错误全是 NewApi，`java.time`（LocalDate/ZoneId，Repository 与 ReviewEngine 共 14 处调用）要求 API 26，当前 minSdk 24。V0.1 从未跑过 Lint，该问题一直潜伏；API 24/25 真机运行到日期代码时会崩溃（NoClassDefFoundError）。修复：开启 `isCoreLibraryDesugaringEnabled`，加 `desugar_jdk_libs 2.0.4`（AGP 8.5.2 对应版本，非锁定版本升级）。修复后 run 46008280664 / 46008290865 build 全部成功，Lint 0 错误，JVM 单测 44/44。
- run 46008290865 emulator (24) 失败（**且被误标 success，见 §6**）：`compileDebugAndroidTestKotlin FAILED`，3 处未解析引用——`onAllNodesWithText`（A01:108）、`assertDoesNotExist`（A03:4）、`asAndroidBitmap`（A04:110）。根因：androidTest 只声明了 `ui-test-junit4`，未显式声明 `ui-test`（前两者所在 artifact）与 `ui-graphics`（后者所在 artifact），且 A04 缺 `asAndroidBitmap` 的 import。修复：catalog 增加 `ui-test`/`ui-graphics`（BOM 对齐，无版本号），`androidTestImplementation` 显式声明两者，A04 补 import。仪器测试在本轮从未真正执行（编译即失败），A01–A04/T01 均以新轮重跑结果为准，不得引用本轮“success”。
- run 46008290865 emulator (34) 失败：TCG 下 API 34 模拟器 1200 秒内未完成启动（`Timeout waiting for emulator to boot`，adb 轮询 `sys.boot_completed` 始终未就绪）。修复：API 34 改走 macOS runner（HVF 硬件加速，arm64-v8a 镜像）；API 24 继续 ubuntu + TCG。macOS 分钟按 10 倍计费，成本影响见 §8。
- 旧轮 46006599012 / 46006607897 因 docs-only 提交 supersede 已取消；轮 46006980947（PR）因脱糖修复 supersede 已取消，其 build 同样因 Lint 14 个 NewApi 失败。
- run 46014921637 emulator (24) 失败：androidTest 编译仅剩 2 处 Unresolved reference——`onAllNodesWithText`（A01:108）、`assertDoesNotExist`（A03:4）。d843298“补 ui-test 依赖”未命中根因：依赖本就经 ui-test-junit4 传递到位（`onNodeWithText` 等均正常解析）。真因经 Compose 1.7.0 官方源码核对：① `onAllNodesWithText` 是 `SemanticsNodeInteractionsProvider` 的扩展函数，须显式 import；② `assertDoesNotExist` 是 `SemanticsNodeInteraction` 的成员函数，import 该符号本身即非法，删 import 即可。修复：commit 0f76ad7（A01 补 import、A03 删 import）。本轮（46019892446）编译已通过，证实根因正确。
- run 46019892446 emulator (24) 失败：编译通过、模拟器已启动，但安装 APK 时 `Failed to install split APK(s)` + `ShellCommandUnresponsiveException`（adb shell 无响应），原始 XML 显示 tests=0，一题未跑。属 TCG 基础设施问题，非代码失败；新轮重跑观察。
- run 46085305077 emulator (24) 失败（同一点第二轮）：安装任务从 00:04:28 挂到 00:11:08（约 6.5 分钟）后同样 `ShellCommandUnresponsiveException`，0 测试。AGP 默认 adb 超时为 5 分钟，与挂死时长吻合；修复：`app/build.gradle.kts` 加 `adbOptions.timeOutInMs = 15 * 60 * 1000`（Int；7c75cbb 曾误写 Long 导致构建失败，见下一条，6dd9ab9 改回）。
- **run 46089141772 emulator (24)：安装成功，仪器测试首次真正跑起来**（15 分钟 adb 超时修复有效）。4 个测试执行、4 个失败，随后测试进程崩溃（`Test run failed to complete. Instrumentation run failed due to Process crashed.`，00:56:24），其余 18 个测试（A01 剩余 2 个 + A02/A03/A04/T01 全部）未跑。4 个失败：①首次启动——`onNodeWithText("首页")` 命中 2 节点（标题+导航页签）；②拍照取消——`onNodeWithText("拍照")` 命中 2 节点（按钮+导航页签）；③系统返回——`RootViewWithoutFocusException`（10 秒未获焦点，TCG 慢是可疑点）；④权限拒绝——失败记录为空，进程随即崩溃，原因未知（本轮无 logcat）。①②是测试选择器歧义、应用本身无问题；③④未定性。
- **run 46091164210 emulator (24)：跑满 60 分钟任务超时被取消（conclusion: cancelled），0 测试产物。** build 任务绿（JVM 44/44、代理 20 passed、Lint 0 错误）；emulator 任务从 01:03:41Z 跑到约 02:06Z，job 日志取不到（`log not found`）、无 instrumented 报告、无 logcat（`if: always()` 上传步骤未产出产物）。本轮 A01–A04/T01 全部 NOT RUN，无任何用例级证据。最可能的原因（未证实）：22 个测试在 TCG 下全量跑本就逼近 60 分钟上限（上轮 4 个测试约 6 分钟，约 1.5 分钟/个，22 个约 33 分钟 + 启动 5.5 + 安装 6 + 构建 5 ≈ 50 分钟，波动即超时）；另一可能是某单个测试挂死，但无日志无法定性，不得把“超时”写成“挂死”。修复：按测试类拆成两个并行 emulator 任务（A01+A02 / A03+A04+T01），各跑一半用例，见 §7。
- **run 46097094796 emulator (24)：拆分后的两半也双双跑满 60 分钟被取消（conclusion: cancelled），0 测试产物、job 日志取不到。** build 任务绿。两半各 10–12 个测试，按上轮速度（4 个测试约 6 分钟）应在 35 分钟内跑完；同时超时说明不是“套件太长”，而是某处挂死——或 `--tests` 过滤未生效、两半实际各跑了全量 22 个（无日志无法区分）。本轮 A01–A04/T01 仍全部 NOT RUN。诊断：下一轮只跑 A01 与 A02 各一个类（A02 无相机/权限/系统 UI 流程、最干净），见 §7。
- **run 46102489030 emulator (24) 诊断轮：diag-a01（A01 6 个）与 diag-a02（A02 4 个）两个单类任务也双双跑满 60 分钟被取消（conclusion: cancelled，job 140847832468 / 140847832739），0 测试产物、job 日志取不到（API 404）。** build 任务绿。A02 无相机/权限/系统 UI 流程，4 个测试也挂满一小时——**挂点不在任何具体测试类，在公共环节（启动/安装/测试 APK/共用 setUp）或环境本身**。回归窗口 6dd9ab9→0b06fa0 只有 A01 测试选择器改动 + logcat 导出步骤，两者都不可能让 A02 单跑挂死（上轮 46089141772 即 6dd9ab9，4 个测试约 6 分钟跑完），故更可能是环境侧变化（TCG/模拟器镜像/emulator-runner），而非代码。本轮 A01–A04/T01 仍全部 NOT RUN。诊断 2：下一轮只跑 A02 的一个方法，并给 gradlew 加 timeout 1500 秒（步骤失败而非任务取消，`if: always()` 上传才能留下部分证据），见 §7。
- **run 46107721182 emulator (24) 诊断 2：第 5 步“Run instrumented tests on API 24 (diag-one)”先失败（conclusion: failure）——timeout 1500 设计起作用，步骤失败而非任务取消；但第 6 步“Dump logcat”挂住约 17 分钟（`adb logcat -d` 在 adb 无响应时一直等），上传步骤跑不到，任务最终仍跑满 60 分钟被取消（conclusion: cancelled），0 测试产物、job 日志取不到（API 404）。** build 任务绿。重复轮 46107695380（15aaf87）同样取消。单方法 25 分钟未跑完，挂点不在 A02 四个方法间的相互影响、也不在相机/权限流程；但第 5 步失败到底是超时（exit 124，测试挂死）还是断言本身失败，仍无日志可分——须等下一轮带证据的产物。修复：logcat 导出与 adb pull 各加 timeout 60（commit 8a81f9f，已推），下一轮应能走完上传步骤、留下 logcat 与测试报告。
- **run 46112918364 emulator (24) 诊断 3：任务 failure（非取消），job 日志终于可读（4974 行），根因已定——gradlew 在 20 秒内 BUILD FAILED：`Problem configuring task :app:connectedDebugAndroidTest from command line. > Unknown command-line option '--tests'.`** `--tests` 只能过滤 JVM 单测任务，`connectedDebugAndroidTest` 根本不认它。**所以 46097094796（拆分两半）、46102489030（单类诊断）、46107721182/46107695380（单方法诊断）四轮“挂满 60 分钟”全是假象：gradlew 20 秒就失败了，之后是 `adb logcat -d` 在 adb 无响应时一直等、把任务拖到 60 分钟取消、0 证据。之前“某测试挂死 / 过滤未生效”的猜测全部作废——过滤是语法错误，测试一个都没跑。** 本轮 A01–A04/T01 仍 NOT RUN（测试未启动）。logcat 产物 136 字节压缩、解开 0 字节（adb 无输出）。修复：改用 `-Pandroid.testInstrumentationRunnerArguments.class=<类>[,<类>...]`（逗号分隔，支持 #方法），恢复拆分矩阵；timeout 1500 与 logcat timeout 60 保留——正是它们让本轮拿到了日志。
- **run 46114832076 emulator (24) 过滤修复轮：build 绿（JVM 单测 44/44 原始 XML、代理 20 passed、Lint 0 错误）；过滤终于生效，测试真正跑起来（numtests=10）。a01-a02 任务：A01 跑了 4 个——`firstLaunchShowsHomeWithoutCrash` PASS（8.8 秒）、`systemBackFromCaptureReturnsHome` PASS（12.5 秒；0b06fa0 的选择器修复有效，两处旧失败均已过）、`permissionGrantedCameraCancelReturnsWithoutCrash` FAIL（68.3 秒，NoActivityResumedException，Espresso.pressBack() 在系统相机前台、应用 Activity paused 时抛错，A01:94）、`permissionDeniedShowsGuidanceWithoutCrash` FAIL（3.2 秒，空失败）；随后 `INSTRUMENTATION_RESULT: shortMsg=Process crashed.`，余下 6 个测试（A01 另 2 个 + A02 4 个）没跑，A02 本轮 NOT RUN。a03-a04-t01 任务：0 测试——安装失败（`Failed to install split APK(s)` + `ShellCommandUnresponsiveException`，BUILD FAILED in 7m 58s），基础设施问题（与 run 46089141772 的 API 24 安装失败同一现象），非代码失败。** 修复：permissionDenied 在 `pm revoke` 前先 `am force-stop`（revoke 会杀掉运行中的应用进程致 runner 报 Process crashed）；三处系统前台返回键（权限弹窗/系统相机/相册选择器）改 `Espresso.pressBackUnconditionally()`（espresso-core 3.6.1 已提供）。
- **run 46117068099 emulator (24) A01 修复轮：两半安装都失败（`Failed to install split APK(s)` + `ShellCommandUnresponsiveException`，BUILD FAILED in 6m 51s / 8m 15s），0 测试，A01 修复根本没跑到。** build 任务绿。安装失败统计（API 24 TCG）：46019892446 失败、46089141772 成功、46114832076 一半成功一半失败、46117068099 两半失败——约一半概率，基础设施抖动，非代码问题。logcat 证据：google_apis 镜像在后台跑 GMS/YouTube 的 dex2oat 编译，与本就极慢的 TCG 抢 CPU。修复：① target 改 default（AOSP、无 GMS；应用只用 Room/Compose/本地能力，不需要 Play 服务）；② connected 任务失败时重试一次（尝试 1 的 XML 先拷 attempt1/ 另存产物，免得重试掩盖第一次的真实失败）。
- run 46085305077 emulator (34) 失败（第三轮，macos-15）：启动 5 秒后即 `HVF error: HV_UNSUPPORTED`，300 秒超时失败。确认 macos-26 与 macos-15 两个镜像的舰队均无 HVF；修复：**从矩阵删除 API 34**，停止白烧 10 倍计费的 macOS 分钟；API 34 覆盖改由 API 24 模拟器 + 真机验收，见 §8。
- run 46085305077 build：代理测试首次在 CI 真正跑通（`20 passed, 1 warning in 0.61s`，pytest 9.2.0），pipefail 修复有效；JVM 单测 44/44、Lint 0 错误。
- run 46087287839 build 与 emulator 双双失败：根因是我方错误——`adbOptions.timeOutInMs` 在 AGP Kotlin DSL 里是 Int 类型，我写成 `15L * 60L * 1000L`（Long）导致脚本编译失败（`Type mismatch: inferred type is Long but Int was expected`，build.gradle.kts:27）。修复：改回 `15 * 60 * 1000`（Int）。本轮 A01–A04/T01 仍 NOT RUN（构建都没过），以新轮为准。
- run 46089141772 A01 选择器歧义：`onNodeWithText("首页")`/`onNodeWithText("拍照")` 各命中 2 个节点（页面标题/按钮与底部导航页签同名，属正常 UI 设计）。修复：A01 补 `hasAnySibling`/`hasText` import；“首页”断言改 `onAllNodesWithText("首页")[0]`（标题先于导航栏组合）；“拍照”按钮改 `hasText("拍照") and hasAnySibling(hasText("从相册选择"))` 精确定位。断言意图未削弱。
- run 46089141772 测试进程崩溃无证据：工作流 emulator 任务加 `adb logcat -d` 导出（`logcat-api24` artifact，`if: always()`），新轮崩溃时才有据可查。
- run 46091164210 超时 0 产物：emulator 任务按测试类拆成两个并行任务（矩阵新增 `group`/`tests` 维度：a01-a02 跑 A01CaptureFlowTest + A02ErrorHandlingTest；a03-a04-t01 跑 A03 + A04 + T01），`connectedDebugAndroidTest` 加 `--tests` 过滤，产物名带 group 后缀防冲突；各自 60 分钟上限内应能跑完。若某一半仍超时，即可定位到那一半。
- run 46097094796 两半同时超时：拆分未解决问题——半套件也跑满 60 分钟，排除“套件太长”；可能为某测试挂死或 `--tests` 过滤未生效。诊断：矩阵临时改为两个单类任务（diag-a01 只跑 A01CaptureFlowTest 6 个、diag-a02 只跑 A02ErrorHandlingTest 4 个）；A02 通过而 A01 挂死则挂点在 A01 的权限/相机流程，两半都挂死则挂点在公共环节（启动/安装/测试 APK/共用 setUp）。诊断完成后按结果恢复正常矩阵。
- run 46102489030 两个单类任务也同时超时：A02（无相机/权限/系统 UI 流程）4 个测试也挂满一小时，挂点不在任何具体测试类，在公共环节或环境本身。诊断 2：矩阵改为单个任务、只跑 A02 的一个方法（`unconfiguredShowsManualEntryAndDisablesAi`），并给 gradlew 加 `timeout 1500`（25 分钟）——超时则步骤失败而非任务取消，`if: always()` 的 logcat/XML 上传步骤才能跑到、留下部分证据；单个方法也挂死则挂点在启动/安装/setUp，不在测试体。诊断完成后按结果恢复正常矩阵。
- run 46107721182 诊断 2 部分起作用：第 5 步先失败（timeout 设计有效），但第 6 步 logcat 导出本身挂住约 17 分钟（adb 无响应时 `adb logcat -d` 一直等），上传跑不到、任务仍 60 分钟取消、0 产物。修复：logcat 导出加 `timeout 60`，adb pull 也加 `timeout 60`（8a81f9f，已推）；下一轮应能走完上传步骤、留下 logcat 与测试报告，再分超时还是断言失败。
- run 46112918364 根因已定（我方错误）：`--tests` 不被 `connectedDebugAndroidTest` 接受，gradlew 20 秒 BUILD FAILED；四轮“60 分钟挂死”全是该语法错误 + logcat 挂住的叠加假象，测试一个都没跑。修复：改用 `-Pandroid.testInstrumentationRunnerArguments.class=<类>[,<类>...]`，恢复拆分矩阵（a01-a02 / a03-a04-t01），新轮验证；timeout 1500 与 logcat timeout 60 保留。
- run 46114832076 过滤修复轮：测试真正跑起来——A01 4 跑 2 过（firstLaunch、systemBack；选择器修复有效），2 失败（permissionGranted：系统相机前台时 pressBack 抛 NoActivityResumedException；permissionDenied：pm revoke 杀进程致 Process crashed、A02 没跑起来），a03-a04-t01 安装失败 0 测试。修复：revoke 前先 force-stop；系统前台返回键改 pressBackUnconditionally（见上条）。
- run 46117068099 A01 修复轮：两半安装都失败、0 测试，A01 修复没跑到（安装抖动约一半概率）。修复：target 改 default（AOSP、无 GMS）+ connected 任务失败重试一次（尝试 1 的 XML 另存 attempt1/ 产物）。
- **run 46119061844 AOSP + 重试轮：AOSP 镜像 + 重试生效，两半都真正跑起来（尝试 1 即装上并跑完、尝试 2 逐项复现同一结果，失败是确定性的、不是抖动）。共 16 个测试执行、9 过 7 失败：A01 4 跑 2 过（firstLaunch、systemBack 仍 PASS）2 失败（permissionGranted：pressBackUnconditionally 在 A01:103 仍抛 NoActivityResumedException——该方法内部仍走 ViewInteraction、同样要求 RESUMED Activity；permissionDenied：空失败，随后 Process crashed，A01 另 2 个 + A02 4 个没跑）；a03-a04-t01 12 跑 7 过 5 失败（pinDisabledExit、studentCannotSeeAnswer、pinEnabledExit、screenshotsSaved、importNormalPdf）。** 修复：① TestSeed.shell() 阻塞读完命令输出（根因：executeShellCommand 是异步的，旧版 close() 不等命令完成，launchHome 先启动、force-stop/revoke 随后落地杀掉活进程——logcat 时间线为证）；② 三处系统前台返回键改注入式 sendKeyDownUpSync(KEYCODE_BACK)；③ PinStore 在 API 24/25 用 Mac 手算 PBKDF2-HmacSHA256 回退（与平台输出逐字节一致，PinHashTest JVM 对照）；④ A03 三处进入学生模式后 waitUntil 等节点出现（LaunchedEffect 异步加载，加载完成前队列卡片与退出按钮不存在）；⑤ A04 在 API 24 改用 UiAutomation.takeScreenshot()（captureToImage 依赖的 PixelCopy.request 重载不存在）；⑥ T01 importNormal 的 libpdfium SIGSEGV 本轮不修（见 §8 未解决项）。
- **run 46121356868 修复验证轮：两半模拟器任务都在编译测试代码时失败（BUILD FAILED in 2m 38s / 2m 40s），0 测试。唯一错误：A03StudentIsolationTest.kt:5 `Unresolved reference: fetchSemanticsNodes`（我方错误：waitForNode 引的符号在 Compose 1.7.0 的 androidx.compose.ui.test 里不存在）。build 任务绿——因为它只编应用 + JVM 单测，androidTest 源码根本没编，错误要等模拟器任务才暴露。** 修复：waitForNode 改用 try/catch + assertExists（同包已证实可编）；build 任务新增 `compileDebugAndroidTestKotlin` 步骤，测试代码坏了直接在 build 任务失败，不再白烧模拟器分钟。
- **run 46123341647 assertExists 修复轮：build 任务失败——A03StudentIsolationTest.kt:5 `Unresolved reference: assertExists`（我方错误：assertExists 与 assertDoesNotExist 同理，是 SemanticsNodeInteraction 的成员函数，import 本身非法；assertIsDisplayed 才是 Assertions.kt 顶层扩展）。但新加的 compileDebugAndroidTestKotlin 步骤在 build 任务里 8 秒就拦住了它（上一轮要等模拟器任务烧 2.5 分钟才暴露），机制已证实有效。** 修复：删 assertExists 的 import，直接调用成员函数。
- **run 46125330942 d703202 轮：build 绿（编译检查通过）；两半都跑起来，共 16 测试执行、10 过 6 失败。进展：A04 截图已过（UiAutomation.takeScreenshot 回退有效）、PIN 回退已过（pinEnabledExit 不再抛 NoSuchAlgorithmException）。仍失败 6 个：A01 permissionGranted——sendKeyDownUpSync 抛 SecurityException（INJECT_EVENTS 权限测试进程没有）；A01 permissionDenied——仍空失败 + Process crashed（logcat：force-stop 落地时 UiAutomationConnection.shutdown 抛“Calling from not trusted UID”，即杀进程本身就会让 runner 报崩溃，与 revoke 前是否 force-stop 无关）；A03 三处 waitForNode 10 秒超时（节点始终不出现——异步加载假说不成立，队列数据本身经 todayQueue 直调是通的，问题在界面侧，原因待查）；T01 importNormal——同一 libpdfium SIGSEGV 在新模拟器上复现（tombstone 相同 PC），不是单次抖动。** 修复：① pressSystemBack 改 UiDevice.pressBack()（加 uiautomator 2.3.0 依赖）；② permissionDenied 删 revoke/force-stop、A01 加 @FixMethodOrder 固定顺序（permissionDenied 跑在 permissionGranted 之前，靠新装默认未授予状态走弹窗；pm grant 不杀进程可保留）；③ waitForNode 超时时把当前语义树打进失败信息，下轮可看清停在哪个界面；④ T01 合一用例拆成 importNormalPdfDedup 与 deleteThenReimportSamePdf 两个（定位崩溃在首次导入还是删除后重导入）。
- **run 46127590811 b5e536f 轮：build 任务失败——A03StudentIsolationTest.kt:143 `Unresolved reference: ComposeTimeoutException`、:148 `onRoot`（我方错误：waitForNode 改动只改了函数体，import 替换因文件中夹了 assertExists 的注释行而静默未命中，脚本的断言又只查了函数体里的符号，没查 import 是否落地）。但新加的 compileDebugAndroidTestKotlin 步骤 7 秒就拦住了它，0 测试、没烧模拟器分钟。** 修复：补上两行 import（ComposeTimeoutException、onRoot）。
- **run 46129621714 3bfc4c9 轮：build 任务失败——A03StudentIsolationTest.kt:150 `Unresolved reference: printToString`（我方错误：printToString 是 androidx.compose.ui.test 的顶层扩展函数，不是 SemanticsNodeInteraction 的成员，须 import——与 assertExists 正好相反）。ComposeTimeoutException 与 onRoot 的 import 已对，编译检查 9 秒拦住，0 测试。** 修复：补 `import androidx.compose.ui.test.printToString`。
- **run 46130708257 81cdf6a 轮：build 绿（JVM 单测 47/47、代理 20 passed）；两半都跑起来，共 23 测试执行、17 过 6 失败。进展：A02 终于真正跑起来（3 过 1 失败）、T01 拆分后 5 个全过（libpdfium SIGSEGV 本轮未复现——此前三轮复现后本轮通过，仍留观察）。仍失败 6 个：A01 permissionDenied 与 permissionGranted——都是 UiDevice.pressBack() 在弹窗/相机前超时（InteractionController Timed out waiting 1000ms），前台窗口没换，应用 Activity 处于 paused，断言报 No compose hierarchies；permissionGranted 里 shell pm grant 已执行但没生效（请求权限时系统弹窗仍出现、相机没打开）；A02 unconfigured——分析按钮在折叠线以下，直接断言报未显示；A03 三处 waitForNode 超时——语义树诊断已证实：测试停在家长首页，“进入学生模式”按钮在 y=660~700、视口高 640，折叠线以下，直接 performClick 点不到也不抛错。** 修复：① permissionDenied 改点弹窗“拒绝”按钮（UiAutomator，resourceId 定位、文本兜底）；② permissionGranted 改 UiAutomation.grantRuntimePermission（替代 shell pm grant）；③ 两处系统窗口收起后用 waitUntil 等节点出现（不用 waitForIdle 立即断言）；④ A02 三处断言前 performScrollTo；⑤ A03 三处进学生模式改 enterStudentMode（performScrollTo 再点）。
- **run 46132967375 de58083 轮：build 绿（JVM 单测 47/47、代理 20 passed）；两半都跑起来，共 23 测试执行、20 过 3 失败。进展：permissionDenied 已过（点“拒绝”按钮有效）、A03 的 pinDisabledExit 与 studentCannotSeeAnswer 已过（performScrollTo 有效）、T01 5 个全过（libpdfium 崩溃连续两轮未复现）。仍失败 3 个：A01 permissionGranted——UiAutomation.grantRuntimePermission 在 API 24 上不存在（NoSuchMethodError，该 API 是 API 26 才有的，我方错误：没核 API 级别就用了）；A02 unconfigured——performScrollTo 报找不到任何节点（按钮直接不在树里：没进拍照页、或 AI 已配置导致文案变了，待下轮语义树诊断）；A03 pinEnabledExit——退出后断言“首页”命中 2 个节点（标题 + 底部导航页签，与 A01 firstLaunch 同一歧义）。** 修复：① grantCameraPermission 改回 shell pm grant + 关旧弹窗 + checkPermission 核查（失败时把 pm 输出打进失败信息）；② A02 点“拍照录题”前先 performScrollTo，等按钮时加语义树诊断；③ pinEnabledExit 的“首页”断言改 onAllNodesWithText("首页")[0]。
- **run 46135188265 b2c4309 轮：build 绿（JVM 单测 47/47、代理 20 passed）；两半都跑起来，共 23 测试执行、21 过 2 失败。a03-a04-t01 整半 13 个全过（A03 全部、A04 全部、T01 全部；libpdfium 崩溃连续三轮未复现）。仍失败 2 个：A01 permissionGranted——pm grant 已核查生效、相机应已打开，但 waitForText 的 lambda 只 catch AssertionError，相机收起前应用仍 paused、assertExists 抛 IllegalStateException（No compose hierarchies），waitUntil 第一轮就 abort、没重试；A02 unconfigured——语义树定案：无图时 CaptureScreen 树里只有“拍照/从相册选择”，分析按钮与手动录入按钮只在 processed != null 后才渲染，测试没给图所以等不到。** 修复：① waitForText 改 catch Exception（重试无语义树的中间态），相机返回等 15 秒；② 加最小测试缝：AppContainer.testCaptureSeedPath（仅测试用，消费一次即清）+ CaptureScreen 首进时加载种子图（走同一条 loadPreview），A02 先经 fileStore.processBytes() 存合成图再进拍照页——AI 仍是未配置状态，测的是真实按钮逻辑。
- **run 46137334310 c25daf9 轮：build 绿（JVM 单测 47/47、代理 20 passed）；两半都跑起来，共 23 测试执行、21 过 2 失败，与上一轮相同 2 个（两次尝试均确定性复现）。a03-a04-t01 整半 13 个全过（第四轮全过）。仍失败 2 个：A01 permissionGranted——等“已取消拍照。”15 秒超时（ComposeTimeoutException，A01CaptureFlowTest.kt:66/129；本轮失败信息里没有语义树，分不清是相机没收起、回来了但文案不对、还是返回键把拍照页也退了）；A02 unconfigured——语义树定案：种子图已加载（树里有“题目预览”与旋转/增强/裁剪/遮挡按钮），按钮“发送给千问分析（未配置 AI）”也在树里，但 waitForAnalyzeButton 用 onNodeWithText + substring 等，提示文案“未点击‘发送给千问分析’前，图片不会上传。”也含同一子串，命中 2 个节点一直抛 AssertionError、等满 10 秒超时——按钮一直在，等待逻辑错了（我方错误：没数清树里有几个同子串节点）。** 修复：① waitForAnalyzeButton 改 onAllNodesWithText 计数（≥1 个就算）；② A01 的 waitForText 超时时把当前语义树打进失败信息，下轮直接看树定位。
- **run 46139523086 d74e76e 轮：build 绿（JVM 单测 47/47、代理 20 passed）；两半都跑起来，共 23 测试执行、22 过 1 失败。A02 unconfigured 已过（onAllNodes 计数修复有效）。a03-a04-t01 整半 13 个全过（第五轮全过）。只剩 1 个：A01 permissionGranted——等“已取消拍照。”15 秒超时；本轮新增的语义树快照报 No compose hierarchies（按返回键 15 秒后应用仍未恢复，Activity 仍 paused），即系统相机一直盖在前台、回调从未触发。最可能的原因：TCG 下系统相机启动慢，点拍照后固定睡 8 秒就按返回，键落在还没切走的本应用上，相机随后才打开并一直盖在前台。** 修复：TestSeed 新增 waitForForegroundSwitch()（轮询 UiDevice.currentPackageName，确认已切出本应用再按返回键，20 秒没切走报当前包名）；permissionGranted 改先等前台切换再按返回。
- **run 46142376214 bc8b2c2 轮：build 绿（JVM 单测 47/47、代理 20 passed）；两半都跑起来，共 23 测试执行、22 过 1 失败。a03-a04-t01 整半 13 个全过（第六轮全过）。只剩 1 个：A01 permissionGranted——即使先确认相机已打开（waitForForegroundSwitch 通过）再按返回，等“已取消拍照。”15 秒仍超时、语义树仍报 No compose hierarchies。五轮同一症状，定案：模拟器上的系统相机应用不响应注入的返回键，TCG 环境限制，不是应用缺陷（应用未崩溃；取消回调代码已核对：TakePicture ok=false 时置“已取消拍照。”）。** 处置：permissionGranted 改为分层验证——模拟器上只验证“相机打开且不崩溃”（waitForForegroundSwitch 通过即算），取消返回步骤在模拟器上跳过（Assume，XML 计 skipped，不算失败）、真机上仍严格断言；取消返回以真机 5 分钟验收为准（任务单已定）。不再为模拟器相机返回烧 CI 轮次。
- **端到端（Q02）接线已完成（2026-11-28 21:14，用户已在 GitHub 仓库加好 Secret `DASHSCOPE_API_KEY`，已核对存在）：新增仪器测试 E2EProxyTest（App 配代理 `http://10.0.2.2:8000`＋令牌、Mock 关、种子图、点“发送给千问分析”、等确认页≤120 秒、断言正确答案 9／节点 M_DEC_DIV_02／无模拟标记、点确认入库、落库核对 source=real 且 model=qwen3-vl-plus）；workflow 新增 e2e 任务（仅 workflow_dispatch 触发，needs: build；runner 本机起 uvicorn，Secret 进代理 env，令牌 job 内生成并同时传给代理与仪器参数；上传测试报告＋代理 usage.db）。**
- **run 46143978613 927fc15 轮：build 失败，0 测试。原因是我方错误：E2EProxyTest 引了 `import androidx.compose.ui.test.assertDoesNotExist`，该符号不存在——assertDoesNotExist 是 SemanticsNodeInteraction 的成员函数（与 assertExists 同类），直接调用、不许 import；这条区分早已记在测试 API 清单里，我写新文件时没对照。build 任务的编译检查 5 秒拦住（门有效），e2e 任务因 needs: build 未跑。** 修复：删掉该 import 一行；重新推送并重新触发 e2e。
- **run 46146114938 a7c21a0 轮：success。两半都跑起来，共 23 测试执行、22 过 0 失败 1 跳过——A01 permissionGranted 按设计跳过（Assume；模拟器相机返回限制，取消返回留给真机验收）。分层验证生效，PR CI 首次全绿（无失败）。**
- **端到端 run 46146111415（a7c21a0，第一次 e2e）：build 绿，e2e 任务失败。代理侧已跑通：usage-e2e.db 有 1 条记录，模型 qwen3-vl-plus、状态 OK、1806 输入 + 404 输出 tokens、¥0.006——App→runner 代理→真实千问的调用链本身是通的。测试失败是我方错误：等确认页的 waitUntil 条件里用了 assertExists，它抛 AssertionError（不是 Exception），catch (e: Exception) 抓不住，第一轮就 abort，根本没等到确认页出现（与 A01 早期 waitForText 只 catch AssertionError 的教训同类、反向）。** 修复：两处 waitUntil 条件改用 onAllNodes 计数（不抛 AssertionError），与 A02 的 waitForAnalyzeButton 同款；重新推送并重新触发 e2e。
- **端到端 run 46148255433（fca60fd，第二次 e2e）：build 绿，e2e 任务仍失败，但已走到最后一步。代理侧第二次真实调用 OK（qwen3-vl-plus、1806+419 tokens、¥0.0061）。测试的确认页断言、点“确认并加入错题库”、回到拍照页全部通过；失败在 Activity 销毁时：Navigation 2.7.7 抛 IllegalStateException——confirm 路由的 NavBackStackEntry 在 INITIALIZED 状态就被销毁（“State must be at least CREATED to move to DESTROYED”）。即确认入库本身已成功，崩在测试收尾关 Activity 的瞬间，疑似 navigate→pop 后导航未落定就销毁的竞态。** 修复：测试在回到拍照页后先 waitForIdle 再睡 1 秒、让导航落定才关 Activity；若仍崩，则按应用侧导航问题定位（落库核对尚未跑到，下轮看）。
- **run 46150447574 / 46150452222 / 46152608056（9638f00，第三次 e2e 触发及 PR 轮）：CI 未启动，0 测试。三个 run（push/PR/dispatch）+ 一次 rerun + 一次新触发，全部任务都在启动约 2 秒后失败，steps 为空、无日志、日志包为空、check-run 无任何注解；GitHub Status 当时显示全部正常。代码侧无从解释：9638f00 只改了 E2EProxyTest 与 QA 报告，未动 workflow，且同一 workflow 在 26 分钟前的 fca60fd 轮是绿的。已核实原因：用户 Billing 截图（2026-11-28 23:27）显示 11 月 Linux 用量 1,462.67 分钟（11/27：305 分钟；11/28：1,157.67 分钟）、macOS 52 分钟（11/27：45 分钟；11/28：7 分钟），macOS 按 10 倍计 520 分钟，合计约 1,983 分钟，免费额度 2,000 分钟基本用完；22:36 起任务在分配 runner 前被拦下。** 处置：加付款方式后按量计费（Linux $0.006/分钟、macOS $0.062/分钟，一次 e2e 约 $0.15–0.30）或等 12 月 1 日额度重置，恢复后重新触发；9638f00 的修复本身已推送，无需改代码。
- run 46014921637 / 46019892446 emulator (34) 连续失败：macos-26-arm64 镜像舰队 `HVF error: HV_UNSUPPORTED`，模拟器进程启动即死，两轮相同。修复：API 34 改 pin macos-15，boot 超时按矩阵拆分（macOS 300 秒、TCG 1200 秒），失败不再白烧 20 分钟；若 macos-15 仍报 HV_UNSUPPORTED，则确认该舰队无 HVF，API 34 改由 API 24 模拟器 + 真机验收覆盖（见 §8）。
- run 46019892446 build 任务“假绿”第二例：代理测试步骤 `pytest … | tee proxy-test.log` 的管道退出码取 tee（恒 0），且 `proxy/requirements.txt` 没有 pytest，`proxy-test-log` 只有一行 `No module named pytest`，build 仍 success。修复：步骤内加 `set -o pipefail`，并显式 `pip install … pytest`；本报告 B01-代理单测已更正为 NOT RUN（CI），本地 20 passed 不变。
- **run 46154670486 注解已查（4b38d61）：GitHub 原文 spending limit（“recent account payments have failed or your spending limit needs to be increased”），三个 job 启动 2 秒失败、steps 为空；与 Billing 用量结论一致（11 月约 1,983/2,000 分钟）。** 处置：9506d8f 推送触发的新一轮 PR 同样会因额度启动失败，不是代码问题；额度恢复（加付款方式或 12 月 1 日重置）后重新触发。
- **确认页回归用例（9506d8f）：按 PR 最新指令（本地回归，不等额度重置）写 ConfirmRegressionTest 两用例：合成草稿、不联网、不调千问；Activity 开着时按题 ID 核对 CONFIRMED/错点卡/复习状态仅一条，关 Activity 不 sleep；确认返回后立刻 recreate 从错题本重开核对。** 本地 0 项执行：无 system-image、无 adb、无 /dev/kvm、可用内存约 382MB；Gradle wrapper 下不到 8.7（Java TCP 被沙箱挡）；本地 .m2 是电视项目版本，缺 error-hunter 依赖；静态核对已做（括号平衡、import 对照 API 清单、DAO/实体字段名、全量标签文本）；结果已回帖 PR #1。
- **小g 预审 9506d8f：独立回归入口缺失：小g 核对 android.yml：两组 API 24 矩阵用类名白名单，都没有 ConfirmRegressionTest；e2e 任务只跑 E2EProxyTest（会调千问）；额度重置后原样跑矩阵即使绿也不会验证这个崩溃。** 修复：新增 confirm-regression 任务（workflow_dispatch，只筛 ConfirmRegressionTest，与 e2e 分开，不起代理、不调千问、不用 Secret；needs: build 先编译；一台 API 24 模拟器跑两项；安装抖动沿用矩阵同款重试一次；上传具名 XML + logcat）；离线已备，未执行。
- **小g 预审 0c39f99（2026-11-29 00:53 JST，PR #1）：三点已按此改（本轮静态核对，未 dispatch、未调千问、未动预算）：① workflow_dispatch 加必填 choice `qa_mode`（默认 `confirm-regression`；明确选 `real-e2e` 才跑 e2e 任务、才读 DASHSCOPE Secret；默认路径不读 Secret；两任务互斥，点一次 Run workflow 不会同时开两台模拟器）；② logcat 采集移进 emulator script（模拟器退出前采，timeout 60；尝试 1 与重试分别留 XML/logcat；保留原退出码；只在尝试 1 没产出任何测试 XML 时重试——安装/设备连接失败才重跑，业务断言失败不重跑掩盖）；③ 预审稿两处更正（T02 改“真实教材映射未验证（执行方访问受阻）”；真实图片那轮 E2E 实际执行过、退出时崩了，保存和重新打开未验证，不计通过——见 §4 Q01-真实闭环）。另有一点未改、待用户裁决：小g 要求“所有还需设备验证的项目由我执行，不留家长真机步骤”，与已定的约 5 分钟家长真机验收冲突，本稿仍保留真机验收行，等用户定。**
- **run 46200778902（4598cf6，onRoot import 修复轮）：build 任务 success——`compileDebugAndroidTestKotlin` 已通过，import 修复有效；两组普通模拟器仍在跑且不含 ConfirmRegressionTest，不能当这两项的结果（小g 08:17 核对）。** 本轮（93e779b）的 PR run 46201705482 同样 build success、两组模拟器 success；confirm-regression/e2e 在推送/PR 事件下均为 skipped——qa_mode 隔离在实践中属实。
- **小g 决定 2026-11-29 08:17（PR #1 评论 7247336088）：提交离线入口，不手动运行旧配置。** ① 提交 qa_mode 单独一个 commit、回 SHA、不合并；默认 confirm-regression、另设 real-e2e，两任务互斥、离线不读模型 Secret、依赖编译通过，日志模拟器关闭前收集；重开用例改为先滚动断言题干、再单独滚动断言答案；当前入口不要 dispatch；新 SHA 编译和隔离复核后，仅在现有免费额度/已授权环境内安排一次离线回归，不重跑整套、不调千问。② 设备验收不让家长装包或试机，由 Muse 在已授权设备/模拟器留实际证据；`recreate()` 只算 Activity 重建，称重开后仍保留须再做不清数据的关闭后新启动并核对同一题；做不了标阻塞；不以编译或模拟器通过冒充真机通过；旧版覆盖升级须另外证明图片、教材映射、复习历史保留。③ 交付不覆盖旧包；预审稿可另存新版；只有同提交 APK 时才按版本 + 短 SHA 另存预审包并附校验和、签名与证据；无同 SHA 只交报告、不标可升级或已验收；公开 PR 不贴私人 Drive 链接或材料。**执行**：qa_mode + 重开用例改动已单独提交 93e779b（2 文件，71 增 35 删），静态核对全过（YAML 可解析、互斥、离线无 Secret、三脚本 bash -n 全过），已回帖 PR #1（issuecomment-7247447252）；93e779b 的 PR run 编译与隔离已复核（见上条）；按决定 dispatch 一次离线回归（见下条）。用户已授权按小g指示进行、无需逐项确定。
- **run 46203883348（93e779b，离线回归 dispatch，`qa_mode=confirm-regression`）：build success；confirm-regression 任务 failure；e2e skipped。原始 XML 核对：tests=1, failures=1, errors=0, skipped=0——只跑了 `confirmSurvivesActivityRecreate`（20.348 秒），`confirmPersistsWhileActivityOpen` 未执行。失败即崩溃复现：`IllegalStateException: State must be at least CREATED to move to DESTROYED, but was INITIALIZED`，NavBackStackEntry route=`confirm/{questionId}`，Activity 销毁时（ReportFragment.onDestroy → NavController.lifecycleObserver），与 run 46148255433 的 e2e 崩溃同一堆栈、同一路由；utp 日志 `Process crashed while executing confirmSurvivesActivityRecreate`。离线、不联网、不调千问、无 sleep——回归用例的设计目的已达成：崩溃可确定性复现，应用侧修复现可定位。重试未重跑：attempt1 XML 与最终 XML 内容相同（有 XML 即不重试，机制正确）。** 下一步：定位导航根因并修应用代码，再用同一入口重跑验证。

## 8. 未解决问题、影响及下一步

| 问题 | 影响 | 下一步 |
|---|---|---|
| Q01 真实千问 3 题已 PASS（qwen3-vl-plus），qwen-turbo 仍限流 | qwen-turbo 账号限流持续（2026-11-28 00:0x 仍 429，request_id 6669b78f；另有一次 60 秒 curl 超时属传输问题）；产品模型 qwen3-vl-plus 有余量，3 题已通。Q1 模型解释有算术口误（见 §4），判定本身正确 | 真实闭环（端到端）仍待跑；qwen-turbo 限流如需恢复由用户在百炼控制台确认额度/提额。Key 口径：旧 custom.dashscope 连接存的仍是无效 Key 且页面不让改，已另建 custom.dashscope2 存有效 Key；Key 不落盘、不贴聊天 |
| T02 真实教材映射未验证（执行方访问受阻） | 教材真实映射、跨章节跳转未验证；不影响无教材核心包 | 执行方能读到教材后本地跑 T02，记录出版社/版次/SHA-256 |
| A01-拍照成功返回真实照片 NOT RUN（模拟器虚拟相机） | 相机真实返回链路无设备证据 | 设备验证由 Muse 在已授权设备上做，不让家长装包或试机（小g 2026-11-29 决定）；做不了标阻塞 |
| A04-系统打印预览 NOT RUN | 打印预览链路无设备证据 | 设备验证由 Muse 在已授权设备上做（如需打印），不让家长装包或试机；安装前检查签名兼容与可用备份 |
| A04-整机覆盖安装 NOT RUN | 从 V0.1 覆盖安装保留数据未在整机验证（迁移逻辑已有 MigrationTest） | 签名已核对：93e779b 与 V0.1 签名不同，不能覆盖安装（见 §2）；覆盖升级须用同一签名重新打包并另行证明错题/映射/复习历史保留 |
| T01-加密 PDF NOT RUN | 加密样本导入路径未验证 | 有加密样本工具后再补，或以损坏样本的失败路径为近似证据（不冒充） |
| API 34 模拟器已放弃 | macos-26 与 macos-15 两个镜像、三轮（run 46014921637、46019892446、46085305077）全部 `HVF error: HV_UNSUPPORTED`，模拟器启动即死，0 测试；该舰队不暴露 HVF，非偶发 | 已从矩阵删除，不再烧 macOS 分钟；API 34 行为改由 API 24 模拟器 + Muse 的设备验证覆盖（小g 2026-11-29 决定：设备验证由我执行） |
| API 24 模拟器安装已通，测试 4 跑 4 失败 + 进程崩溃 | run 46089141772：安装成功（15 分钟超时有效），4 个测试执行、4 个失败（2 个选择器歧义已修、1 个焦点超时未定性、1 个随进程崩溃中断），其余 18 个未跑；崩溃原因未知（无 logcat） | 选择器修复 + logcat 导出已推，新轮验证；若崩溃复现，用 logcat 定根因；若焦点超时复现，评估 TCG 慢 vs 真问题 |
| API 24 全量套件跑满 60 分钟超时 | run 46091164210：emulator 任务被取消，0 测试产物、job 日志取不到；22 个测试在 TCG 下全量跑逼近 60 分钟上限（未证实是超时还是某测试挂死） | 已拆成两个并行任务（A01+A02 / A03+A04+T01），新轮验证；若某一半仍超时，定位到那一半再拆或只认真机验收 |
| API 24 拆分后两半同时超时 | run 46097094796：a01-a02 与 a03-a04-t01 双双跑满 60 分钟被取消，0 产物、日志取不到；半套件按上轮速度应在 35 分钟内跑完，排除“套件太长”，疑为某测试挂死或 `--tests` 过滤未生效（未证实） | 诊断轮：只跑 A01 / A02 各一个类，新轮验证；按结果定位挂点或恢复正常矩阵 |
| API 24 单类诊断任务也同时超时 | run 46102489030：diag-a01 与 diag-a02 双双跑满 60 分钟被取消，0 产物、日志 404；A02 无相机/权限/系统 UI 流程也挂死，挂点在公共环节或环境本身（回归窗口内无可致此的代码改动，更可能环境侧变化，未证实） | 诊断 2：只跑 A02 一个方法 + gradlew 加 timeout 1500 秒（步骤失败留证据），新轮验证 |
| API 24 诊断 2：测试步骤先失败但 logcat 导出挂住 | run 46107721182：单方法 25 分钟未跑完，第 5 步先失败（timeout 设计有效），但第 6 步 logcat 导出挂住约 17 分钟、上传跑不到，任务仍 60 分钟取消、0 产物；第 5 步是超时还是断言失败仍无日志可分 | logcat/adb pull 各加 timeout 60（8a81f9f，已推），新轮应能留下 logcat 与测试报告，再定性 |
| API 24 四轮“60 分钟挂死”是 `--tests` 语法错误（我方错误） | run 46112918364 job 日志：gradlew 20 秒 BUILD FAILED（`Unknown command-line option '--tests'`）；46097094796/46102489030/46107721182/46107695380 四轮测试一个都没跑，之后 logcat 挂住拖到 60 分钟取消 | 改用 `-Pandroid.testInstrumentationRunnerArguments.class`（逗号分隔），恢复拆分矩阵，新轮验证 |
| A01 权限流程 2 失败 + 进程崩溃（run 46114832076） | permissionGranted：系统相机前台时 Espresso.pressBack() 抛 NoActivityResumedException（68.3 秒）；permissionDenied：pm revoke 杀掉运行中应用进程，runner 报 Process crashed，A02 的 4 个测试没跑起来（两轮连续复现）；a03-a04-t01 安装失败 0 测试（ShellCommandUnresponsiveException，基础设施问题） | revoke 前先 am force-stop；系统前台返回键改 pressBackUnconditionally；安装失败下轮重试，新轮验证 |
| API 24 安装失败约一半概率（run 46117068099） | 两半安装都失败（Failed to install split APK(s) + ShellCommandUnresponsiveException），0 测试，A01 修复没跑到；统计：46019892446 失败、46089141772 成功、46114832076 一半成功、46117068099 两半失败；google_apis 镜像后台 GMS dex2oat 与 TCG 抢 CPU | target 改 default（AOSP、无 GMS）+ connected 任务失败重试一次（尝试 1 XML 另存），新轮验证 |
| shell() 异步致 permissionDenied 崩溃（run 46119061844） | executeShellCommand 是异步的，旧 shell() 只 close() 不等命令完成：launchHome 先启动应用，随后 force-stop/revoke 落地杀掉活进程，空失败 + Process crashed（logcat 时间线为证；run 46114832076 的 revoke 杀进程是同一机制）；permissionGranted：pressBackUnconditionally 在 A01:103 仍抛 NoActivityResumedException（该方法内部仍走 ViewInteraction） | shell() 阻塞读到 EOF；三处系统前台返回键改 sendKeyDownUpSync(KEYCODE_BACK)，新轮验证 |
| PIN 在 API 24 上 NoSuchAlgorithmException（run 46119061844） | pinEnabledExit：PinStore.hash 用 PBKDF2WithHmacSHA256 SecretKeyFactory，API 26 才引入，API 24 上 setPin 直接抛错——**应用缺陷**，minSdk 24 设备上 PIN 功能不可用 | 平台 PBKDF2 优先，缺失时用 Mac 手算同一算法回退（输出逐字节一致，已设 PIN 仍可验证），PinHashTest 在 JVM 上对照两者，新轮验证 |
| A03 学生首页异步加载致 2 失败（run 46119061844） | studentCannotSeeAnswer（A03:52 题干卡片未显示）、pinDisabledExit（“退出学生模式”节点找不到）：学生首页队列是 LaunchedEffect 异步加载，加载完成前队列卡片与退出按钮都不存在，waitForIdle 等不到 Room 查询 | 三处进入学生模式后 waitUntil 等目标节点出现（10 秒），新轮验证 |
| A04 截图在 API 24 上 NoSuchMethodError（run 46119061844） | screenshotsSaved：Compose captureToImage 依赖的 PixelCopy.request 重载 API 26 才有，API 24 上不存在——测试侧限制，非应用缺陷（应用本身不用 captureToImage） | API 24 改用 UiAutomation.takeScreenshot() 全屏截图，API 26+ 仍用 captureToImage，新轮验证 |
| T01 importNormal 原生崩溃（run 46119061844） | importNormalPdfDedupDeleteAndReimport：进程在测试中死掉，空失败；tombstone：libpdfium.so CPDF_Document 构造时 SIGSEGV（fault addr 0x10），经 PdfRenderer.nativeCreate，DefaultDispatch 线程；两次尝试（同一模拟器）都复现；同一轮其他 T01 测试（同路径 importPdf）均过 | **未解决**：应用传给 PdfRenderer 的是完整写盘的有效文件（无截断竞态），崩溃点在系统 libpdfium 内部；根因未定（API 24 pdfium 缺陷或 TCG 伪影），下一轮新模拟器是判别器；本轮不修 |
| 测试代码编译错误拖到模拟器任务才暴露（run 46121356868） | A03 引了不存在的 fetchSemanticsNodes，两半模拟器任务各白烧约 2.5 分钟编译才失败，0 测试；build 任务绿（它只编应用 + JVM 单测） | waitForNode 改用 try/catch + assertExists；build 任务新增 compileDebugAndroidTestKotlin 步骤，新轮验证 |
| assertExists 同样不可 import（run 46123341647） | A03 引了不存在的 assertExists——与 assertDoesNotExist 同理，是 SemanticsNodeInteraction 的成员函数；build 任务新增的编译步骤 8 秒就拦住（机制有效），0 测试 | 删 import，直接调用成员函数，新轮验证 |
| sendKeyDownUpSync 无 INJECT_EVENTS 权限（run 46125330942） | permissionGranted：sendKeyDownUpSync 抛 SecurityException（Injecting to another application requires INJECT_EVENTS permission），测试进程没有该权限 | pressSystemBack 改 UiDevice.pressBack()（uiautomator 2.3.0），新轮验证 |
| 杀进程本身即报 Process crashed（run 46125330942） | permissionDenied：force-stop 落地时 UiAutomationConnection.shutdown 抛“Calling from not trusted UID”，runner 报 Process crashed 并截断后续测试；revoke 同理——任何杀死应用进程的操作都会触发，与顺序/force-stop 无关 | 删 revoke/force-stop；A01 加 @FixMethodOrder（permissionDenied 跑在 permissionGranted 之前，靠新装默认未授予走弹窗），新轮验证 |
| A03 waitForNode 10 秒超时（run 46125330942） | 三处进入学生模式后等节点都超时（题干卡片与退出按钮始终不出现）；异步加载假说不成立——todayQueue 经仓库直调是通的（geometry 测试为证），问题在界面侧（没导航/队列为空/加载中三者待分） | waitForNode 超时时把当前语义树打进失败信息，下轮定位 |
| T01 libpdfium SIGSEGV 在新模拟器复现（run 46125330942） | importNormal：同一 tombstone（CPDF_Document 构造、相同 PC）在新模拟器上复现，非单次抖动；同一轮其他 T01 测试均过 | 拆成 importNormalPdfDedup 与 deleteThenReimportSamePdf 两个用例，下轮定位首次导入还是重导入触发 |
| A03 改动漏 import（run 46127590811） | waitForNode 加语义树诊断时，编辑脚本的 import 替换因文件里夹了注释行而静默未命中，断言只查了函数体符号；build 任务的编译检查 7 秒拦住 | 补上 ComposeTimeoutException 与 onRoot 两行 import；教训：编辑脚本对 import 替换须断言 import 行本身已落地 |
| printToString 同样要 import（run 46129621714） | printToString 是顶层扩展（非成员），须 import；与 assertExists（成员、禁 import）正好相反 | 补 import androidx.compose.ui.test.printToString，新轮验证 |
| 权限弹窗前按返回键超时（run 46130708257） | permissionDenied/Granted：UiDevice.pressBack() 在弹窗前超时 1000ms，前台窗口没换，应用 paused，断言报 No compose hierarchies | permissionDenied 改点“拒绝”按钮；收起后用 waitUntil 等节点，新轮验证 |
| shell pm grant 执行了但没生效（run 46130708257） | permissionGranted：logcat 有 Pm main 入口，但请求权限时系统弹窗仍出现、相机没打开 | 改 UiAutomation.grantRuntimePermission，新轮验证 |
| 按钮在折叠线以下（run 46130708257） | A02 分析按钮与 A03“进入学生模式”按钮都在视口外；直接断言/点击不抛错、只会失败或原地不动 | 断言与点击前先 performScrollTo，新轮验证 |
| T01 libpdfium SIGSEGV 本轮未复现（run 46130708257） | 拆分后 5 个全过；此前三轮（46119061844×2 尝试、46125330942）复现，本轮通过 | 仍留观察：若再复现则按首次导入/重导入定位 |
| UiAutomation.grantRuntimePermission 不存在于 API 24（run 46132967375） | permissionGranted：NoSuchMethodError——该 API 是 API 26 才有的，没核 API 级别就用了 | 改回 shell pm grant + 关旧弹窗 + checkPermission 核查，新轮验证 |
| A02 分析按钮不在树里（run 46132967375） | performScrollTo 报找不到任何节点：没进拍照页、或 AI 已配置导致文案变了 | 点“拍照录题”前先滚到可见；等按钮时加语义树诊断，下轮定位 |
| “首页”命中 2 节点（run 46132967375） | pinEnabledExit 退出后断言“首页”命中标题 + 底部导航页签 2 个节点，与 A01 firstLaunch 同一歧义 | 改 onAllNodesWithText("首页")[0]，新轮验证 |
| waitForText 不重试无语义树（run 46135188265） | permissionGranted：lambda 只 catch AssertionError；相机收起前应用 paused、assertExists 抛 IllegalStateException，waitUntil 第一轮就 abort | 改 catch Exception + 相机返回等 15 秒，新轮验证 |
| 分析按钮无图不渲染（run 46135188265） | A02：语义树定案——无图时树里只有“拍照/从相册选择”，分析与手动录入按钮只在 processed != null 后渲染；模拟器相机/相册不可靠 | 加最小测试缝（testCaptureSeedPath，消费一次即清），A02 先经 processBytes 存合成图再进拍照页；AI 仍未配置，新轮验证 |
| T01 libpdfium SIGSEGV 连续三轮未复现（run 46135188265） | 拆分后三轮（46130708257、46132967375、46135188265）5 个全过；此前三轮复现 | 降级为观察项：若再复现按首次导入/重导入定位 |
| A02 等按钮命中 2 节点（run 46137334310） | 种子图已加载、按钮也在树里；waitForAnalyzeButton 用 onNodeWithText + substring 等，提示文案也含同一子串，命中 2 节点一直抛 AssertionError、等满 10 秒超时——按钮一直在，等待逻辑错了（我方错误） | 改 onAllNodesWithText 计数（≥1 个就算）；run 46139523086 已验证通过 |
| permissionGranted 按返回后应用未恢复（run 46139523086） | 等“已取消拍照。”15 秒超时，语义树快照报 No compose hierarchies——应用仍 paused，系统相机一直盖在前台、回调从未触发；最可能是 TCG 下相机启动慢，固定睡 8 秒就按返回，键落在还没切走的本应用上 | TestSeed 新增 waitForForegroundSwitch()（轮询前台包名，确认切出本应用再按返回），新轮验证；若仍失败，真机验收覆盖相机返回（任务单已定） |
| permissionGranted 相机已打开仍不返回（run 46142376214，bc8b2c2） | waitForForegroundSwitch 已通过（相机确实打开），按返回后 15 秒仍超时、语义树仍无层级；五轮同一症状，定案为模拟器系统相机不响应注入返回键（TCG 限制），非应用缺陷；应用未崩溃，取消回调代码已核对 | 分层验证：模拟器只验“相机打开且不崩溃”，取消返回步骤模拟器上跳过（Assume，计 skipped）、真机上严格断言；取消返回以真机 5 分钟验收为准；不再为此烧 CI 轮次 |
| 端到端 Q02（2026-11-28） | 用户已加 Secret DASHSCOPE_API_KEY（已核对存在）；E2EProxyTest + workflow e2e 任务已接线（runner 本机代理＋10.0.2.2 直连，workflow_dispatch 触发） | 手动触发 e2e 任务，核对原始 XML |
| assertDoesNotExist import 误判（run 46143978613） | E2EProxyTest 引了不存在的 import；assertDoesNotExist 是成员函数（与 assertExists 同类），直接调用、不许 import；这条区分早已记在清单里，写新文件时没对照（我方错误） | 删掉该 import 一行；build 任务的编译检查 5 秒拦住，门有效；重新推送并重新触发 e2e |
| waitUntil 里 assertExists 不可 catch Exception（run 46146111415） | e2e 等确认页的 waitUntil 条件用 assertExists，它抛 AssertionError（不是 Exception），catch (e: Exception) 抓不住，第一轮就 abort；代理侧其实已跑通一次真实调用（qwen3-vl-plus OK，1806+404 tokens，¥0.006） | 两处 waitUntil 条件改用 onAllNodes 计数（不抛 AssertionError），与 A02 的 waitForAnalyzeButton 同款；重新触发 e2e |
| 确认入库后关 Activity 崩（run 46148255433） | e2e 已走到最后一步：确认页断言、点确认入库、回到拍照页全过；失败在 Activity 销毁时，Navigation 2.7.7 抛 IllegalStateException——confirm 路由的 NavBackStackEntry 在 INITIALIZED 状态就被销毁；代理第二次真实调用 OK（1806+419 tokens，¥0.0061）；落库核对尚未跑到 | 测试在回到拍照页后先 waitForIdle 再睡 1 秒、让导航落定才关 Activity；若仍崩，按应用侧导航问题定位 |
| CI 任务启动即失败（run 46150447574/46150452222/46152608056，9638f00） | 三个 run＋rerun＋新触发，全部任务启动约 2 秒后失败，steps 为空、无日志、日志包为空、check-run 无注解；GitHub Status 显示全部正常；9638f00 只改测试与报告、未动 workflow，26 分钟前同一 workflow 是绿的 | 已核实：Billing 截图显示 11 月 Linux 1,462.67 分钟＋macOS 52 分钟（按 10 倍计 520 分钟），合计约 1,983 分钟，免费额度 2,000 分钟基本用完；加付款方式按量计费或等 12 月 1 日重置，恢复后重新触发，无需改代码 |
| B01 代理单测 CI 已跑通 | run 46085305077：`20 passed`（CI 首次真正执行，pipefail 修复有效） | 已解决，无下一步 |
| ConfirmRegressionTest 两项：1 失败（崩溃复现）+ 1 未跑 | run 46203883348：`confirmSurvivesActivityRecreate` FAIL，进程崩溃，堆栈与 run 46148255433 相同；`confirmPersistsWhileActivityOpen` NOT RUN（进程死后没轮到它）。崩溃已在离线入口复现，**应用未修** | 定位导航根因并修应用代码（NavBackStackEntry 在 INITIALIZED 状态被销毁，confirm 路由）；修后用同一离线入口重跑两项验证；不做推测性修复 |
| 确认后关 Activity 崩溃（应用缺陷，未修） | run 46148255433（e2e）与 run 46203883348（离线）两次独立复现，同一堆栈、同一路由 `confirm/{questionId}`；确认入库本身成功，崩在 Activity 销毁瞬间 | 定位根因（导航竞态或 back stack 生命周期），修应用代码后用离线入口重跑验证；修好前不做家庭验收 |
| 93e779b APK 与 V0.1 签名不同 | 经核对：93e779b v2 证书 SHA-256 `AF:20:E7:93:…`，V0.1 为 `4A:A8:03:F9:…`，不同；仓库无固定 debug keystore，CI 每次生成临时 debug 密钥。versionCode 1→2 满足升级的版本要求，但签名不同会使覆盖安装被 Android 拒绝 | 覆盖升级须用同一签名重新打包（固定 debug keystore 或 release 签名）并另行证明图片、教材映射、复习历史保留；本预审包不标可升级 |
## 9. 结论（供小g裁决）

**证据已更新（2026-11-29，93e779b）**：离线回归跑过，崩溃已复现（1 失败、1 未跑），应用未修；93e779b 预审包已版本化另存（附校验和与签名证据），但与 V0.1 签名不同、不能覆盖安装。**本稿建议退回修复**，最终三档结论由小g裁决。

预审稿说明（2026-11-29）：本版只为让小g先审已有证据；不承诺可升级、不可做家庭验收；公开 PR 不贴私人 Drive 链接或材料。
