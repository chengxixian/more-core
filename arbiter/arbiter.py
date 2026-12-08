#!/usr/bin/env python3
"""
Standalone Arbiter HTTP service for dynamic Worker port allocation and discovery
(Thesis Section 4.4.11 & Appendix A).

Endpoints:
  POST /register   -> body: {"worker_id": int, "host": str, "port": int}
                      returns: {"worker_id": int, "host": str, "port": int}
  GET  /workers    -> returns: {"workers": [{"worker_id": int, "host": str, "port": int}, ...]}
  GET  /health     -> returns: {"status": "ok", "registered": int}
"""

from __future__ import annotations

import argparse
import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Dict


class WorkerRegistry:
    def __init__(self, base_port: int = 25566) -> None:
        self._lock = threading.Lock()
        self._base_port = base_port
        self._workers: Dict[int, dict] = {}

    def register(self, worker_id: int, host: str, requested_port: int) -> dict:
        with self._lock:
            existing = self._workers.get(worker_id)
            if requested_port > 0:
                port = requested_port
            elif existing is not None:
                port = int(existing["port"])
            else:
                used = {int(w["port"]) for w in self._workers.values()}
                port = self._base_port + max(0, worker_id - 1)
                while port in used:
                    port += 1

            entry = {
                "worker_id": int(worker_id),
                "host": host or "127.0.0.1",
                "port": int(port),
            }
            self._workers[int(worker_id)] = entry
            return dict(entry)

    def list_workers(self) -> list[dict]:
        with self._lock:
            return [dict(self._workers[k]) for k in sorted(self._workers.keys())]


def make_handler(registry: WorkerRegistry):
    class ArbiterHandler(BaseHTTPRequestHandler):
        def _send_json(self, code: int, payload: dict) -> None:
            body = json.dumps(payload).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self) -> None:
            if self.path == "/workers":
                self._send_json(200, {"workers": registry.list_workers()})
            elif self.path == "/health":
                self._send_json(200, {"status": "ok", "registered": len(registry.list_workers())})
            else:
                self._send_json(404, {"error": "not found"})

        def do_POST(self) -> None:
            if self.path != "/register":
                self._send_json(404, {"error": "not found"})
                return
            length = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(length) if length > 0 else b"{}"
            try:
                data = json.loads(raw.decode("utf-8"))
                worker_id = int(data["worker_id"])
                host = str(data.get("host", "127.0.0.1"))
                port = int(data.get("port", 0))
            except Exception as exc:
                self._send_json(400, {"error": f"invalid request: {exc}"})
                return

            assigned = registry.register(worker_id, host, port)
            print(f"[Arbiter] Registered Worker {assigned['worker_id']} at {assigned['host']}:{assigned['port']}", flush=True)
            self._send_json(200, assigned)

        def log_message(self, format: str, *args) -> None:
            return

    return ArbiterHandler


def main() -> None:
    parser = argparse.ArgumentParser(description="Distributed Minecraft (DSL) Arbiter Service")
    parser.add_argument("--host", default="0.0.0.0", help="Listen host (default: 0.0.0.0)")
    parser.add_argument("--port", type=int, default=8080, help="Listen port (default: 8080)")
    parser.add_argument("--base-port", type=int, default=25566, help="First auto-assigned Worker port (default: 25566)")
    args = parser.parse_args()

    registry = WorkerRegistry(base_port=args.base_port)
    server = ThreadingHTTPServer((args.host, args.port), make_handler(registry))
    print(f"[Arbiter] Listening on http://{args.host}:{args.port} (base-port={args.base_port})", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\n[Arbiter] Shutting down.", flush=True)
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
