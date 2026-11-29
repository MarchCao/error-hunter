"""代理测试（Mock 模式，不花钱、不联网调用供应商）。"""
import os

os.environ["APP_ACCESS_TOKEN"] = "test-token"
os.environ["MOCK_MODE"] = "true"
os.environ["USAGE_DB_PATH"] = "/tmp/test-usage.db"

import base64

import pytest
from fastapi.testclient import TestClient

if os.path.exists("/tmp/test-usage.db"):
    os.remove("/tmp/test-usage.db")

from app import app  # noqa: E402
import app as app_module  # noqa: E402  # 用于在测试中切换 MOCK_MODE / DASHSCOPE_API_KEY

client = TestClient(app)
AUTH = {"Authorization": "Bearer test-token"}
IMG = base64.b64encode(b"fake-image-bytes").decode()


def test_health_ok():
    r = client.get("/health")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"
    assert "DASHSCOPE" not in r.text  # 健康检查不泄露配置


def test_analyze_requires_auth():
    r = client.post("/v1/analyze", json={"request_id": "x", "knowledge_tree_version": "math-g5-v1", "images": []})
    assert r.status_code == 401


def test_analyze_mock_returns_example():
    r = client.post("/v1/analyze", headers=AUTH, json={
        "request_id": "req-1", "knowledge_tree_version": "math-g5-v1",
        "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
        "candidate_nodes": [{"id": "M_DEC_DIV_02", "name": "除数是小数的小数除法"}],
    })
    assert r.status_code == 200
    body = r.json()
    assert body["analysis"]["stem_text"] == "计算：3.6 ÷ 0.4"
    assert body["analysis"]["correct_answer"] == "9"
    assert body["analysis"]["primary_node_id"] == "M_DEC_DIV_02"


def test_analyze_rejects_no_images():
    r = client.post("/v1/analyze", headers=AUTH, json={
        "request_id": "req-2", "knowledge_tree_version": "math-g5-v1", "images": [],
    })
    assert r.status_code == 400


def test_toc_mock_returns_chapters():
    r = client.post("/v1/textbook/toc", headers=AUTH, json={
        "request_id": "req-3", "textbook_title": "数学五年级上册", "page_count": 12,
        "images": [], "page_numbers": [],
    })
    assert r.status_code == 200
    assert r.json()["chapters"][0]["title"] == "小数乘法"


def test_toc_rejects_too_many_pages():
    r = client.post("/v1/textbook/toc", headers=AUTH, json={
        "request_id": "req-4", "textbook_title": "t", "page_count": 100,
        "images": [{"role": "toc", "mime": "image/jpeg", "base64": IMG}] * 6,
        "page_numbers": [1, 2, 3, 4, 5, 6],
    })
    assert r.status_code == 400


# ---------- V0.2：真实模式无 Key 必须报错，绝不返回 Mock ----------

def _real_mode_no_key():
    """切到真实模式且无 Key（用完恢复，避免污染其他测试）。"""
    old_mock, old_key = app_module.MOCK_MODE, app_module.DASHSCOPE_API_KEY
    app_module.MOCK_MODE = False
    app_module.DASHSCOPE_API_KEY = ""
    return old_mock, old_key


def _restore(old):
    app_module.MOCK_MODE, app_module.DASHSCOPE_API_KEY = old


def test_analyze_no_key_returns_503_not_mock():
    old = _real_mode_no_key()
    try:
        r = client.post("/v1/analyze", headers=AUTH, json={
            "request_id": "req-nokey-1", "knowledge_tree_version": "math-g5-v1",
            "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
            "candidate_nodes": [],
        })
        assert r.status_code == 503
        assert r.json()["error"]["code"] == "server_misconfigured"
        assert "analysis" not in r.json()  # 绝不能混入 Mock 分析结果
    finally:
        _restore(old)


def test_toc_no_key_returns_503_not_mock():
    old = _real_mode_no_key()
    try:
        r = client.post("/v1/textbook/toc", headers=AUTH, json={
            "request_id": "req-nokey-2", "textbook_title": "t", "page_count": 12,
            "images": [], "page_numbers": [],
        })
        assert r.status_code == 503
        assert r.json()["error"]["code"] == "server_misconfigured"
        assert "chapters" not in r.json()
    finally:
        _restore(old)


def test_health_reports_key_configured_flag():
    r = client.get("/health")
    assert r.status_code == 200
    assert "key_configured" in r.json()
    assert "DASHSCOPE" not in r.text  # 健康检查不泄露配置


