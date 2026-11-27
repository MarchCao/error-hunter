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
