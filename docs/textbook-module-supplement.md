# 错题猎人 V0.1 补充规格：本地教材 PDF 导入与知识点映射模块

> 来源：用户 2026-11-27 追加需求；以《错题猎人 V0.1 家庭自用版开发设计书》为基准，本文为补充规格，二者冲突时以本文对本模块的规定为准，其余仍以设计书为准。
> 状态：开发基准（待真机验证）。本模块不是通用 PDF 阅读器，核心目标是实现教材、标准知识树、错题、错点卡之间的关联。

## 1. 目标与边界

- 家长从本地导入教材 PDF（SAF），在 APP 内离线阅读，并把教材章节/页码映射到标准知识树节点；错题详情、错点卡可一键跳转到教材对应页，家长版 PDF 标注教材章节及页码。
- 不做：教材全文检索、RAG、批注、自动爬取下载、复杂 PDF 编辑。
- 标准知识树与教材目录保持独立：换教材、删教材、重导入均不修改历史错题的知识节点 ID，不破坏复习历史。

## 2. 导入与存储

- Android Storage Access Framework（ACTION_OPEN_DOCUMENT，application/pdf）导入；不直接持有外部 URI 做持久引用，复制到 APP 私有目录（filesDir/textbooks/<textbook_id>/），只保存相对路径。
- 文件判重：复制前计算整个文件的 SHA-256；同一 child_id（首版单孩子，仍按 child_id 隔离）内 SHA-256 相同提示疑似重复，由家长决定保留/取消，不自动覆盖。
- 导入时做基础校验：可被 PdfRenderer 打开、页数 > 0；失败不留孤儿文件，提示原因。
- 教材元数据（家长可编辑）：出版社、年级（首版仅 5 年级）、学期（上/下）、版次、正文页码偏移量（page_offset：PDF 页码 = 印刷页码 + offset；偏移可为负，允许逐本设置；映射与跳转统一换算后显示印刷页码）。

## 3. 阅读（离线，minSdk 24）

- 原生 PdfRenderer 实现：翻页（上一页/下一页）、缩放（双指/按钮，渲染位图按缩放重绘）、指定页码跳转（输入印刷页码，按偏移换算）。
- 只渲染当前页附近页面，控制内存；大文件不一次性全量渲染。
- 核心流程不得依赖仅新版本 Android 支持的 PDF 文字提取能力（不依赖 PdfRenderer 之外的系统文字提取 API 做映射/跳转）。
- 导入后可直接阅读，不要求事先完成全部知识点映射。

## 4. 数据模型（新增 3 张 Room 表，与 §6 现有表同库同版本线管理）

- `textbook`：id PK（UUID）、child_id FK、title、publisher、grade、term、edition、file_sha256（UNIQUE，child 内判重）、file_path（相对路径）、page_count、page_offset（默认 0）、imported_at、updated_at。
- `textbook_chapter`：id PK（UUID）、textbook_id FK、parent_id FK nullable（自引用，支持章/节两级）、title、order_no、start_pdf_page、end_pdf_page nullable、start_printed_page（由 start_pdf_page − offset 派生显示，不另存亦可，但存快照便于导出）、created_at。
- `textbook_knowledge_mapping`：id PK（UUID）、textbook_id FK、chapter_id FK nullable（允许直接挂到教材、也可只挂章节）、knowledge_node_id FK（标准知识树叶节点 ID，必须在知识树白名单内）、start_pdf_page、end_pdf_page nullable、note nullable、created_at；UNIQUE(textbook_id, chapter_id, knowledge_node_id, start_pdf_page) 防重复映射。
- 约束：删教材时只删三张表自身行与私有目录文件，question / error_summary / review_state / review_history / print_batch 不动；外键用 NO ACTION + 应用层校验（不在 DB 层 CASCADE 误删历史）；映射引用的 knowledge_node_id 必须是现行知识树中存在的叶节点 ID，知识树版本更新时旧映射保留原 ID（节点 ID 一旦入库不得复用，见设计书 §5）。
- 迁移方案：若 M1 的 Room v1 尚未提交入库，将三张表直接并入 v1 初始 schema；若 v1 已提交/已发布测试 APK，则以 Migration 1→2 追加三张表 + 索引（textbook(child_id, file_sha256)、textbook_chapter(textbook_id, order_no)、textbook_knowledge_mapping(textbook_id, knowledge_node_id)），并写迁移测试（空库升版、带错题数据的库升版、旧数据零丢失）。禁止 destructive migration。

## 5. AI 教材目录识别（复用千问代理）