def test_validate_toc_accepts_good_and_rejects_bad():
    good = {"chapters": [{"title": "小数乘法", "level": 1, "start_pdf_page": 1, "end_pdf_page": 8, "confidence": 0.9}]}
    assert app_module.validate_toc(good, 12) == []
    bad_pages = {"chapters": [{"title": "x", "level": 1, "start_pdf_page": 99, "end_pdf_page": 100}]}
    assert app_module.validate_toc(bad_pages, 12)
    bad_level = {"chapters": [{"title": "x", "level": 9, "start_pdf_page": 1, "end_pdf_page": 2}]}
    assert app_module.validate_toc(bad_level, 12)
    assert app_module.validate_toc({}, 12)  # 缺 chapters 数组


# ---------- Q01：代理契约（测试替身覆盖上游路径；真实千问独立跑，见 QA 报告 BLOCKED） ----------

def test_analyze_wrong_token_returns_401():
    r = client.post("/v1/analyze", headers={"Authorization": "Bearer wrong-token"}, json={
        "request_id": "req-auth-1", "knowledge_tree_version": "math-g5-v1",
        "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
    })
    assert r.status_code == 401
    assert r.json()["error"]["code"] == "unauthorized"
    assert "analysis" not in r.json()


def test_analyze_bad_schema_version_returns_400():
    r = client.post("/v1/analyze", headers=AUTH, json={
        "request_id": "req-schema-1", "knowledge_tree_version": "math-g5-v1", "schema_version": 2,
        "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
    })
    assert r.status_code == 400
    assert r.json()["error"]["code"] == "bad_schema"


def test_analyze_budget_exceeded_returns_429():
    old_budget = app_module.MONTHLY_BUDGET_CNY
    app_module.MONTHLY_BUDGET_CNY = 0.0  # 预算归零：任何调用都应被拦截
    try:
        r = client.post("/v1/analyze", headers=AUTH, json={
            "request_id": "req-budget-1", "knowledge_tree_version": "math-g5-v1",
            "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
        })
        assert r.status_code == 429
        assert r.json()["error"]["code"] == "budget_exceeded"
        assert "analysis" not in r.json()
    finally:
        app_module.MONTHLY_BUDGET_CNY = old_budget


def test_validate_analysis_rejects_node_outside_whitelist():
    a = dict(app_module.mock_analysis())
    assert app_module.validate_analysis(a, {"M_DEC_DIV_02"}) == []
    assert any("M_DEC_DIV_02" in e for e in app_module.validate_analysis(a, {"M_MUL_01"}))


def test_validate_analysis_rejects_invalid_structure():
    base = dict(app_module.mock_analysis())
    missing = dict(base); del missing["stem_text"]
    assert app_module.validate_analysis(missing, {"M_DEC_DIV_02"})
    bad_type = dict(base, answer_type="NOPE")
    assert app_module.validate_analysis(bad_type, {"M_DEC_DIV_02"})
    long_tip = dict(base, tip="这是一句超过三十个字的提示，用于验证结构校验会拦截超长提示文本内容")
    assert app_module.validate_analysis(long_tip, {"M_DEC_DIV_02"})
    bad_conf = dict(base, confidence=1.5)
    assert app_module.validate_analysis(bad_conf, {"M_DEC_DIV_02"})
    many_steps = dict(base, solution_steps=[f"步骤{i}" for i in range(13)])
    assert app_module.validate_analysis(many_steps, {"M_DEC_DIV_02"})
    bad_primary = dict(base, primary_node_id="M_MUL_01")
    assert app_module.validate_analysis(bad_primary, {"M_DEC_DIV_02"})


def test_mock_response_is_labeled_mock():
    r = client.post("/v1/analyze", headers=AUTH, json={
        "request_id": "req-mock-label", "knowledge_tree_version": "math-g5-v1",
        "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
        "candidate_nodes": [{"id": "M_DEC_DIV_02", "name": "除数是小数的小数除法"}],
    })
    assert r.status_code == 200
    body = r.json()
    assert body["model"].startswith("mock-")
    assert any("模拟" in w for w in body["analysis"].get("warnings", []))
    # 固定小数除法结果钉住：3.6 ÷ 0.4 = 9，节点 M_DEC_DIV_02（设计书 §4.3 示例）
    assert body["analysis"]["stem_text"] == "计算：3.6 ÷ 0.4"
    assert body["analysis"]["correct_answer"] == "9"
    assert body["analysis"]["primary_node_id"] == "M_DEC_DIV_02"


