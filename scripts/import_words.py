#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
词光 LexiLight · 免费词典 API 批量抓取 / 清洗 / 入库脚本（仅 stdlib，无需 pip install）

数据源：
  1) https://api.dictionaryapi.dev/api/v2/entries/en/<word>   音标、词性、英文释义、英文例句（免费无密钥）
  2) https://api.mymemory.translated.net/get?q=...&langpair=en|zh-CN  中文释义/例句翻译（免费额度）

用法示例：
  export SUPABASE_URL="https://xxxx.supabase.co"
  export SUPABASE_SECRET_KEY="sb_secret_..."          # 新版 secret key（或旧版 SUPABASE_SERVICE_ROLE_KEY）
  python import_words.py --lib-id <词库UUID> --words-file words.txt --images-dir ./images

words.txt：每行一个单词；也支持 "word,中文释义" 覆盖自动翻译。
images/：文件名与单词一致（apple.png / apple.jpg），自动上传至 Supabase Storage word-images 桶。
"""

import argparse
import csv
import json
import os
import re
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from datetime import datetime, timezone
from pathlib import Path

DICT_API = "https://api.dictionaryapi.dev/api/v2/entries/en/{}"
TRANSLATE_API = "https://api.mymemory.translated.net/get?q={}&langpair=en%7Czh-CN"


def http_json(url: str, headers: dict | None = None, timeout: float = 12.0):
    req = urllib.request.Request(url, headers={"User-Agent": "LexiLight-Importer/1.0", **(headers or {})})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def sb_headers(key: str, extra: dict | None = None) -> dict:
    return {
        "apikey": key,
        "Authorization": f"Bearer {key}",
        "Content-Type": "application/json",
        **(extra or {}),
    }


def now_iso() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%S.%f")[:-3] + "Z"


def translate_zh(text: str) -> str:
    if not text.strip():
        return ""
    try:
        url = TRANSLATE_API.format(urllib.parse.quote(text[:220]))
        data = http_json(url)
        return (data.get("responseData") or {}).get("translatedText", "") or ""
    except Exception as exc:
        print(f"    [翻译跳过] {exc}", file=sys.stderr)
        return ""


def fetch_dictionary(word: str, do_translate: bool = True) -> dict | None:
    """拉取并清洗单个单词：返回与 word_item 表字段一致的 dict"""
    try:
        arr = http_json(DICT_API.format(urllib.parse.quote(word)))
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise
    entry = arr[0] if isinstance(arr, list) and arr else arr
    phonetics = entry.get("phonetics") or []
    us = next((p.get("text") for p in phonetics if "_us_" in (p.get("audio") or "") or "us" in (p.get("audio") or "")), "")
    uk = next((p.get("text") for p in phonetics if "_gb_" in (p.get("audio") or "") or "gb" in (p.get("audio") or "")), "")
    fallback = next((p.get("text") for p in phonetics if p.get("text")), "") or entry.get("phonetic") or ""
    us = us or fallback
    uk = uk or us

    pos, meaning_en, example_en = "", "", ""
    for m in entry.get("meanings") or []:
        for d in m.get("definitions") or []:
            if d.get("definition"):
                pos = m.get("partOfSpeech") or ""
                meaning_en = re.sub(r"\s+", " ", d["definition"]).strip()
                example_en = re.sub(r"\s+", " ", d.get("example") or "").strip()
                break
        if meaning_en:
            break

    first_sentence = re.split(r"(?<=[.!?])\s+", example_en)[0] if example_en else ""
    meaning_zh = translate_zh(first_sentence or meaning_en) if do_translate else ""
    example_zh = translate_zh(first_sentence) if (do_translate and first_sentence) else ""
    return {
        "word": (entry.get("word") or word).strip().lower(),
        "phonetic_us": us.strip(),
        "phonetic_uk": uk.strip(),
        "pos": pos.strip(),
        "meaning_en": meaning_en,
        "meaning_zh": meaning_zh,
        "example_en": example_en,
        "example_zh": example_zh,
    }


def upload_image(base: str, key: str, bucket: str, path: Path, word: str, overwrite: bool = False) -> str | None:
    ext = path.suffix.lower().lstrip(".")
    if ext not in {"png", "jpg", "jpeg", "webp", "svg"}:
        return None
    mime = {"png": "image/png", "jpg": "image/jpeg", "jpeg": "image/jpeg", "webp": "image/webp", "svg": "image/svg+xml"}[ext]
    object_path = f"words/{word}.{ext}"
    url = f"{base}/storage/v1/object/{bucket}/{object_path}"
    headers = sb_headers(key, {"Content-Type": mime, "x-upsert": "true" if overwrite else "false"})
    try:
        req = urllib.request.Request(url, data=path.read_bytes(), headers=headers, method="POST")
        with urllib.request.urlopen(req, timeout=20):
            return object_path
    except urllib.error.HTTPError as e:
        print(f"    [图片上传失败] {object_path}: HTTP {e.code} {e.read().decode('utf-8', 'ignore')[:160]}", file=sys.stderr)
        return None


def find_existing(base: str, key: str, word: str, lib_id: str | None) -> dict | None:
    url = f"{base}/rest/v1/word_item?word=eq.{urllib.parse.quote(word)}&is_deleted=eq.false&select=id,word"
    if lib_id:
        url += f"&word_lib_id=eq.{lib_id}"
    else:
        url += "&owner_id=is.null"
    rows = http_json(url, sb_headers(key))
    return rows[0] if rows else None


def upsert_word(base: str, key: str, row: dict, lib_id: str | None, overwrite: bool) -> str:
    existing = find_existing(base, key, row["word"], lib_id)
    if existing:
        if not overwrite:
            return "skip"
        rid = existing["id"]
        req = urllib.request.Request(
            f"{base}/rest/v1/word_item?id=eq.{rid}",
            data=json.dumps(row, ensure_ascii=False).encode("utf-8"),
            headers=sb_headers(key, {"Prefer": "return=minimal"}),
            method="PATCH",
        )
        with urllib.request.urlopen(req, timeout=20):
            return "update"
    row["id"] = str(uuid.uuid4())
    row["word_lib_id"] = lib_id
    row["owner_id"] = None
    req = urllib.request.Request(
        f"{base}/rest/v1/word_item",
        data=json.dumps([row], ensure_ascii=False).encode("utf-8"),
        headers=sb_headers(key, {"Prefer": "return=minimal"}),
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=20):
        return "insert"


def read_words(path: Path) -> list[tuple[str, str]]:
    """支持每行一个词或 word,中文释义；也支持 CSV 首列单词"""
    out = []
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        parts = next(csv.reader([line]))
        word = parts[0].strip().lower()
        if not re.fullmatch(r"[a-z][a-z\s'-]*", word):
            continue
        out.append((word, parts[1].strip() if len(parts) > 1 else ""))
    return out


def main():
    ap = argparse.ArgumentParser(description="LexiLight 免费词典 API 批量导入")
    ap.add_argument("--url", default=os.getenv("SUPABASE_URL", ""), help="Supabase Project URL")
    ap.add_argument("--key", default=os.getenv("SUPABASE_SECRET_KEY") or os.getenv("SUPABASE_SERVICE_ROLE_KEY", ""),
                    help="secret key / service_role key（仅本地使用）")
    ap.add_argument("--lib-id", default="", help="目标公共词库 UUID（不填则导入为公共词 owner_id=null）")
    ap.add_argument("--words-file", required=True, help="单词列表 txt/csv")
    ap.add_argument("--images-dir", default="", help="配图目录，文件名需与单词一致")
    ap.add_argument("--delay", type=float, default=0.4, help="每次 API 请求间隔秒数（友好限速）")
    ap.add_argument("--no-translate", action="store_true", help="跳过 MyMemory 中文翻译")
    ap.add_argument("--overwrite", action="store_true", help="覆盖已存在的释义与配图")
    args = ap.parse_args()

    base = args.url.rstrip("/")
    if not base or not args.key:
        ap.error("请通过 --url/--key 或环境变量提供 Supabase 配置")
    words_file = Path(args.words_file)
    if not words_file.exists():
        ap.error(f"单词文件不存在：{words_file}")
    img_dir = Path(args.images_dir) if args.images_dir else None

    words = read_words(words_file)
    stats = {"insert": 0, "update": 0, "skip": 0, "not_found": 0, "error": 0}
    print(f"共读取 {len(words)} 个单词，开始处理…")
    for idx, (word, manual_zh) in enumerate(words, 1):
        print(f"[{idx}/{len(words)}] {word}", end=" ", flush=True)
        try:
            data = fetch_dictionary(word, do_translate=not args.no_translate and not manual_zh)
            if data is None:
                stats["not_found"] += 1
                print("未收录，跳过")
                continue
            if manual_zh:
                data["meaning_zh"] = manual_zh
            if img_dir and img_dir.exists():
                for p in img_dir.glob(f"{word}.*"):
                    data["image_path"] = upload_image(base, args.key, "word-images", p, word, overwrite=args.overwrite)
                    if data["image_path"]:
                        break
            data["updated_at"] = now_iso()
            data["is_deleted"] = False
            action = upsert_word(base, args.key, data, args.lib_id or None, overwrite=args.overwrite)
            stats[action] += 1
            print(f"{action} · {data['meaning_zh'][:28] or data['meaning_en'][:28]}")
        except Exception as exc:
            stats["error"] += 1
            print(f"失败：{exc}", file=sys.stderr)
        time.sleep(args.delay)
    print("\n完成：", json.dumps(stats, ensure_ascii=False))


if __name__ == "__main__":
    main()
