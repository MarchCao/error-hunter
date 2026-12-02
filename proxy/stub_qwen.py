"""Runner 本地 Chat Completions stub（fixture 演练专用，用户 2026-11-29 定）。

只供 e2e 任务的 fixture-e2e 模式：代理的 QWEN_BASE_URL 指向本 stub，
用占位 Key、不读真实 Secret，MOCK_MODE=false，走代理正常解析与校验。
响应复用 proxy/app.py 的 mock_analysis()（与代理契约测试同一份 fixture）。

stub 只记录“收到一次请求且带合成图”：计数文件每行 {"n": 序号, "has_image": 是否带图,
"model": 模型名}，不打印、不保存图片内容、提示词与完整请求体。
本文件只用标准库，不依赖 FastAPI。
"""
import argparse
import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from app import mock_analysis

_count = 0
_count_lock = threading.Lock()
_count_file = "stub-requests.jsonl"


def _has_image(payload) -> bool:
    try:
        for msg in payload.get("messages", []):
            content = msg.get("content", [])
            if isinstance(content, list):
                for part in content:
                    if isinstance(part, dict) and part.get("type") == "image_url":
                        return True
    except Exception:
        return False
    return False


class _Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *args):  # 不打访问日志（请求体含图片，绝不落盘）
        pass

    def _send_json(self, status, obj):
        body = json.dumps(obj, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        if self.path == "/health":
            with _count_lock:
                n = _count
            self._send_json(200, {"status": "ok", "requests": n})
        else:
            self._send_json(404, {"error": "not_found"})

    def do_POST(self):
        global _count
        if self.path != "/chat/completions":
            self._send_json(404, {"error": "not_found"})
            return
        length = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(length) if length > 0 else b""
        try:
            payload = json.loads(raw.decode("utf-8"))
        except Exception:
            payload = {}
        has_image = _has_image(payload)
        model = payload.get("model") if isinstance(payload, dict) else None
        with _count_lock:
            _count += 1
            n = _count
            with open(_count_file, "a", encoding="utf-8") as f:
                f.write(json.dumps({"n": n, "has_image": has_image, "model": model}, ensure_ascii=False) + "\n")
        # 只记次数与是否带图，不记请求体、图片与提示词。
        print(f"stub request #{n} has_image={str(has_image).lower()}", flush=True)
        # 上游（千问）视角的响应：复用代理契约的分析结构，但去掉 Mock 标记
        # warnings——真实上游从不发“模拟数据”警告；fixture 须与真实路径
        # 无法区分，App 按 source 打标（本 stub 走真实路径，source=real）。
        analysis = mock_analysis()
        analysis["warnings"] = []
        self._send_json(200, {
            "choices": [{"message": {"role": "assistant",
                                     "content": json.dumps(analysis, ensure_ascii=False)}}],
            "usage": {"prompt_tokens": 100, "completion_tokens": 50},
            "model": "qwen3-vl-plus",
        })


def main():
    global _count_file
    p = argparse.ArgumentParser(description="本地 Chat Completions stub（fixture 演练）")
    p.add_argument("--port", type=int, default=8001)
    p.add_argument("--count-file", default="stub-requests.jsonl")
    args = p.parse_args()
    _count_file = args.count_file
    server = ThreadingHTTPServer(("127.0.0.1", args.port), _Handler)
    print(f"stub listening on 127.0.0.1:{args.port} count_file={_count_file}", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
