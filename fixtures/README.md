# Fixtures（合成测试数据）

本目录只含程序生成的合成数据，**禁止放入真实儿童作业照片或真实教材文件**：

- `math-3.6-div-0.4.png` / `math-fraction-add.png` / `math-equation.png`：PIL 生成的合成数学题图（ASCII 算式），用于拍照/裁剪/分析流程测试。
- `test-textbook.pdf`：纯 Python 生成的 12 页测试教材 PDF（目录页 + 章节标题 + 页码 + 算式，中英文混合），用于教材导入/阅读/映射测试。
- `sample-analysis.json`：设计书 §4.3 的 Mock 分析示例（3.6÷0.4）。

真实教材仅在家长自有设备上导入，不进 Git、不上传。