- 复用现有轻量代理（POST /v1/analyze 体系），新增教材目录识别接口（建议 POST /v1/textbook/toc，建议名以实现时契约为准，写入 docs/implementation-status.md）。
- 仅发送家长主动确认的必要页面（目录页/章节首页，由家长勾选，单次建议 ≤ 5 页，图片同样走脱敏副本、Base64 Data URL、不上传整本教材、不发送 child_id/昵称/设备标识）。
- 请求/响应复用 §4.3 的 envelope 规则：request_id、schema_version、模型/用量/预算（计入同一月度预算 10 元）、超时与错误码（400/401/409/413/422/429/502/504）；响应只返回章节结构候选（title、层级、start/end 页码、置信度），不返回整本内容。
- 结果必须经过三重关卡后才入库：① Schema 校验（字段齐全、页码在 [1, page_count] 内、层级合法）；② 节点 ID 白名单校验（映射建议的 knowledge_node_id 必须在本地知识树白名单内，非法 ID 拒绝整批或剔除该条并提示）；③ 家长确认（逐条可改、可删，确认后才写入 textbook_chapter / textbook_knowledge_mapping）。
- 无 AI/无网时全部可手工完成：手动建章节、手动填页码、手动选知识节点。

## 6. 映射维护（按需细化）

- 支持按需细化：先粗映射到章，后续再细化到节/页；一个知识节点可映射到同一教材多处（多页映射）；一个章节可映射多个知识节点。
- 手动维护页码：章节起止页、映射起止页均可手工改；改页码不改错题数据。
- 导入后未映射不阻塞：未映射章节显示“未映射”，错题仍可正常归类到标准知识树。

## 7. 关联入口与导出

- 错题详情与错点卡：若该题 primary_node_id 在某本教材中有映射，显示“教材跳转”入口（教材名 + 章节 + 印刷页码），点击进入阅读器对应页；多本/多处映射时列出候选由家长选。
- 家长版 PDF：每题下方增加教材章节及印刷页码行（有映射才显示；无映射不写）；学生版 PDF 不变（不含答案、不含教材页码提示以外的任何解析信息；是否在学生版显示章节名由家长在导出时选择，默认不显示，避免提示）。
- 阅读器内支持从当前页反查：显示本页覆盖的章节与已映射知识节点（只读提示）。

## 8. 测试（人工测试 PDF，不用真实教材文件进仓）

- 人工制作测试 PDF（程序生成：多页、含目录页、章节标题、页码、分数/小数算式；中英文混合；不使用任何未经授权的真实教材扫描件或照片；测试 PDF 只放 fixtures/，不提交真实教材文件到 Git）。
- 自动化测试最低集合：SAF 复制+SHA-256 判重、坏 PDF 拒绝、页码偏移换算（正/负/零）、章节 CRUD、映射白名单校验（非法节点 ID 拒绝）、AI 目录识别 Schema 校验（合法/缺字段/页码越界/非法 ID 四类）、删教材后错题与复习历史完整、Migration 1→2 升级测试、阅读器翻页/跳转边界（首页/末页/越界输入）。
- 真机验收（待家长侧）：真实教材导入、阅读流畅度、跳转准确性——未实测前标“未实测”，不写成通过。

## 9. 阶段同步（按原 M0—M4，不另起阶段）

- M0：架构补入本模块（SAF + PdfRenderer + 三张表 + 代理 TOC 接口占位），计入 implementation-status。
- M1：随本地最小闭环交付教材导入 + 离线阅读 + 手动章节/映射 + 错题跳转入口（AI 目录识别可先以 Mock 形态接入，与 MockAnalyzer 同模式）。
- M2：接通真实 TOC 接口（严格校验 + 家长确认 + 预算计入），走代理测试。
- M3：家长版 PDF 教材章节/页码、复习页面的教材反查入口。
- M4：用人工测试 PDF 做备份恢复（含教材文件）与真机验收；真实教材仅在家長同意且在自有设备上导入，不进仓库、不上传。

## 10. 决策记录（ADR 候选）

- ADR-TB-01：阅读用原生 PdfRenderer 而不用第三方 PDF 库——零新增依赖、离线、minSdk 24 原生支持；代价是无文字提取/全文检索（本模块本来就不做）。
- ADR-TB-02：教材文件复制进私有目录而非持久持有 SAF URI——URI 授权会过期/丢失，复制后引用稳定、备份/删除可控；代价是占一份磁盘空间。
- ADR-TB-03：三张表独立于知识树、映射表做多对多桥接——换教材零历史迁移；代价是跳转需一次 join 查询。
- ADR-TB-04：TOC 接口复用 /v1/analyze 的 envelope 与预算体系——不另建鉴权/计费；代价是代理端多一个路由与校验分支。
