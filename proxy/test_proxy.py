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
