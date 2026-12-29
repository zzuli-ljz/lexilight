#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
词光 LexiLight · 抽象词配图（动词 / 形容词 / 副词，无名词词性的词）

第一层（--mode rule，0 token）：用词库自带搭配里的具象名词锚点改写搜索词（如 abandon ship）；
第二层（--mode llm，需便宜文本模型）：让模型把抽象词转成 1~2 个「具象画面英文搜索词」
（如 abhorrent -> disgusted face / rotten food；abruptly -> cliff edge），再交给 Pixabay 搜图。
搜索不限定 photo（插画/照片混合），选图规则：查询词命中 tags + 横向 1.2~2.0；llm 模式信任查询词本身，
取第一条比例合格的结果；不达标就留空。

用法：
  python scripts/fill_abstract_images.py --mode rule --sample 30 --no-upload
  python scripts/fill_abstract_images.py --mode llm --sample 30 --no-upload
  python scripts/fill_abstract_images.py --mode llm --no-upload                  # 全量（试跑）
  python scripts/fill_abstract_images.py --mode llm                              # 全量（上传写库）
默认 LLM 接口：智谱 https://open.bigmodel.cn/api/paas/v4/chat/completions + glm-4.5-flash（免费，关闭 thinking 提速）
  Key 来源：--llm-key / 环境变量 DEEPSEEK_API_KEY、LLM_API_KEY、ZHIPUAI_API_KEY / .toolchain/llm.key
  （可用 --llm-url/--llm-model 改成 DeepSeek、豆包等兼容接口）
