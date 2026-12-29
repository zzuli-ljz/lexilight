#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
词光 LexiLight · 零 token 自动配图（Pixabay 免费图库）

流程：读云端词库快照 → 筛出「无图 + 名词」的单词 → Pixabay 搜索 → 规则选图（tags 词形命中 + 横图）
→ 下载压缩到宽 480px JPEG → 上传 Storage(word-images) → 批量回写 word_item.image_path。

- 全程不调用任何大模型：词性来自词库自带 pos 字段，选图只靠 tags 字符串匹配 + 宽高比规则。
- 断点续跑：成功的词永久跳过；未命中(miss) 记录 24 小时内不重复请求（遵守 Pixabay 缓存要求）。
- 图片本地存 .toolchain/auto-word-images/（不进 git），云端 Storage 才是分发源，不入 APK。

用法：
  python scripts/fill_word_images.py --refresh                 # 拉云端词库快照
  python scripts/fill_word_images.py --sample 30 --no-upload   # 小批试跑，只下载预览图看效果
  python scripts/fill_word_images.py --workers 6               # 全量跑（Ctrl+C 中断，再跑自动续传）
"""

import argparse
import io
import json
import os
import random
import re
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from datetime import datetime, timezone
from pathlib import Path

try:
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
except Exception:
    pass

try:
    from PIL import Image
except ImportError:  # 没装 Pillow 就原样上传，不压缩
    Image = None

ROOT = Path(__file__).resolve().parent.parent
TOOL = ROOT / ".toolchain"
SNAPSHOT = TOOL / "words_snapshot.json"
STATE_FILE = TOOL / "image_fill_state.json"
KEY_FILE = TOOL / "pixabay.key"
IMG_OUT = TOOL / "auto-word-images"      # 压缩后的成品（待上传 / 已上传本地留档）
PREVIEW_DIR = TOOL / "preview-images"   # --no-upload 试跑图
LOCAL_CFG = ROOT / "admin" / "local-config.js"

BUCKET = "word-images"
MIME = {"jpg": "image/jpeg", "png": "image/png"}
PIX_API = "https://pixabay.com/api/"
SEARCH_INTERVAL = 0.65   # 秒/次 ≈ 92 次/分钟，低于 100/min 上限；按「发起时刻」固定节拍，不等返回
MISS_COOLDOWN = 24 * 3600
MAX_WIDTH = 480


def now_ts():
    return int(time.time())


def log(msg):
    print(time.strftime("%H:%M:%S"), msg, flush=True)


# ---------------------------------------------------------------- Supabase
def load_supabase_cfg():
    s = LOCAL_CFG.read_text(encoding="utf-8")
    url = re.search(r'url\s*:\s*"([^"]+)"', s).group(1)
    key = re.search(r'serviceKey\s*:\s*"([^"]+)"', s).group(1)
    return url.rstrip("/"), key


class Supabase:
    def __init__(self, url, key):
        self.base = url
        self.h = {"apikey": key, "Authorization": f"Bearer {key}", "Content-Type": "application/json"}

    def get(self, path, timeout=60):
        req = urllib.request.Request(self.base + path, headers=self.h)
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return json.loads(r.read().decode("utf-8"))

    def patch(self, path, body):
        req = urllib.request.Request(
            self.base + path, data=json.dumps(body, ensure_ascii=False).encode("utf-8"),
            headers={**self.h, "Prefer": "return=minimal"}, method="PATCH")
        with urllib.request.urlopen(req, timeout=30):
            return True

    def upload(self, rel_path, content, mime):
        req = urllib.request.Request(
            self.base + f"/storage/v1/object/{BUCKET}/{urllib.parse.quote(rel_path)}",
            data=content, headers={**self.h, "Content-Type": mime, "x-upsert": "true"}, method="POST")
        with urllib.request.urlopen(req, timeout=60):
            return True


def refresh_snapshot(sb):
    """拉取全部公共词条（含各自 image_path / pos）存本地快照"""
    rows, off = [], 0
    while True:
        q = ("word_item?select=id,word,pos,image_path,word_lib_id"
             f"&is_deleted=eq.false&owner_id=is.null&order=word.asc&limit=1000&offset={off}")
        batch = sb.get("/rest/v1/" + q)
        rows += batch
        off += len(batch)
        if len(batch) < 1000:
            break
    TOOL.mkdir(exist_ok=True)
    SNAPSHOT.write_text(json.dumps(rows, ensure_ascii=False), encoding="utf-8")
    log(f"快照已更新：{len(rows)} 条公共词条")


# ---------------------------------------------------------------- 选词
def has_noun(pos_set):
    for p in pos_set:
        for tok in p.lower().split("&"):
            if tok.strip().strip(".") == "n":
                return True
    return False


def load_targets():
    """返回 {word_lower: {"word": 原词, "ids": [word_item.id...], "pos": set, "image": 现有图}}"""
    rows = json.loads(SNAPSHOT.read_text(encoding="utf-8"))
    by = {}
    for r in rows:
        w = (r.get("word") or "").strip()
        if not w:
            continue
        k = w.lower()
        d = by.setdefault(k, {"word": w, "ids": [], "pos": set(), "image": None})
        d["ids"].append(r["id"])
        d["pos"].add((r.get("pos") or "").strip())
        if r.get("image_path"):
            d["image"] = r["image_path"]
    return by


def candidate_words(by):
    out = []
    for k, d in by.items():
        if d["image"]:
            continue
        if not has_noun(d["pos"]):
            continue
        # 跳过 "a." "adj." "façade" 这类特殊拼写，只留纯英文字母/连字符/空格
        if not re.fullmatch(r"[a-z][a-z\- ]*", k):
            continue
        out.append(d)
    return out


def slug_of(word):
    return re.sub(r"[^a-z0-9]+", "-", word.lower().replace("'", "")).strip("-")


# ---------------------------------------------------------------- Pixabay
def word_variants(w):
    w = w.lower()
    out = {w, w + "s", w + "es", w + "ed", w + "ing", w + "d", w + "'s", w + "er", w + "est"}
    if w.endswith("e"):
        out |= {w[:-1] + "ing", w[:-1] + "ed", w[:-1] + "er", w[:-1] + "est"}
    if w.endswith("y") and len(w) > 2:
        out |= {w[:-1] + "ies", w[:-1] + "ied", w[:-1] + "ier", w[:-1] + "iest"}
    if w.endswith("f"):
        out.add(w[:-1] + "ves")
    if w.endswith("fe"):
        out.add(w[:-2] + "ves")
    if len(w) >= 3 and w[-1] not in "aeiouwxy" and w[-2] in "aeiou" and w[-3] not in "aeiou":
        out |= {w + w[-1] + "ing", w + w[-1] + "ed"}
    return out


def _norm_tokens(text):
    return re.sub(r"[^a-z0-9]+", " ", text.lower()).split()


def tag_match(tag, word):
    """tag 是否命中该词（含词形变化；短语要求每个词都出现）"""
    tt = set(_norm_tokens(tag))
    wt = _norm_tokens(word)
    if not wt or not tt:
        return False
    if len(wt) == 1:
        return bool(tt & word_variants(wt[0]))
    return all(bool(tt & word_variants(x)) or x in tt for x in wt)


def choose_hit(hits, word):
    """从搜索结果里选最贴的一张：主标签命中优先 → 其他标签命中；横向、比例 1.2~2.0"""
    best = None
    for i, h in enumerate(hits):
        w = int(h.get("webformatWidth") or 0)
        ht = int(h.get("webformatHeight") or 0)
        if w < 600 or ht <= 0 or not (1.2 <= w / ht <= 2.0):
            continue
        tags = [t.strip() for t in (h.get("tags") or "").split(",") if t.strip()]
        if not tags:
            continue
        primary = tag_match(tags[0], word)
        if not primary and not any(tag_match(t, word) for t in tags[1:]):
            continue
        score = (0 if primary else 1, i)
        if best is None or score < best[0]:
            best = (score, h)
    return best[1] if best else None


def pix_search(key, word, per_page=10):
    params = {
        "key": key, "q": word.replace("-", " "), "lang": "en",
        "image_type": "photo", "orientation": "horizontal",
        "safesearch": "true", "order": "popular", "per_page": str(per_page),
    }
    url = PIX_API + "?" + urllib.parse.urlencode(params)
    for attempt in range(3):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "LexiLight-ImageFiller/1.0"})
            with urllib.request.urlopen(req, timeout=25) as r:
                return json.loads(r.read().decode("utf-8")).get("hits") or []
        except urllib.error.HTTPError as e:
            if e.code == 400:
                raise SystemExit("Pixabay 返回 400：API key 无效或参数错误")
            if e.code in (429, 503, 502):
                time.sleep(30 if e.code == 429 else 5)
                continue
            raise
        except (urllib.error.URLError, TimeoutError, OSError):
            time.sleep(3)
    return []


BROWSER_UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
              "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36")


def cdn_download_url(hit, size=640):
    """previewURL 是 cdn.pixabay.com 直链，把 _150 换成 _640 就是 640px 图。
    webformatURL 走 /get/ 短链，对共享出口 IP 极易 429，所以优先走 CDN。"""
    p = hit.get("previewURL") or ""
    if p:
        u = re.sub(r"_\d+\.(jpg|jpeg|png|webp)(\?.*)?$", rf"_{size}.\1", p)
        if u != p:
            return u
    return ""


def http_get_bytes(url, timeout=25):
    req = urllib.request.Request(url, headers={"User-Agent": BROWSER_UA, "Accept": "image/*,*/*;q=0.8"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


def download_hit(hit):
    """依次尝试 CDN 640 直链与 webformatURL，返回图片字节"""
    last_err = None
    for du in (cdn_download_url(hit, 640), hit.get("webformatURL"), cdn_download_url(hit, 1280)):
        if not du:
            continue
        for _ in range(2):
            try:
                return http_get_bytes(du)
            except Exception as e:  # 429/超时都退避后重试
                last_err = e
                time.sleep(2.0)
    raise last_err or RuntimeError("no download url")


# ---------------------------------------------------------------- 图片压缩
def encode_image(raw):
    """压缩到宽 <=480 的 JPEG；未装 Pillow 时原样保留（jpeg 当 jpg，png 当 png）"""
    if Image is not None:
        im = Image.open(io.BytesIO(raw))
        im = im.convert("RGB")
        if im.width > MAX_WIDTH:
            im = im.resize((MAX_WIDTH, max(1, round(im.height * MAX_WIDTH / im.width))), Image.LANCZOS)
        buf = io.BytesIO()
        im.save(buf, "JPEG", quality=72, optimize=True, progressive=True)
        return buf.getvalue(), "jpg"
    if raw[:2] == b"\xff\xd8":
        return raw, "jpg"
    if raw[:8] == b"\x89PNG\r\n\x1a\n":
        return raw, "png"
    return raw, "jpg"


# ---------------------------------------------------------------- 状态
class State:
    def __init__(self):
        self.lock = threading.Lock()
        if STATE_FILE.exists():
            self.d = json.loads(STATE_FILE.read_text(encoding="utf-8"))
        else:
            self.d = {"ok": {}, "miss": {}}
        self.d.setdefault("ok", {})
        self.d.setdefault("miss", {})

    def is_done(self, k):
        if k in self.d["ok"]:
            return True
        ts = self.d["miss"].get(k)
        return bool(ts and now_ts() - ts < MISS_COOLDOWN)

    def mark_ok(self, k, info):
        with self.lock:
            self.d["ok"][k] = info
            self.d["miss"].pop(k, None)

    def mark_miss(self, k, reason=""):
        with self.lock:
            self.d["miss"][k] = now_ts()

    def save(self):
        with self.lock:
            tmp = STATE_FILE.with_suffix(".tmp")
            tmp.write_text(json.dumps(self.d, ensure_ascii=False), encoding="utf-8")
            os.replace(tmp, STATE_FILE)


# ---------------------------------------------------------------- 主流程
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--refresh", action="store_true", help="重新拉取云端词库快照")
    ap.add_argument("--limit", type=int, default=0, help="只处理前 N 个候选词")
    ap.add_argument("--sample", type=int, default=0, help="随机抽 N 个候选词（与 --limit 二选一）")
    ap.add_argument("--no-upload", action="store_true", help="试跑：只本地下载预览，不上传不改库不写状态")
    ap.add_argument("--workers", type=int, default=10, help="搜索/下载/上传并发数")
    ap.add_argument("--key", default=os.getenv("PIXABAY_KEY", ""), help="Pixabay API key")
    args = ap.parse_args()

    sb_url, sb_key = load_supabase_cfg()
    sb = Supabase(sb_url, sb_key)

    if args.refresh or not SNAPSHOT.exists():
        refresh_snapshot(sb)

    key = args.key.strip()
    if not key and KEY_FILE.exists():
        key = KEY_FILE.read_text(encoding="utf-8").strip()
    if not key:
        raise SystemExit("缺少 Pixabay API key：放到 .toolchain/pixabay.key 或 --key 传入")

    by = load_targets()
    cands = candidate_words(by)
    state = State()

    if args.no_upload:
        pend = cands
    else:
        pend = [d for d in cands if not state.is_done(d["word"].lower())]
    if args.sample:
        random.seed(20261228)
        pend = random.sample(pend, min(args.sample, len(pend)))
    elif args.limit:
        pend = pend[:args.limit]

    total_words = len(by)
    with_img = sum(1 for d in by.values() if d["image"])
    log(f"唯一单词 {total_words}，已有图 {with_img}，名词候选 {len(cands)}，本轮待处理 {len(pend)}"
        + ("（试跑模式，不上传）" if args.no_upload else ""))

    out_dir = PREVIEW_DIR if args.no_upload else IMG_OUT
    out_dir.mkdir(parents=True, exist_ok=True)
    if Image is None:
        log("提示：未安装 Pillow，图片将原样上传（建议 python -m pip install Pillow）")

    stats = {"hit": 0, "miss": 0, "fail": 0}
    stat_lock = threading.Lock()
    save_lock = threading.Lock()
    save_counter = {"n": 0}
    failures = []

    # 固定节拍限速器：按「请求发起时刻」排队，让上一个请求的网络往返与等待时间重叠。
    # 旧版是「请求返回后再 sleep」，总间隔 = RTT + sleep ≈ 1.7s/词；新版 ≈ 0.65s/词，
    # 且仍不超过 Pixabay 100 次/分钟上限。
    rate_lock = threading.Lock()
    next_slot = {"t": time.time()}

    def rate_limit():
        with rate_lock:
            now = time.time()
            t = max(now, next_slot["t"])
            next_slot["t"] = t + SEARCH_INTERVAL
        wait = t - time.time()
        if wait > 0:
            time.sleep(wait)

    def bump(name):
        with stat_lock:
            stats[name] += 1

    def save_if_needed():
        if args.no_upload:
            return
        with save_lock:
            save_counter["n"] += 1
            if save_counter["n"] % 10 == 0:
                state.save()

    def upload_word(d, raw, hit):
        """压缩 → 落本地 → 上传 → 回写 DB → 记状态"""
        k = d["word"].lower()
        data, ext = encode_image(raw)
        rel = f"words/{slug_of(d['word'])}.{ext}"
        (out_dir / f"{slug_of(d['word'])}.{ext}").write_bytes(data)
        if args.no_upload:
            return ext, len(data), None
        sb.upload(rel, data, MIME[ext])
        ids = d["ids"]
        for i in range(0, len(ids), 60):
            chunk = ids[i:i + 60]
            sb.patch("/rest/v1/word_item?id=in.(" + ",".join(chunk) + ")", {"image_path": rel})
        state.mark_ok(k, {"ts": now_ts(), "path": rel, "kb": len(data) // 1024,
                          "author": hit.get("user", ""), "page": hit.get("pageURL", "")})
        return ext, len(data), rel

    def process_one(d):
        word = d["word"]
        k = word.lower()
        rate_limit()
        try:
            hits = pix_search(key, word)
        except SystemExit:
            raise
        except Exception as e:
            bump("fail")
            with stat_lock:
                failures.append((word, f"search: {e}"))
            log(f"[搜索异常] {word}: {e}")
            save_if_needed()
            return

        hit = choose_hit(hits, word)
        if not hit:
            bump("miss")
            if not args.no_upload:
                state.mark_miss(k)
            with stat_lock:
                print(f"  - {word:<18} 未命中（{len(hits)} 条结果均不符合规则）", flush=True)
            save_if_needed()
            return

        try:
            raw = download_hit(hit)
        except Exception as e:
            bump("fail")
            with stat_lock:
                failures.append((word, f"download: {e}"))
            log(f"[下载异常] {word}: {e}")
            save_if_needed()
            return

        try:
            ext, size, rel = upload_word(d, raw, hit)
        except Exception as e:
            bump("fail")
            with stat_lock:
                failures.append((word, f"upload: {e}"))
            log(f"[上传异常] {word}: {e}")
            save_if_needed()
            return

        bump("hit")
        with stat_lock:
            print(f"  + {word:<18} 命中 {rel or 'preview'} {size // 1024}KB "
                  f"tags=[{hit.get('tags', '')[:60]}] author={hit.get('user', '')}", flush=True)
        save_if_needed()

    total = len(pend)
    with ThreadPoolExecutor(max_workers=max(1, args.workers)) as ex:
        futs = [ex.submit(process_one, d) for d in pend]
        for i, fut in enumerate(as_completed(futs), 1):
            fut.result()  # SystemExit（key 无效）在这里冒泡退出
            if i % 50 == 0 or i == total:
                if not args.no_upload:
                    state.save()
                log(f"进度 {i}/{total}  命中 {stats['hit']}  未命中 {stats['miss']}  失败 {stats['fail']}")

    if not args.no_upload:
        state.save()

    log("==== 本轮结束 ====")
    log(f"命中 {stats['hit']}，未命中 {stats['miss']}，失败 {stats['fail']}")
    if args.no_upload:
        log(f"预览图在 {PREVIEW_DIR}，看效果后可跑全量（去掉 --no-upload）")
    if failures:
        log(f"失败示例（共 {len(failures)}）：" + "; ".join(f"{w}({r})" for w, r in failures[:5]))


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("\n已中断，已保存进度；重新运行同一命令即可续传。")
