#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""词光管理台本地代理：同源转发 Supabase 请求，绕开浏览器 file:// 跨域/插件拦截。

用法：python admin/start_admin.py
然后浏览器打开终端显示的地址（默认 http://127.0.0.1:8765/）。
"""
import argparse
import http.server
import os
import re
import socketserver
import sys
import threading
import urllib.error
import urllib.parse
import urllib.request
import webbrowser

DEFAULT_TARGET = "https://YOUR_PROJECT.supabase.co"
HERE = os.path.dirname(os.path.abspath(__file__))
INDEX = os.path.join(HERE, "index.html")
LOCAL_CFG = os.path.join(HERE, "local-config.js")


def local_target():
    """从本机 local-config.js 读取 Project URL，未配置时回退到占位符。"""
    try:
        text = open(LOCAL_CFG, encoding="utf-8").read()
        m = re.search(r'url\s*:\s*["\'](https://[^"\']+\.supabase\.co)["\']', text)
        if m:
            return m.group(1)
    except OSError:
        pass
    return DEFAULT_TARGET

HOP_HEADERS = {
    "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
    "te", "trailers", "transfer-encoding", "upgrade", "host",
    "content-length", "accept-encoding", "origin", "referer", "cookie",
}

TARGET = DEFAULT_TARGET


class ProxyHandler(http.server.BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stdout.write("[%s] %s\n" % (self.address_string(), fmt % args))
        sys.stdout.flush()

    def _send(self, code, body, content_type="text/plain; charset=utf-8", extra=None):
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def _proxy(self, method):
        path = self.path
        if not path.startswith("/sb/"):
            return self._send(404, b"Not Found")
        suffix = path[len("/sb"):]
        url = TARGET.rstrip("/") + suffix
        length = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(length) if length else None
        headers = {}
        for k, v in self.headers.items():
            if k.lower() not in HOP_HEADERS:
                headers[k] = v
        headers.setdefault("Accept-Encoding", "identity")
        req = urllib.request.Request(url, data=body, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=90) as resp:
                data = resp.read()
                out_headers = {}
                for k, v in resp.headers.items():
                    if k.lower() not in HOP_HEADERS and k.lower() != "content-encoding":
                        out_headers[k] = v
                self.send_response(resp.status)
                for k, v in out_headers.items():
                    self.send_header(k, v)
                self.send_header("Content-Length", str(len(data)))
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                if method != "HEAD":
                    self.wfile.write(data)
        except urllib.error.HTTPError as e:
            data = e.read()
            self._send(e.code, data, e.headers.get("Content-Type", "application/json; charset=utf-8"))
        except Exception as e:
            msg = ("代理请求失败：" + str(e)).encode("utf-8")
            self._send(502, msg, "text/plain; charset=utf-8")

    def do_GET(self):
        if self.path.startswith("/sb/"):
            return self._proxy("GET")
        if self.path in ("/", "/index.html"):
            with open(INDEX, "rb") as f:
                return self._send(200, f.read(), "text/html; charset=utf-8")
        return self._send(404, b"Not Found")

    def do_POST(self):
        return self._proxy("POST")

    def do_PUT(self):
        return self._proxy("PUT")

    def do_PATCH(self):
        return self._proxy("PATCH")

    def do_DELETE(self):
        return self._proxy("DELETE")

    def do_HEAD(self):
        if self.path.startswith("/sb/"):
            return self._proxy("HEAD")
        return self._send(404, b"")

    def do_OPTIONS(self):
        return self._proxy("OPTIONS")


class Server(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


def main():
    global TARGET
    ap = argparse.ArgumentParser()
    ap.add_argument("--port", type=int, default=8765)
    ap.add_argument("--target", default=None)
    ap.add_argument("--no-browser", action="store_true")
    args = ap.parse_args()
    TARGET = (args.target or local_target()).rstrip("/")

    port = args.port
    for _ in range(20):
        try:
            srv = Server(("127.0.0.1", port), ProxyHandler)
            break
        except OSError:
            port += 1
    else:
        print("无法启动本地服务：端口全部被占用")
        sys.exit(1)

    url = "http://127.0.0.1:%d/" % port
    print("词光管理台已启动：%s" % url)
    print("Supabase 目标：%s" % TARGET)
    print("关闭本窗口即可停止服务。")
    sys.stdout.flush()
    if not args.no_browser:
        threading.Timer(0.6, lambda: webbrowser.open(url)).start()
    try:
        srv.serve_forever()
    except KeyboardInterrupt:
        print("\n已停止")
        srv.server_close()


if __name__ == "__main__":
    main()