class _FakeUpstreamResponse:
    def __init__(self, status_code, payload):
        self.status_code = status_code
        self._payload = payload

    def json(self):
        return self._payload


def _fake_client_factory(response=None, exc=None):
    import httpx

    class FakeClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, *a):
            return False

        async def post(self, url, headers=None, json=None):
            if exc is not None:
                raise exc
            return response

    return FakeClient


def _real_mode_with_fake_key():
    old_mock, old_key = app_module.MOCK_MODE, app_module.DASHSCOPE_API_KEY
    app_module.MOCK_MODE = False
    app_module.DASHSCOPE_API_KEY = "fake-key-for-contract-test"
    return old_mock, old_key


def _upstream_ok_payload(analysis):
    return {
        "choices": [{"message": {"content": __import__("json").dumps(analysis, ensure_ascii=False)}}],
        "usage": {"prompt_tokens": 100, "completion_tokens": 50},
    }


def test_upstream_valid_response_passes_through(monkeypatch):
    old = _real_mode_with_fake_key()
    try:
        fake = _FakeUpstreamResponse(200, _upstream_ok_payload(app_module.mock_analysis()))
        monkeypatch.setattr(app_module.httpx, "AsyncClient", _fake_client_factory(response=fake))
        r = client.post("/v1/analyze", headers=AUTH, json={
            "request_id": "req-up-1", "knowledge_tree_version": "math-g5-v1",
            "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
            "candidate_nodes": [{"id": "M_DEC_DIV_02", "name": "除数是小数的小数除法"}],
        })
        assert r.status_code == 200
        body = r.json()
        assert not body["model"].startswith("mock-")  # 走真实路径，不打 mock 标
        assert body["analysis"]["correct_answer"] == "9"
        assert body["usage"]["input_tokens"] == 100
    finally:
        _restore(old)


def test_upstream_invalid_json_returns_422(monkeypatch):
    old = _real_mode_with_fake_key()
    try:
        fake = _FakeUpstreamResponse(200, {
            "choices": [{"message": {"content": "这不是 JSON"}}],
            "usage": {"prompt_tokens": 10, "completion_tokens": 5},
        })
        monkeypatch.setattr(app_module.httpx, "AsyncClient", _fake_client_factory(response=fake))
        r = client.post("/v1/analyze", headers=AUTH, json={
            "request_id": "req-up-2", "knowledge_tree_version": "math-g5-v1",
            "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
        })
        assert r.status_code == 422
        assert r.json()["error"]["code"] == "invalid_ai_response"
        assert "analysis" not in r.json()
    finally:
        _restore(old)


def test_upstream_500_returns_502(monkeypatch):
    old = _real_mode_with_fake_key()
    try:
        fake = _FakeUpstreamResponse(500, {})
        monkeypatch.setattr(app_module.httpx, "AsyncClient", _fake_client_factory(response=fake))
        r = client.post("/v1/analyze", headers=AUTH, json={
            "request_id": "req-up-3", "knowledge_tree_version": "math-g5-v1",
            "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
        })
        assert r.status_code == 502
        assert r.json()["error"]["code"] == "upstream_error"
    finally:
        _restore(old)


def test_upstream_timeout_returns_504(monkeypatch):
    import httpx

    old = _real_mode_with_fake_key()
    try:
        monkeypatch.setattr(
            app_module.httpx, "AsyncClient",
            _fake_client_factory(exc=httpx.TimeoutException("timeout")),
        )
        r = client.post("/v1/analyze", headers=AUTH, json={
            "request_id": "req-up-4", "knowledge_tree_version": "math-g5-v1",
            "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
        })
        assert r.status_code == 504
        assert r.json()["error"]["code"] == "upstream_timeout"
        assert r.json()["error"]["retryable"] is True
    finally:
        _restore(old)


# ---------- 一次上游尝试上限（小g 7249093648，CI 测试专用） ----------

def _single_attempt_mode():
    """启用一次上限并归零计数（用完恢复，避免污染其他测试）。"""
    old_cap = app_module.SINGLE_UPSTREAM_ATTEMPT
    app_module.SINGLE_UPSTREAM_ATTEMPT = True
    app_module._reset_upstream_attempts()
    return old_cap


def _restore_single_attempt(old_cap):
    app_module.SINGLE_UPSTREAM_ATTEMPT = old_cap
    app_module._reset_upstream_attempts()


