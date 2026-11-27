# 错题猎人代理（FastAPI）

轻量代理：APP ↔ 代理 ↔ 阿里云百炼（qwen3-vl-plus 候选）。无用户系统、无作业数据库、无图片持久化；
只保留请求 ID、模型、状态、用量/估算费用与时间（SQLite `usage.db`），不保存图像、题干、答案、Prompt 或模型全文。

## 本地运行

```bash
cd proxy
python3 -m venv .venv && source .venv/bin/activate
pip install -r requirements.txt
cp .env.example .env   # 填入 APP_ACCESS_TOKEN；本地测试可保留 MOCK_MODE=true
uvicorn app:app --host 127.0.0.1 --port 8000
```

健康检查（不泄露配置）：`curl http://127.0.0.1:8000/health`

## 接口

- `POST /v1/analyze` — 错题分析（契约见设计书 §4.3；需 `Authorization: Bearer <APP_ACCESS_TOKEN>`）
- `POST /v1/textbook/toc` — 教材目录识别（补充规格 §5；单次最多 5 页）
- `GET /health` — 状态与本月费用

错误码：400 输入错误、401 认证失败、409 重复/进行中、413 图片过大、422 AI 结构无效、429 限流或预算限制、502 供应商错误、504 超时。

## 安全部署要点

- 生产/远程部署必须 HTTPS；禁止在公网暴露无认证接口。
- `DASHSCOPE_API_KEY` 只在代理端环境变量中，永不进 APK/Git/日志。
- 月度预算默认 10 元（`MONTHLY_BUDGET_CNY`），超限阻止新分析，手工录入/复习/打印仍可用。
- 开发本地连接优先使用 `adb reverse tcp:8000 tcp:8000` 等受控方案。

## 测试

```bash
pip install pytest httpx
APP_ACCESS_TOKEN=test-token MOCK_MODE=true USAGE_DB_PATH=/tmp/test-usage.db pytest test_proxy.py -v
```
