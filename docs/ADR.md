# 架构决策记录（ADR）

## ADR-01：构建走 GitHub Actions，不在本机装 Android SDK
- 决定：开发机只写代码；JDK/SDK/构建/测试全部在 GitHub Actions（ubuntu-latest + Temurin 17 + setup-android）上进行；本地不装 SDK。
- 理由：开发机为共享 Linux VM，内存紧张（Gradle 构建易 OOM）、磁盘 /tmp 仅 512M；云端构建环境干净、可复现、APK 以 Artifact 分发。
- 代价：每次验证需 push + 等 CI；无法本地跑模拟器/真机调试。本地只做代码静态检查与代理测试。
- 记录：2026-11-27。曾尝试本地装 Temurin 17（成功，`~/jdk17`）与 cmdline-tools，但 sdkmanager 经出口代理间歇失败、`/tmp` 满导致下载中断；按用户新指令停止本地安装，改走 Actions。

## ADR-02：手动 DI，不用 Hilt
- 决定：`AppContainer` 手动组装依赖（设计书 §2 要求）。
- 理由：家庭单模块小应用，Hilt 增加构建复杂度与学习成本；手动 DI 足够且透明。

## ADR-03：MockAnalyzer 与真实 ProxyQwenAnalyzer 同接口
- 决定：`QuestionAnalyzer` 接口；默认 Mock，配置代理后切换真实实现。
- 理由：无 API Key 时不阻塞开发；Mock 返回设计书 §4.3 示例结构，便于按示例核对确认流程。

## ADR-04：复习规则用纯函数 ReviewEngine，不依赖 Room
- 决定：D1/D3/D7/D14 状态机写成纯 Kotlin 函数（固定时钟可注入），Repository 只负责事务与幂等。
- 理由：规则可直接用 JVM 单元测试覆盖（T08/T09），不依赖设备。

## ADR-05：PIN 用 PBKDF2-HmacSHA256 加盐哈希 + EncryptedSharedPreferences
- 决定：PIN 不存明文；120,000 次迭代、256 位；连续 5 次错锁 30 秒。
- 理由：成熟口令派生机制，无需引入新依赖；PIN 仅为家庭角色隔离，不宣称防御设备管理员。

## ADR-06：备份用 JSON 逻辑导出 + AES-256-GCM（PBKDF2 派生）
- 决定：不直接复制 SQLite 主文件（防 WAL 遗漏）；快照含全部实体；ZIP 内 manifest 含 SHA-256；恢复先到临时区核验。
- 理由：设计书 §9 要求；逻辑导出跨版本更稳；严禁自创密码学。

## ADR-07：知识树种子为“暂定人教版候选”，版本 math-g5-v1
- 决定：按人教版五年级上下册自建 66 节点（51 叶），`curriculum_id=PEP_PROVISIONAL`，UI 与文档明确标“暂定/待核对”。
- 理由：家长尚未确认实际教材及版次；不得把未经核对的目录宣称为正式数据。

## ADR-08：裁剪用拖动框选 + 旋转，不引入第三方裁剪库
- 决定：Capture 页手写拖动框选裁剪框与 90° 旋转；脱敏副本重编码去 EXIF。
- 理由：零新增依赖；满足单题裁剪需求；复杂自由裁剪非首版必需。

## ADR-TB-01：教材阅读用原生 PdfRenderer，不用第三方 PDF 库
- 决定：零新增依赖、离线、minSdk 24 原生支持；代价是无文字提取/全文检索（本模块本来就不做）。
- 来源：补充规格 §10。

## ADR-TB-02：教材文件复制进私有目录而非持久持有 SAF URI
- 决定：URI 授权会过期/丢失，复制后引用稳定、备份/删除可控；代价是占一份磁盘空间。
- 来源：补充规格 §10。

## ADR-TB-03：教材三张表独立于知识树，映射表做多对多桥接
- 决定：换教材零历史迁移；代价是跳转需一次 join 查询。
- 来源：补充规格 §10。

## ADR-TB-04：TOC 接口复用 /v1/analyze 的 envelope 与预算体系
- 决定：不另建鉴权/计费；代价是代理端多一个路由与校验分支。
- 来源：补充规格 §10。

## ADR-CI-01：serialization 降到 1.6.3，不升级 Kotlin（2026-11-27）
- 决定：kotlinx-serialization 1.7.1 → 1.6.3；保持 Kotlin 1.9.24 + Compose compiler 1.5.14 + BOM 2024.06.00 + KSP 1.9.24-1.0.20。
- 理由：1.7.1 要求 Kotlin ≥ 2.0.0-RC1，与锁定版本冲突（CI 25 处报错）。升级 Kotlin 到 2.0.21 会连带改 Compose compiler/BOM/KSP，波及面大；retrofit 转换器 1.0.0 要求 serialization 1.6.x，1.6.3 满足。CI run 45991004826 验证通过。
- 附带：1.6.3 没有 JsonNamingStrategy.SnakeCase（1.7.0 才引入），线格式 snake_case 与 Kotlin 驼峰的对齐改用逐字段 @SerialName（共 45 处）。

## ADR-CI-02：CI 用 runner 自带 Android SDK，不用 setup-android（2026-11-27）
- 决定：删除 android-actions/setup-android@v3 步骤，依赖 ubuntu-latest 预装 SDK（ANDROID_HOME 已预设）。
- 理由：setup-android v3 在 cmdline-tools 16.0 下尝试安装已下架的 `tools` 包，sdkmanager exit 1（CI run 45989118249）。
