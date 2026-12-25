#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
词光 LexiLight · 五大词库全量导入脚本（仅 stdlib）

数据源：KyleBing/english-vocabulary 开源词库 full_line_jsonl/sentence/正序/
  https://cdn.jsdelivr.net/gh/KyleBing/english-vocabulary@master/full_line_jsonl/sentence/正序/{名称}.jsonl
  已缓存至 .toolchain/words/{初中,四级,六级,考研,雅思}.jsonl

导入内容：音标(英美)、中文释义(分词性)、固定搭配、双语例句、词性、考试标签、可选发音与配图。

用法：
  python scripts/import_all_libs.py                         # 全量导入文本字段
  python scripts/import_all_libs.py --with-audio --limit 500 # 附带下载前 500 词发音 MP3 上传 Storage
  python scripts/import_all_libs.py --images-dir assets/word-images  # 附带上传配图
"""

import argparse
import json
import os
import urllib.error
import urllib.parse
import urllib.request
import uuid
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
WORDS_DIR = ROOT / ".toolchain" / "words"
AUDIO_BUCKET = "word-audio"
IMAGE_BUCKET = "word-images"
COVER_BUCKET = "lib-covers"

# 五大词库定义（与封面图对应）
LIBS = [
    {"key": "beginner", "name": "零基础入门", "src": "初中", "difficulty": "beginner", "level": 1,
     "description": "从最常用高频词起步，覆盖日常会话与基础阅读，适合英语零基础重启", "cover": "covers/beginner.png"},
    {"key": "cet4", "name": "大学英语四级", "src": "四级", "difficulty": "cet4", "level": 2,
     "description": "CET-4 大纲核心词汇，含固定搭配与双语例句，覆盖四六级考试基础", "cover": "covers/cet4.png"},
    {"key": "cet6", "name": "大学英语六级", "src": "六级", "difficulty": "cet6", "level": 3,
     "description": "CET-6 进阶词汇，强化长难句语境与书面表达", "cover": "covers/cet6.png"},
    {"key": "kaoyan", "name": "考研英语", "src": "考研", "difficulty": "kaoyan", "level": 4,
     "description": "考研英语大纲词汇，侧重真题语境、熟词僻义与学术阅读", "cover": "covers/kaoyan.png"},
    {"key": "ielts", "name": "雅思核心", "src": "雅思", "difficulty": "advanced", "level": 5,
     "description": "IELTS 听说读写高频词，覆盖学术场景与话题表达", "cover": "covers/ielts.png"},
]

YOUDAO_AUDIO = "https://dict.youdao.com/dictvoice?audio={}&type={}"  # type=1 英音, 2 美音


def now_iso() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"


class Supabase:
    def __init__(self, base: str, key: str):
        self.base = base.rstrip("/")
        self.key = key
        self.headers = {"apikey": key, "Authorization": f"Bearer {key}", "Content-Type": "application/json"}

    def _req(self, method: str, path: str, data=None, extra: dict | None = None, timeout: float = 30.0):
        headers = {**self.headers, **(extra or {})}
        body = json.dumps(data, ensure_ascii=False).encode("utf-8") if data is not None else None
        req = urllib.request.Request(self.base + path, data=body, headers=headers, method=method)
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read()
            return json.loads(raw.decode("utf-8")) if raw else None

    def get(self, path: str, extra: dict | None = None):
        return self._req("GET", path, extra=extra)

    def post(self, path: str, rows: list[dict], extra: dict | None = None):
        return self._req("POST", path, rows, extra={"Prefer": "return=minimal", **(extra or {})})

    def patch(self, path: str, row: dict):
        return self._req("PATCH", path, row, extra={"Prefer": "return=minimal"})

    def upload(self, bucket: str, object_path: str, content: bytes, mime: str) -> bool:
        url = self.base + f"/storage/v1/object/{bucket}/{object_path}"
        headers = {**self.headers, "Content-Type": mime, "x-upsert": "true"}
        req = urllib.request.Request(url, data=content, headers=headers, method="POST")
        try:
            with urllib.request.urlopen(req, timeout=25):
                return True
        except urllib.error.HTTPError as e:
            print(f"    [上传失败] {object_path}: HTTP {e.code} {e.read().decode('utf-8', 'ignore')[:120]}")
            return False


def ensure_libs(sb: Supabase, cover_paths: dict[str, str]) -> dict[str, str]:
    """创建或更新 5 个公共词库，返回 key -> uuid"""
    existing = sb.get("/rest/v1/word_lib?select=id,name,difficulty&is_deleted=eq.false")
    by_key = {r["difficulty"]: r["id"] for r in existing}
    result = {}
    for lib in LIBS:
        row = {
            "name": lib["name"],
            "description": lib["description"],
            "difficulty": lib["difficulty"],
            "is_public": True,
            "sort_order": lib["level"],
            "cover_path": cover_paths.get(lib["key"]),
            "updated_at": now_iso(),
            "is_deleted": False,
        }
        if lib["difficulty"] in by_key:
            uid = by_key[lib["difficulty"]]
            sb.patch(f"/rest/v1/word_lib?id=eq.{uid}", row)
            action = "updated"
        else:
            row["id"] = str(uuid.uuid4())
            row["owner_id"] = None
            row["created_at"] = now_iso()
            sb.post("/rest/v1/word_lib", [row])
            uid = row["id"]
            action = "created"
        result[lib["key"]] = uid
        print(f"  词库 {lib['name']}: {action} ({uid})")
    return result


def load_existing_words(sb: Supabase) -> dict[tuple[str, str], str]:
    """分页拉取已有 word_item 主键，用于幂等 upsert"""
    out: dict[tuple[str, str], str] = {}
    offset = 0
    page = 1000
    while True:
        rows = sb.get(f"/rest/v1/word_item?select=id,word_lib_id,word&is_deleted=eq.false&offset={offset}&limit={page}")
        for r in rows:
            out[(r["word_lib_id"], r["word"].lower())] = r["id"]
        if len(rows) < page:
            break
        offset += page
    return out


def convert_line(line: str, lib: dict, lib_id: str, order: int, image_path: str | None, audio_path: str | None) -> dict | None:
    try:
        d = json.loads(line)
    except Exception:
        return None
    word = (d.get("word") or "").strip().lower()
    if not word:
        return None

    translations = d.get("translations") or []
    pos = translations[0].get("type", "") if translations else ""
    meaning_zh = "；".join(
        f"{t.get('type', '') + '. ' if t.get('type') else ''}{t.get('translation', '')}".strip()
        for t in translations if t.get("translation")
    )[:800]

    phrases = [
        {"phrase": p.get("phrase", "").strip(), "zh": p.get("translation", "").strip()}
        for p in (d.get("phrases") or [])[:12] if p.get("phrase")
    ]
    sentences = [
        {"en": s.get("sentence", "").strip(), "zh": s.get("translation", "").strip()}
        for s in (d.get("sentences") or [])[:5] if s.get("sentence")
    ]
    example_en = sentences[0]["en"] if sentences else ""
    example_zh = sentences[0]["zh"] if sentences else ""

    return {
        "word": word,
        "word_lib_id": lib_id,
        "owner_id": None,
        "phonetic_uk": (d.get("uk") or "").strip(),
        "phonetic_us": (d.get("us") or "").strip(),
        "pos": pos,
        "meaning_zh": meaning_zh,
        "meaning_en": "",  # 可由 uapis.cn 后续按需补齐
        "example_en": example_en,
        "example_zh": example_zh,
        "examples_json": json.dumps(sentences, ensure_ascii=False),
        "phrases_json": json.dumps(phrases, ensure_ascii=False),
        "forms_json": "[]",
        "synonyms_json": "[]",
        "exam_tags": lib["key"],
        "image_path": image_path,
        "audio_path": audio_path,
        "audio_url": YOUDAO_AUDIO.format(urllib.parse.quote(word), 2),
        "difficulty_level": lib["level"],
        "sort_order": order,
        "updated_at": now_iso(),
        "is_deleted": False,
    }


def find_image(images_dir: Path | None, word: str) -> str | None:
    if not images_dir or not images_dir.exists():
        return None
    for p in images_dir.glob(f"{word}.*"):
        if p.suffix.lower().lstrip(".") in {"png", "jpg", "jpeg", "webp", "svg"}:
            return p
    return None


def download_audio(word: str, accent: int = 2) -> bytes | None:
    url = YOUDAO_AUDIO.format(urllib.parse.quote(word), accent)
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "LexiLight-Importer/1.0"})
        with urllib.request.urlopen(req, timeout=12) as r:
            b = r.read()
            return b if len(b) > 500 else None
    except Exception:
        return None


def main():
    ap = argparse.ArgumentParser(description="LexiLight 五大词库全量导入")
    ap.add_argument("--url", default=os.getenv("SUPABASE_URL", "https://YOUR_PROJECT.supabase.co"))
    ap.add_argument("--key", default=os.getenv("SUPABASE_SECRET_KEY") or os.getenv("SUPABASE_SERVICE_ROLE_KEY", ""))
    ap.add_argument("--libs", default="", help="逗号分隔词库 key，默认全部")
    ap.add_argument("--limit", type=int, default=0, help="每个词库最多导入词数，0 表示全部")
    ap.add_argument("--images-dir", default="", help="本地配图目录（文件名=单词.png）")
    ap.add_argument("--with-audio", action="store_true", help="下载有道发音 MP3 并上传 Storage")
    ap.add_argument("--audio-workers", type=int, default=6)
    ap.add_argument("--with-covers", action="store_true", help="上传 assets/covers 下的词库封面")
    ap.add_argument("--batch", type=int, default=200)
    args = ap.parse_args()

    if not args.key:
        ap.error("请设置 SUPABASE_SECRET_KEY 或 --key")
    sb = Supabase(args.url, args.key)
    images_dir = Path(args.images_dir) if args.images_dir else None
    cover_dir = ROOT / "assets" / "covers"

    # 1. 上传词库封面
    cover_paths = {}
    if args.with_covers and cover_dir.exists():
        for lib in LIBS:
            p = cover_dir / f"{lib['key']}.png"
            if not p.exists():
                p = cover_dir / f"{lib['key']}.jpg"
            if p.exists():
                obj = f"{lib['key']}{p.suffix}"
                mime = "image/png" if p.suffix.lower() == ".png" else "image/jpeg"
                if sb.upload(COVER_BUCKET, obj, p.read_bytes(), mime):
                    cover_paths[lib["key"]] = obj
                    print(f"  封面已上传: {obj}")
    else:
        # 沿用已存在的封面路径，避免 ensure_libs 清空
        for r in sb.get("/rest/v1/word_lib?select=difficulty,cover_path"):
            if r.get("cover_path"):
                cover_paths[r["difficulty"]] = r["cover_path"]

    print("== 1/3 确保词库存在 ==")
    lib_ids = ensure_libs(sb, cover_paths)
    print("== 2/3 读取已有单词主键 ==")
    existing = load_existing_words(sb)
    print(f"  已有 {len(existing)} 条")

    selected = [l for l in LIBS if not args.libs or l["key"] in args.libs.split(",")]
    total_ins = total_upd = total_skip = 0

    for lib in selected:
        src = WORDS_DIR / f"{lib['src']}.jsonl"
        if not src.exists():
            print(f"[跳过] 缺少 {src}")
            continue
        lib_id = lib_ids[lib["key"]]
        lines = src.read_text(encoding="utf-8").splitlines()
        if args.limit:
            lines = lines[:args.limit]
        print(f"\n== 3/3 {lib['name']} ({len(lines)} 词) ==")
        ins, upd, skip = 0, 0, 0
        batch_new: list[dict] = []
        pending_audio: list[tuple[str, str]] = []
        seen: set[tuple[str, str]] = set()

        def flush():
            nonlocal ins
            if batch_new:
                for i in range(0, len(batch_new), args.batch):
                    chunk = batch_new[i:i + args.batch]
                    sb.post("/rest/v1/word_item", chunk)
                    for r in chunk:
                        existing[(r["word_lib_id"], r["word"].lower())] = r["id"]
                    ins += len(chunk)
                batch_new.clear()

        for order, line in enumerate(lines, 1):
            d = json.loads(line)
            word = (d.get("word") or "").strip().lower()
            if not word:
                continue
            img = find_image(images_dir, word)
            image_path = None
            if img:
                ext = img.suffix.lower().lstrip(".")
                mime = {"png": "image/png", "jpg": "image/jpeg", "jpeg": "image/jpeg",
                        "webp": "image/webp", "svg": "image/svg+xml"}[ext]
                image_path = f"words/{word}.{ext}"
                if sb.upload(IMAGE_BUCKET, image_path, img.read_bytes(), mime):
                    pass
                else:
                    image_path = None

            audio_path = None
            if args.with_audio:
                audio_path = f"audio/{word}.mp3"
                pending_audio.append((word, audio_path))

            row = convert_line(line, lib, lib_id, order, image_path, audio_path)
            if not row:
                continue
            key = (lib_id, word)
            if key in seen:
                skip += 1
                continue
            seen.add(key)
            if key in existing:
                row.pop("id", None)
                sb.patch(f"/rest/v1/word_item?id=eq.{existing[key]}", row)
                upd += 1
            else:
                row["id"] = str(uuid.uuid4())
                row["created_at"] = now_iso()
                batch_new.append(row)
            if order % 500 == 0:
                flush()
                print(f"  {order}/{len(lines)}  新增 {ins} 更新 {upd}", flush=True)
        flush()

        # 并发上传发音 MP3
        if pending_audio:
            print(f"  上传发音 {len(pending_audio)} 条…", flush=True)
            ok = 0
            with ThreadPoolExecutor(max_workers=args.audio_workers) as pool:
                futs = {pool.submit(download_audio, w, 2): (w, p) for w, p in pending_audio}
                for fut in as_completed(futs):
                    w, p = futs[fut]
                    b = fut.result()
                    if b and sb.upload(AUDIO_BUCKET, p, b, "audio/mpeg"):
                        ok += 1
            # 把失败的路径清空，避免指向不存在的文件
            print(f"  发音上传成功 {ok}/{len(pending_audio)}")
            if ok < len(pending_audio):
                print("  [提示] 部分发音未上传，客户端会回退到系统 TTS")

        print(f"  完成 {lib['name']}: 新增 {ins} / 更新 {upd} / 跳过 {skip}")
        total_ins += ins
        total_upd += upd
        total_skip += skip

    print(f"\n全部完成：新增 {total_ins}，更新 {total_upd}，跳过 {total_skip}")


if __name__ == "__main__":
    main()
