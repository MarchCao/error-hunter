# 错题猎人 V0.1 家庭自用版

小学五年级数学错题本（家庭内部使用）：家长拍照 → 千问分析 → 家长确认 → 知识树错题库 → APP 或纸质重做 → 登记结果 → 延迟复测。

> 开发测试版：M0/M1 已实现并经 GitHub Actions 构建验证；真实 AI、真机、打印机、真实教材均待家长侧验收（见 `docs/implementation-status.md`）。

## 技术栈

- Kotlin + Jetpack Compose（Material 3）+ Navigation Compose，单模块 Android 应用
- Room（数据库 v1，schema 导出到 Git）+ 手动 DI（不用 Hilt / WorkManager）
- Retrofit/OkHttp + kotlinx.serialization（真实千问经轻量代理）
- PdfDocument + Canvas（PDF 导出）、PdfRenderer（教材阅读）、PrintManager（系统打印）
- 包名 `top.haice.errorhunter`；minSdk 24；compile/targetSdk 34

## 锁定版本（以实际构建为准）

| 组件 | 版本 |
|---|---|
| AGP | 8.5.2 |
| Kotlin | 1.9.24 |
| Gradle | 8.7 |
| Compose BOM | 2024.06.00（compiler 1.5.14）|
| Room | 2.6.1 |
| Navigation Compose | 2.7.7 |
| JDK（CI） | Temurin 17 |

## 环境与运行

本机未安装 Android SDK（见 ADR-01），构建与测试全部在 GitHub Actions 上进行：

```bash
# 推送即触发 .github/workflows/android.yml（assembleDebug + testDebugUnitTest）
git push origin main
gh run watch   # 跟踪构建
gh run download <run-id> -n error-hunter-debug-apk  # 下载 APK
```

本地只写代码。如需本地构建，请自备 JDK 17 + Android SDK（platforms;android-34、build-tools;34.0.0、platform-tools），
设置 `ANDROID_HOME` 后运行 `./gradlew assembleDebug testDebugUnitTest`。

## 模拟模式（默认，无 Key 可用）

- AI 分析走 `MockAnalyzer`：返回设计书 §4.3 示例结构（3.6÷0.4），不联网、不花钱。
- 教材目录识别走 `MockTocRecognizer`：返回示例目录候选，须家长确认后才入库。
- 全部离线闭环可用：手工录入 → 确认 → 错题库 → 学生复习 → 学生版 PDF。

## 真实 AI 配置

1. 在服务器/家庭电脑上运行 `proxy/`（FastAPI，见 `proxy/README.md`），配置 `DASHSCOPE_API_KEY` 等环境变量。
2. APP 设置页填入代理地址与代理访问令牌（加密存储；API Key 永不进客户端）。
3. 首次调用前请确认百炼地域、数据处理/留存政策与监护人同意；月度预算默认 10 元。

## 安装

从 Actions 下载 `error-hunter-debug-apk`（debug 测试包），在 Android 设备上安装即可。
release 签名由家长自行管理，签名密钥不得进仓库。

## 导出 / 打印 / 备份恢复

- PDF 导出：家长首页 →「PDF 打印 / 导出」→ 选范围与版本 → 生成 → 保存（SAF）/ 分享 / 系统打印。
- 纸质批改：打印后在「纸质批改登记」按题号登记结果；同一批次每题一次有效提交。
- 备份：设置页 → 导出加密备份（AES-256-GCM，密码自设）；恢复先校验，通过后完整替换本地数据。
  备份不含 PIN 与代理令牌。教材文件包含在备份快照的引用中，文件本身需随备份归档流程另行处理（见 implementation-status M4）。

## 常见故障

- 构建失败：先看 Actions 日志（`gh run view <id> --log-failed`）；本地无 SDK 时不要尝试本地构建。
- 分析失败/离线：改用「手动录入」，不阻塞复习与打印。
- 忘记家长 PIN：目前无找回入口（家庭自用版）；需清除应用数据后重新配置（会丢失本地错题，请先备份）。
- 学生模式退出：需家长 PIN；进程重启后家长功能需重新验证 PIN。

## 目录结构

```
error-hunter/
  app/src/main/java/.../   # data/local, data/repository, domain, ai, feature/*, platform
  app/src/main/assets/knowledge/math_grade5.json  # 知识树种子（暂定人教版候选）
  app/src/test/            # JVM 单元测试
  proxy/                   # FastAPI 轻量代理（/v1/analyze、/v1/textbook/toc）
  docs/                    # 设计书、补充规格、implementation-status.md、ADR.md
  fixtures/                # 合成测试数据（禁止真实儿童照片/真实教材）
```
