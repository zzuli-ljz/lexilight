#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
词光 LexiLight · 单词配图批量上传与绑定

把 assets/word-images/<word>.jpg|png|webp 上传到 Supabase Storage word-images 桶，
并把所有词库中同名单词的 image_path 指向该图，实现一次配图、五大词库共用。

用法：
  export SUPABASE_SECRET_KEY="sb_secret_..."
  python scripts/upload_word_images.py
"""

import argparse
import json
import os
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
IMG_DIR = ROOT / "assets" / "word-images"
BUCKET = "word-images"
MIME = {"png": "image/png", "jpg": "image/jpeg", "jpeg": "image/jpeg",
        "webp": "image/webp", "svg": "image/svg+xml"}


def now_iso():
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"


class SB:
    def __init__(self, base, key):
        self.base = base.rstrip("/")
        self.h = {"apikey": key, "Authorization": f"Bearer {key}", "Content-Type": "application/json"}

    def get(self, path):
        req = urllib.request.Request(self.base + path, headers=self.h)
        with urllib.request.urlopen(req, timeout=30) as r:
            return json.loads(r.read().decode("utf-8"))

    def patch(self, path, body):
        req = urllib.request.Request(self.base + path, data=json.dumps(body, ensure_ascii=False).encode("utf-8"),
                                     headers={**self.h, "Prefer": "return=minimal"}, method="PATCH")
        with urllib.request.urlopen(req, timeout=30):
            return True

    def upload(self, path, content, mime):
        req = urllib.request.Request(self.base + f"/storage/v1/object/{BUCKET}/{path}",
                                     data=content, headers={**self.h, "Content-Type": mime, "x-upsert": "true"}, method="POST")
        with urllib.request.urlopen(req, timeout=30):
            return True


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--url", default=os.getenv("SUPABASE_URL", "https://YOUR_PROJECT.supabase.co"))
    ap.add_argument("--key", default=os.getenv("SUPABASE_SECRET_KEY") or os.getenv("SUPABASE_SERVICE_ROLE_KEY", ""))
    ap.add_argument("--dir", default=str(IMG_DIR))
    args = ap.parse_args()
    if not args.key:
        ap.error("请设置 SUPABASE_SECRET_KEY")

    sb = SB(args.url, args.key)
    files = {}
    for p in Path(args.dir).glob("*"):
        ext = p.suffix.lower().lstrip(".")
        if ext in MIME:
            files[p.stem.lower()] = (p, ext)
    if not files:
        print("没有找到图片文件")
        return

    print(f"准备上传 {len(files)} 张配图…")
    uploaded = {}
    for word, (p, ext) in sorted(files.items()):
        obj = f"words/{word}.{ext}"
        try:
            sb.upload(obj, p.read_bytes(), MIME[ext])
            uploaded[word] = obj
        except Exception as e:
            print(f"  [失败] {word}: {e}")
    print(f"上传成功 {len(uploaded)} 张，开始绑定单词…")

    bound = 0
    for word, obj in uploaded.items():
        rows = sb.get(f"/rest/v1/word_item?select=id&word=eq.{urllib.parse.quote(word)}&is_deleted=eq.false")
        for r in rows:
            sb.patch(f"/rest/v1/word_item?id=eq.{r['id']}", {"image_path": obj, "updated_at": now_iso()})
            bound += 1
    print(f"完成：上传 {len(uploaded)} 张，绑定 {bound} 个词条")


if __name__ == "__main__":
    main()