"""

import argparse
import json
import os
import random
import re
import sys
import threading
import time
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import fill_word_images as fw

TOOL = fw.TOOL
CTX_FILE = TOOL / "word_context.json"
ABSTRACT_STATE = TOOL / "abstract_state.json"
QUERY_CACHE = TOOL / "abstract_queries.json"
PREVIEW_DIR = TOOL / "preview-abstract"
LLM_KEY_FILE = TOOL / "llm.key"
DEFAULT_LLM_URL = "https://open.bigmodel.cn/api/paas/v4/chat/completions"   # 智谱（免费模型 glm-4.5-flash）
DEFAULT_LLM_MODEL = "glm-4.5-flash"
SEARCH_INTERVAL = 0.65
MISS_COOLDOWN = 24 * 3600
MAX_WIDTH = 480

STOP = {
    "a", "an", "the", "of", "to", "in", "on", "at", "for", "with", "by", "from", "and", "or", "but",
    "as", "is", "are", "was", "were", "be", "been", "being", "it", "its", "this", "that", "these",
    "those", "his", "her", "their", "our", "your", "my", "he", "she", "they", "we", "you", "i",
    "not", "no", "so", "if", "than", "then", "into", "about", "over", "under", "up", "down", "out",
    "off", "away", "back", "do", "does", "did", "done", "have", "has", "had", "will", "would",
    "can", "could", "shall", "should", "may", "might", "must", "one", "oneself", "some", "any",
    "more", "most", "very", "too", "also", "all", "each", "other", "such", "own", "same", "both",
}


def log(msg):
    print(time.strftime("%H:%M:%S"), msg, flush=True)


def now_ts():
    return int(time.time())


# ---------------------------------------------------------------- 选词
def pos_tokens(pos_set):
    out = set()
    for p in pos_set:
        for t in p.lower().split("&"):
            t = t.strip().strip(".")
            if t:
                out.add(t)
    return out


def abstract_words(by, state):
    """无图、无名词词性、非纯功能词、非已处理过的单词"""
    func = {"prep", "conj", "pron", "art", "int", "num", "aux", "modal", "interj", "abbr", "det", "pl"}
    out = []
    for k, d in by.items():
        if d["image"] or k in state.get("ok", {}):
            continue
        ts = pos_tokens(d["pos"])
        if "n" in ts:
            continue
        if ts and ts <= func:
            continue
        if not re.fullmatch(r"[a-z][a-z\- ]*", k):
            continue
        out.append(d)
    return out


class AbsState:
    def __init__(self):
        self.lock = threading.Lock()
        if ABSTRACT_STATE.exists():
            self.d = json.loads(ABSTRACT_STATE.read_text(encoding="utf-8"))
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

    def mark_miss(self, k):
        with self.lock:
            self.d["miss"][k] = now_ts()

    def save(self):
        with self.lock:
            tmp = ABSTRACT_STATE.with_suffix(".tmp")
            tmp.write_text(json.dumps(self.d, ensure_ascii=False), encoding="utf-8")
            os.replace(tmp, ABSTRACT_STATE)


# ---------------------------------------------------------------- 搜索词生成
def build_rule_queries(word, ctx, noun_lookup):
    """规则版：优先「搭配短语 + 含具象名词锚点」，其次短语，最后原词兜底"""
    w = word.lower()
    vs = fw.word_variants(w)
    cands = []
    for ph in (ctx.get("phrases") or [])[:8]:
        toks = re.findall(r"[a-z']+", ph.lower())
        if not (2 <= len(toks) <= 4):
            continue
        if not any(t in vs for t in toks):
            continue
        toks2 = [t for t in toks if t not in STOP]
        others = [t for t in toks2 if t not in vs]
        if not others:
            continue
        score = 2 if any(noun_lookup.get(t) for t in others) else 1
        cands.append((score, len(toks), ph))
    cands.sort(key=lambda x: (-x[0], x[1]))
    qs = [ph for _, _, ph in cands[:2]]
    qs.append(word)
    # 去重保序
    seen, out = set(), []
    for q in qs:
        if q.lower() not in seen:
            seen.add(q.lower())
            out.append(q)
    return out


LLM_SYSTEM = """你是英语学习 App 的配图策划。为每个英语单词给出用于 Pixabay 图库的英文「具象画面搜索词」。
要求：
1. 每个单词给 1~2 个英文搜索词（每个 1~3 个单词），必须是照片或插画能直接表现的具体事物、场景、动作，或通用的概念视觉符号（如 灯泡=idea、锁=security、天平=justice、上升箭头=growth）。
2. 不要直接输出抽象词本身（例如不要给 abhorrent 输出 "abhorrent"），要用画面表达它的意思，比如 "disgusted face"、"rotten food"。
3. 如果实在找不到能表达该词意思的画面（例如语法虚词、极冷门术语、无语义的词），q 给空数组 []。
4. 只输出 JSON 对象，不要解释。格式：{"items":[{"w":"abandon","q":["abandoned car","empty road"]},{"w":"abide","q":[]}]}
输入项字段：w=单词，zh=中文释义，ex=英文例句（可能为空）。"""


def llm_queries_batch(items, url, model, key, retries=6, disable_thinking=True):
    """items: [{"w":..,"zh":..,"ex":..}] → {word: [q1,q2]}"""
    body = {
        "model": model,
        "messages": [
            {"role": "system", "content": LLM_SYSTEM},
            {"role": "user", "content": json.dumps(items, ensure_ascii=False)},
        ],
        "temperature": 0.2,
        "max_tokens": 1500,
        "response_format": {"type": "json_object"},
    }
    # 智谱 4.5 系列默认会先输出思考过程（拖慢 3~5 倍），这里关掉；其他兼容接口不传该字段
    if disable_thinking and "bigmodel.cn" in url:
        body["thinking"] = {"type": "disabled"}
    for attempt in range(retries + 1):
        try:
            req = urllib.request.Request(
                url, data=json.dumps(body).encode("utf-8"),
                headers={"Content-Type": "application/json", "Authorization": f"Bearer {key}"})
            with urllib.request.urlopen(req, timeout=120) as r:
                data = json.loads(r.read().decode("utf-8"))
            content = data["choices"][0]["message"]["content"] or ""
            content = content.strip()
            if content.startswith("```"):
                content = re.sub(r"^```[a-zA-Z]*\s*", "", content)
                content = re.sub(r"\s*```$", "", content)
            obj = json.loads(content)
            raw_items = obj.get("items", []) if isinstance(obj, dict) else (obj if isinstance(obj, list) else [])
            out = {}
            for it in raw_items:
                if not isinstance(it, dict):
                    continue
                w = str(it.get("w") or it.get("word") or "").strip().lower()
                q = it.get("q") if it.get("q") is not None else it.get("queries") or []
                if isinstance(q, str):
                    q = [q]
                q = [str(x).strip() for x in q if str(x).strip()][:2]
                if w:
                    out[w] = q
            return out
        except Exception as e:
            if attempt == retries:
                raise
            # 429 限流 / 5xx 退避更久
            wait = 2 + attempt * 2
            if isinstance(e, urllib.error.HTTPError) and e.code in (429, 500, 502, 503, 504):
                wait = 10 * (attempt + 1)   # 免费模型并发上限导致的 429：退避后重试
            time.sleep(wait)
    return {}


# ---------------------------------------------------------------- 搜索与选图
def pix_search(key, q, per_page=10):
    """图片类型不限定（照片+插画+矢量）；横向；安全搜索"""
    params = {
        "key": key, "q": q, "lang": "en", "orientation": "horizontal",
        "safesearch": "true", "per_page": str(per_page),
    }
    url = fw.PIX_API + "?" + urllib.parse.urlencode(params)
    for attempt in range(3):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "LexiLight-ImageFiller/1.0"})
            with urllib.request.urlopen(req, timeout=25) as r:
                return json.loads(r.read().decode("utf-8")).get("hits") or []
        except urllib.error.HTTPError as e:
            if e.code == 400:
                raise SystemExit("Pixabay 返回 400：API key 无效或参数错误")
            if e.code in (429, 502, 503):
                time.sleep(30 if e.code == 429 else 5)
                continue
            raise
        except (urllib.error.URLError, TimeoutError, OSError):
            time.sleep(3)
    return []


def _content_tokens(text):
    return [t for t in re.findall(r"[a-z0-9]+", text.lower()) if t not in STOP]


def _tag_hits_query(tag, qtoks):
    tt = set(re.findall(r"[a-z0-9]+", tag.lower()))
    for x in qtoks:
        if tt & fw.word_variants(x):
            return True
    return False


def choose_hit(hits, query, relax=False):
    """选图：比例 1.2~2.0、宽≥600；tags 命中查询词优先，主标签命中排最前（relax=True 时 tags 不命中也可）"""
    qt = _content_tokens(query) or [query.lower()]
    best = None
    for i, h in enumerate(hits):
        w = int(h.get("webformatWidth") or 0)
        ht = int(h.get("webformatHeight") or 0)
        if w < 600 or ht <= 0 or not (1.2 <= w / ht <= 2.0):
            continue
        tags = [t.strip() for t in (h.get("tags") or "").split(",") if t.strip()]
        primary = bool(tags) and _tag_hits_query(tags[0], qt)
        anym = primary or any(_tag_hits_query(t, qt) for t in tags[1:])
        if not anym and not relax:
            continue
        score = (0 if primary else (1 if anym else 2), i)
        if best is None or score < best[0]:
            best = (score, h)
    return best[1] if best else None


# ---------------------------------------------------------------- 主流程
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--mode", choices=["rule", "llm"], default="rule")
    ap.add_argument("--limit", type=int, default=0)
    ap.add_argument("--sample", type=int, default=0)
    ap.add_argument("--no-upload", action="store_true", help="试跑：只下载预览，不上传不改库不写状态")
    ap.add_argument("--workers", type=int, default=10)
    ap.add_argument("--key", default=os.getenv("PIXABAY_KEY", ""))
    ap.add_argument("--llm-key", default=(os.getenv("ZHIPUAI_API_KEY") or os.getenv("DEEPSEEK_API_KEY")
                                         or os.getenv("LLM_API_KEY") or ""))
    ap.add_argument("--llm-thinking", action="store_true", help="智谱 4.5 系列保留思考过程（默认关闭以提速）")
    ap.add_argument("--llm-url", default=DEFAULT_LLM_URL)
    ap.add_argument("--llm-model", default=DEFAULT_LLM_MODEL)
    ap.add_argument("--llm-batch", type=int, default=20)
    ap.add_argument("--llm-workers", type=int, default=2, help="模型并发生成批次数（智谱免费 glm-4.5-flash 上限为 2）")
    args = ap.parse_args()

    sb_url, sb_key = fw.load_supabase_cfg()
    sb = fw.Supabase(sb_url, sb_key)
    if not fw.SNAPSHOT.exists():
        fw.refresh_snapshot(sb)
    if not CTX_FILE.exists():
        raise SystemExit("缺少 .toolchain/word_context.json，请先重建词库上下文")

    key = args.key.strip() or (fw.KEY_FILE.read_text(encoding="utf-8").strip() if fw.KEY_FILE.exists() else "")
    if not key:
        raise SystemExit("缺少 Pixabay API key")

    llm_key = args.llm_key.strip()
    if args.mode == "llm" and not llm_key and LLM_KEY_FILE.exists():
        llm_key = LLM_KEY_FILE.read_text(encoding="utf-8").strip()
    if args.mode == "llm" and not llm_key:
        raise SystemExit("llm 模式需要模型 API key：--llm-key / DEEPSEEK_API_KEY / .toolchain/llm.key")

    by = fw.load_targets()
    ctx_all = json.loads(CTX_FILE.read_text(encoding="utf-8"))
    state = AbsState()

    # 名词查询表：判断某个 token 在词库中是否为名词（用于 rule 模式找具象锚点）
    noun_lookup = {}
    for k, d in by.items():
        if "n" in pos_tokens(d["pos"]):
            noun_lookup[k] = True

    cands = abstract_words(by, state.d)
    pend = cands if args.no_upload else [d for d in cands if not state.is_done(d["word"].lower())]
    if args.sample:
        random.seed(20261229)
        pend = random.sample(pend, min(args.sample, len(pend)))
    elif args.limit:
        pend = pend[:args.limit]
    log(f"抽象词候选 {len(cands)}，本轮待处理 {len(pend)}，模式 {args.mode}"
        + ("（试跑，不上传）" if args.no_upload else ""))

    # ---- 查询词：rule 现场生成；llm 先批量生成并缓存
    qcache = {}
    if QUERY_CACHE.exists():
        qcache = json.loads(QUERY_CACHE.read_text(encoding="utf-8"))
    queries = {}
    if args.mode == "rule":
        for d in pend:
            k = d["word"].lower()
            queries[k] = build_rule_queries(d["word"], ctx_all.get(k, {}), noun_lookup)
    else:
        need = [d for d in pend if d["word"].lower() not in qcache]
        total_need = len(need)
        log(f"查询词缓存命中 {len(pend) - len(need)}，需调用模型生成 {total_need} 个词")
        if need:
            lock = threading.Lock()
            done_n = {"n": 0}

            def run_batch(batch):
                items = []
                for d in batch:
                    k = d["word"].lower()
                    c = ctx_all.get(k, {})
                    zh = "；".join(t["t"] for t in c.get("trans", [])[:2])[:60]
                    ex = (c.get("sentences") or [{}])[0].get("en", "")[:90]
                    items.append({"w": d["word"], "zh": zh, "ex": ex})
                try:
                    res = llm_queries_batch(items, args.llm_url, args.llm_model, llm_key,
                                            disable_thinking=not args.llm_thinking)
                except Exception as e:
                    # 单批失败不拖垮整轮：不写入缓存，后面补跑
                    log(f"[模型批次失败] {len(batch)} 词稍后补跑: {type(e).__name__} {e}")
                    return
                with lock:
                    for it in items:
                        qcache[it["w"].lower()] = res.get(it["w"].lower(), [])
                    done_n["n"] += len(items)
                    log(f"模型生成查询词 {done_n['n']}/{total_need}")
                    QUERY_CACHE.write_text(json.dumps(qcache, ensure_ascii=False), encoding="utf-8")

            for rnd in range(4):
                todo = [d for d in pend if d["word"].lower() not in qcache]
                if not todo:
                    break
                if rnd:
                    log(f"第 {rnd + 1} 轮补跑未完成词 {len(todo)} 个")
                    time.sleep(5)
                batches = [todo[i:i + args.llm_batch] for i in range(0, len(todo), args.llm_batch)]
                with ThreadPoolExecutor(max_workers=max(1, args.llm_workers)) as lex:
                    list(lex.map(run_batch, batches))
                QUERY_CACHE.write_text(json.dumps(qcache, ensure_ascii=False), encoding="utf-8")
            left = sum(1 for d in pend if d["word"].lower() not in qcache)
            if left:
                log(f"仍有 {left} 个词未生成查询词（下轮运行会继续）")
        for d in pend:
            k = d["word"].lower()
            queries[k] = list(qcache.get(k) or [])
    n_none = sum(1 for d in pend if not queries.get(d["word"].lower()))
    log(f"无可用搜索词的词：{n_none} 个（将直接跳过）")

    # ---- 搜索 + 选中 + 下载上传
    out_dir = PREVIEW_DIR if args.no_upload else fw.IMG_OUT
    out_dir.mkdir(parents=True, exist_ok=True)

    stats = {"hit": 0, "miss": 0, "fail": 0}
    stat_lock = threading.Lock()
    save_lock = threading.Lock()
    save_counter = {"n": 0}
    failures = []

    rate_lock = threading.Lock()
    next_slot = {"t": time.time()}

    def rate_limit():
        with rate_lock:
            t = max(time.time(), next_slot["t"])
            next_slot["t"] = t + SEARCH_INTERVAL
        wait = t - time.time()
        if wait > 0:
            time.sleep(wait)

    def save_state():
        if not args.no_upload:
            state.save()

    def maybe_save():
        if args.no_upload:
            return
        with save_lock:
            save_counter["n"] += 1
            if save_counter["n"] % 10 == 0:
                state.save()

    def process_one(d):
        word = d["word"]
        k = word.lower()
        qs = queries.get(k) or []
        if not qs:
            state.mark_miss(k)
            with stat_lock:
                stats["miss"] += 1
                print(f"  - {word:<18} 无可配画面（查询词为空）", flush=True)
            maybe_save()
            return

        hit, used_q = None, None
        for q in qs:
            rate_limit()
            try:
                hits = pix_search(key, q)
            except SystemExit:
                raise
            except Exception as e:
                with stat_lock:
                    failures.append((word, f"search: {e}"))
                    print(f"  ! {word:<18} 搜索异常 {e}", flush=True)
                continue
            hit = choose_hit(hits, q, relax=(args.mode == "llm"))
            if hit:
                used_q = q
                break

        if not hit:
            state.mark_miss(k)
            with stat_lock:
                stats["miss"] += 1
                print(f"  - {word:<18} 未命中（q={qs}）", flush=True)
            maybe_save()
            return

        try:
            raw = fw.download_hit(hit)
        except Exception as e:
            with stat_lock:
                stats["fail"] += 1
                failures.append((word, f"download: {e}"))
                print(f"  ! {word:<18} 下载失败 {e}", flush=True)
            maybe_save()
            return

        try:
            data, ext = fw.encode_image(raw)
            rel = f"words/{fw.slug_of(word)}.{ext}"
            (out_dir / f"{fw.slug_of(word)}.{ext}").write_bytes(data)
            if not args.no_upload:
                sb.upload(rel, data, fw.MIME[ext])
                ids = d["ids"]
                for i in range(0, len(ids), 60):
                    sb.patch("/rest/v1/word_item?id=in.(" + ",".join(ids[i:i + 60]) + ")", {"image_path": rel})
                state.mark_ok(k, {"ts": now_ts(), "path": rel, "kb": len(data) // 1024, "q": used_q,
                                  "tags": (hit.get("tags") or "")[:120], "author": hit.get("user", ""),
                                  "page": hit.get("pageURL", "")})
            with stat_lock:
                stats["hit"] += 1
                print(f"  + {word:<18} 命中 [{used_q}] -> {rel if not args.no_upload else 'preview'} "
                      f"{len(data) // 1024}KB tags=[{(hit.get('tags') or '')[:50]}]", flush=True)
        except Exception as e:
            with stat_lock:
                stats["fail"] += 1
                failures.append((word, f"upload: {e}"))
                print(f"  ! {word:<18} 上传失败 {e}", flush=True)
        maybe_save()

    total = len(pend)
    with ThreadPoolExecutor(max_workers=max(1, args.workers)) as ex:
        futs = [ex.submit(process_one, d) for d in pend]
        for i, fut in enumerate(as_completed(futs), 1):
            fut.result()
            if i % 50 == 0 or i == total:
                save_state()
                log(f"进度 {i}/{total}  命中 {stats['hit']}  未命中 {stats['miss']}  失败 {stats['fail']}")

    save_state()
    log("==== 本轮结束 ====")
    log(f"命中 {stats['hit']}，未命中 {stats['miss']}，失败 {stats['fail']}")
    if args.no_upload:
        log(f"预览图在 {PREVIEW_DIR}")
    if failures:
        log("失败示例：" + "; ".join(f"{w}({r})" for w, r in failures[:5]))


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        print("\n已中断，进度已保存，重跑同一命令即可续传。")