def _counting_fake_client_factory(response=None, exc=None):
    """与 _fake_client_factory 同款，另记 post() 调用次数。"""
    import httpx
    calls = []

    class FakeClient:
        def __init__(self, *args, **kwargs):
            pass

        async def __aenter__(self):
            return self

        async def __aexit__(self, *a):
            return False

        async def post(self, url, headers=None, json=None):
            calls.append(url)
            if exc is not None:
                raise exc
            return response

    return FakeClient, calls


def _analyze_body(request_id):
    return {
        "request_id": request_id, "knowledge_tree_version": "math-g5-v1",
        "images": [{"role": "original", "mime": "image/jpeg", "base64": IMG}],
        "candidate_nodes": [{"id": "M_DEC_DIV_02", "name": "除数是小数的小数除法"}],
    }


def test_single_attempt_second_call_refused(monkeypatch):
    old = _real_mode_with_fake_key()
    old_cap = _single_attempt_mode()
    try:
        fake, calls = _counting_fake_client_factory(
            response=_FakeUpstreamResponse(200, _upstream_ok_payload(app_module.mock_analysis())))
        monkeypatch.setattr(app_module.httpx, "AsyncClient", fake)
        r1 = client.post("/v1/analyze", headers=AUTH, json=_analyze_body("req-cap-1"))
        assert r1.status_code == 200
        r2 = client.post("/v1/analyze", headers=AUTH, json=_analyze_body("req-cap-2"))
        assert r2.status_code == 429
        assert r2.json()["error"]["code"] == "single_attempt_exceeded"
        assert "analysis" not in r2.json()
        assert len(calls) == 1  # 上游只被调过一次
        assert client.get("/health").json()["upstream_attempts"] == 1
    finally:
        _restore(old)
        _restore_single_attempt(old_cap)


def test_single_attempt_timeout_counts(monkeypatch):
    import httpx

    old = _real_mode_with_fake_key()
    old_cap = _single_attempt_mode()
    try:
        fake, calls = _counting_fake_client_factory(exc=httpx.TimeoutException("timeout"))
        monkeypatch.setattr(app_module.httpx, "AsyncClient", fake)
        r1 = client.post("/v1/analyze", headers=AUTH, json=_analyze_body("req-cap-t1"))
        assert r1.status_code == 504  # 超时也算一次
        r2 = client.post("/v1/analyze", headers=AUTH, json=_analyze_body("req-cap-t2"))
        assert r2.status_code == 429
        assert r2.json()["error"]["code"] == "single_attempt_exceeded"
        assert len(calls) == 1
    finally:
        _restore(old)
        _restore_single_attempt(old_cap)


def test_single_attempt_covers_toc_path(monkeypatch):
    old = _real_mode_with_fake_key()
    old_cap = _single_attempt_mode()
    try:
        fake, calls = _counting_fake_client_factory(
            response=_FakeUpstreamResponse(200, _upstream_ok_payload(app_module.mock_analysis())))
        monkeypatch.setattr(app_module.httpx, "AsyncClient", fake)
        r1 = client.post("/v1/analyze", headers=AUTH, json=_analyze_body("req-cap-c1"))
        assert r1.status_code == 200
        r2 = client.post("/v1/textbook/toc", headers=AUTH, json={
            "request_id": "req-cap-c2", "textbook_title": "t", "page_count": 12,
            "images": [], "page_numbers": [],
        })
        assert r2.status_code == 429  # 上限覆盖所有上游路径
        assert r2.json()["error"]["code"] == "single_attempt_exceeded"
        assert len(calls) == 1
    finally:
        _restore(old)
        _restore_single_attempt(old_cap)


def test_single_attempt_off_by_default(monkeypatch):
    """默认关闭：生产行为不变，同一进程可多次上游调用。"""
    old = _real_mode_with_fake_key()
    try:
        app_module._reset_upstream_attempts()
        fake, calls = _counting_fake_client_factory(
            response=_FakeUpstreamResponse(200, _upstream_ok_payload(app_module.mock_analysis())))
        monkeypatch.setattr(app_module.httpx, "AsyncClient", fake)
        assert client.post("/v1/analyze", headers=AUTH, json=_analyze_body("req-cap-d1")).status_code == 200
        assert client.post("/v1/analyze", headers=AUTH, json=_analyze_body("req-cap-d2")).status_code == 200
        assert len(calls) == 2
    finally:
        _restore(old)
        app_module._reset_upstream_attempts()
