#!/usr/bin/env python3
"""为词库批量生成常见词形变化并回填 word_item.forms_json（本地维护脚本，不入库密钥）。

用法：
  python scripts/generate_word_forms.py --dry-run   # 只预览统计与样例，不写云端
  python scripts/generate_word_forms.py             # 回填全部词库
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CONFIG = ROOT / "admin" / "local-config.js"


def load_config() -> tuple[str, str]:
    text = CONFIG.read_text(encoding="utf-8")
    url = re.search(r'url\s*:\s*"([^"]+)"', text)
    key = re.search(r'serviceKey\s*:\s*"([^"]+)"', text)
    if not url or not key:
        raise SystemExit("admin/local-config.js 缺少 url 或 serviceKey")
    return url.group(1).rstrip("/"), key.group(1)


def api(url: str, key: str, path: str, method: str = "GET", body=None, prefer: str = "") -> str:
    data = json.dumps(body, ensure_ascii=False).encode("utf-8") if body is not None else None
    headers = {
        "apikey": key,
        "Authorization": f"Bearer {key}",
        "Accept": "application/json",
    }
    if data is not None:
        headers["Content-Type"] = "application/json"
    if prefer:
        headers["Prefer"] = prefer
    req = urllib.request.Request(url + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=60) as resp:
            return resp.read().decode("utf-8")
    except urllib.error.HTTPError as e:
        detail = e.read().decode("utf-8", errors="replace")
        raise SystemExit(f"HTTP {e.code} {path[:80]} -> {detail[:600]}")


# 常见不规则词形：原形 -> {标签: 词形}
IRREGULAR: dict[str, dict[str, str]] = {
    "be": {"三单": "is", "过去式": "was", "过去分词": "been", "现在分词": "being"},
    "go": {"三单": "goes", "过去式": "went", "过去分词": "gone", "现在分词": "going"},
    "have": {"三单": "has", "过去式/过去分词": "had", "现在分词": "having"},
    "do": {"三单": "does", "过去式": "did", "过去分词": "done", "现在分词": "doing"},
    "say": {"三单": "says", "过去式/过去分词": "said", "现在分词": "saying"},
    "get": {"三单": "gets", "过去式": "got", "过去分词": "gotten", "现在分词": "getting"},
    "make": {"三单": "makes", "过去式/过去分词": "made", "现在分词": "making"},
    "take": {"三单": "takes", "过去式": "took", "过去分词": "taken", "现在分词": "taking"},
    "see": {"三单": "sees", "过去式": "saw", "过去分词": "seen", "现在分词": "seeing"},
    "come": {"三单": "comes", "过去式": "came", "现在分词": "coming"},
    "know": {"三单": "knows", "过去式": "knew", "过去分词": "known", "现在分词": "knowing"},
    "give": {"三单": "gives", "过去式": "gave", "过去分词": "given", "现在分词": "giving"},
    "find": {"三单": "finds", "过去式/过去分词": "found", "现在分词": "finding"},
    "think": {"三单": "thinks", "过去式/过去分词": "thought", "现在分词": "thinking"},
    "tell": {"三单": "tells", "过去式/过去分词": "told", "现在分词": "telling"},
    "become": {"过去式": "became", "现在分词": "becoming"},
    "leave": {"过去式/过去分词": "left", "现在分词": "leaving"},
    "feel": {"过去式/过去分词": "felt", "现在分词": "feeling"},
    "put": {"过去式/过去分词": "put", "现在分词": "putting"},
    "mean": {"三单": "means", "过去式/过去分词": "meant", "现在分词": "meaning"},
    "keep": {"过去式/过去分词": "kept", "现在分词": "keeping"},
    "let": {"过去式/过去分词": "let", "现在分词": "letting"},
    "begin": {"过去式": "began", "过去分词": "begun", "现在分词": "beginning"},
    "show": {"过去式": "showed", "过去分词": "shown", "现在分词": "showing"},
    "hear": {"过去式/过去分词": "heard", "现在分词": "hearing"},
    "run": {"三单": "runs", "过去式": "ran", "现在分词": "running"},
    "hold": {"过去式/过去分词": "held", "现在分词": "holding"},
    "bring": {"过去式/过去分词": "brought", "现在分词": "bringing"},
    "write": {"过去式": "wrote", "过去分词": "written", "现在分词": "writing"},
    "sit": {"过去式/过去分词": "sat", "现在分词": "sitting"},
    "stand": {"过去式/过去分词": "stood", "现在分词": "standing"},
    "lose": {"过去式/过去分词": "lost", "现在分词": "losing"},
    "pay": {"过去式/过去分词": "paid", "现在分词": "paying"},
    "meet": {"过去式/过去分词": "met", "现在分词": "meeting"},
    "set": {"过去式/过去分词": "set", "现在分词": "setting"},
    "learn": {"过去式/过去分词": "learned", "现在分词": "learning"},
    "lead": {"过去式/过去分词": "led", "现在分词": "leading"},
    "understand": {"过去式/过去分词": "understood"},
    "speak": {"过去式": "spoke", "过去分词": "spoken", "现在分词": "speaking"},
    "read": {"过去式/过去分词": "read", "现在分词": "reading"},
    "spend": {"过去式/过去分词": "spent", "现在分词": "spending"},
    "grow": {"过去式": "grew", "过去分词": "grown", "现在分词": "growing"},
    "win": {"过去式/过去分词": "won", "现在分词": "winning"},
    "buy": {"过去式/过去分词": "bought", "现在分词": "buying"},
    "die": {"过去式/过去分词": "died", "现在分词": "dying"},
    "send": {"过去式/过去分词": "sent", "现在分词": "sending"},
    "build": {"过去式/过去分词": "built", "现在分词": "building"},
    "fall": {"过去式": "fell", "过去分词": "fallen", "现在分词": "falling"},
    "cut": {"过去式/过去分词": "cut", "现在分词": "cutting"},
    "eat": {"过去式": "ate", "过去分词": "eaten", "现在分词": "eating"},
    "drive": {"过去式": "drove", "过去分词": "driven", "现在分词": "driving"},
    "wear": {"过去式": "wore", "过去分词": "worn", "现在分词": "wearing"},
    "drink": {"过去式": "drank", "过去分词": "drunk", "现在分词": "drinking"},
    "sleep": {"过去式/过去分词": "slept", "现在分词": "sleeping"},
    "catch": {"过去式/过去分词": "caught", "现在分词": "catching"},
    "teach": {"过去式/过去分词": "taught", "现在分词": "teaching"},
    "fight": {"过去式/过去分词": "fought", "现在分词": "fighting"},
    "seek": {"过去式/过去分词": "sought", "现在分词": "seeking"},
    "draw": {"过去式": "drew", "过去分词": "drawn", "现在分词": "drawing"},
    "break": {"过去式": "broke", "过去分词": "broken", "现在分词": "breaking"},
    "choose": {"过去式": "chose", "过去分词": "chosen", "现在分词": "choosing"},
    "forget": {"过去式": "forgot", "过去分词": "forgotten", "现在分词": "forgetting"},
    "hide": {"过去式": "hid", "过去分词": "hidden", "现在分词": "hiding"},
    "ride": {"过去式": "rode", "过去分词": "ridden", "现在分词": "riding"},
    "rise": {"过去式": "rose", "过去分词": "risen", "现在分词": "rising"},
    "shake": {"过去式": "shook", "过去分词": "shaken", "现在分词": "shaking"},
    "steal": {"过去式": "stole", "过去分词": "stolen", "现在分词": "stealing"},
    "swim": {"过去式": "swam", "过去分词": "swum", "现在分词": "swimming"},
    "throw": {"过去式": "threw", "过去分词": "thrown", "现在分词": "throwing"},
    "wake": {"过去式": "woke", "过去分词": "woken", "现在分词": "waking"},
    "bear": {"过去式": "bore", "过去分词": "born", "现在分词": "bearing"},
    "beat": {"过去式": "beat", "过去分词": "beaten", "现在分词": "beating"},
    "bend": {"过去式/过去分词": "bent"}, "bind": {"过去式/过去分词": "bound"},
    "burn": {"过去式/过去分词": "burnt"}, "deal": {"过去式/过去分词": "dealt"},
    "feed": {"过去式/过去分词": "fed"}, "flee": {"过去式/过去分词": "fled"},
    "hang": {"过去式/过去分词": "hung"}, "lay": {"过去式/过去分词": "laid", "现在分词": "laying"},
    "lie": {"过去式": "lay", "过去分词": "lain", "现在分词": "lying"},
    "light": {"过去式/过去分词": "lit"}, "sing": {"过去式": "sang", "过去分词": "sung"},
    "sink": {"过去式": "sank", "过去分词": "sunk"}, "spin": {"过去式/过去分词": "spun"},
    "split": {"过去式/过去分词": "split"}, "spread": {"过去式/过去分词": "spread"},
    "stick": {"过去式/过去分词": "stuck"}, "strike": {"过去式/过去分词": "struck"},
    "swear": {"过去式": "swore", "过去分词": "sworn"}, "sweep": {"过去式/过去分词": "swept"},
    "swing": {"过去式/过去分词": "swung"}, "tear": {"过去式": "tore", "过去分词": "torn"},
    "weave": {"过去式": "wove", "过去分词": "woven"}, "weep": {"过去式/过去分词": "wept"},
    "wind": {"过去式/过去分词": "wound"}, "wring": {"过去式/过去分词": "wrung"},
    # 不规则名词复数
    "child": {"复数": "children"}, "man": {"复数": "men"}, "woman": {"复数": "women"},
    "person": {"复数": "people"}, "foot": {"复数": "feet"}, "tooth": {"复数": "teeth"},
    "goose": {"复数": "geese"}, "mouse": {"复数": "mice"}, "louse": {"复数": "lice"},
    "ox": {"复数": "oxen"}, "datum": {"复数": "data"}, "medium": {"复数": "media"},
    "criterion": {"复数": "criteria"}, "phenomenon": {"复数": "phenomena"},
    "analysis": {"复数": "analyses"}, "basis": {"复数": "bases"}, "crisis": {"复数": "crises"},
    "diagnosis": {"复数": "diagnoses"}, "hypothesis": {"复数": "hypotheses"},
    "parenthesis": {"复数": "parentheses"}, "thesis": {"复数": "theses"}, "axis": {"复数": "axes"},
    "stimulus": {"复数": "stimuli"}, "fungus": {"复数": "fungi"}, "cactus": {"复数": "cacti"},
    "focus": {"复数": "foci"}, "nucleus": {"复数": "nuclei"}, "radius": {"复数": "radii"},
    "alumnus": {"复数": "alumni"}, "formula": {"复数": "formulae"}, "index": {"复数": "indices"},
    "appendix": {"复数": "appendices"}, "matrix": {"复数": "matrices"}, "vertex": {"复数": "vertices"},
    "leaf": {"复数": "leaves"}, "knife": {"复数": "knives"}, "wolf": {"复数": "wolves"},
    "loaf": {"复数": "loaves"}, "thief": {"复数": "thieves"}, "shelf": {"复数": "shelves"},
    "half": {"复数": "halves"}, "calf": {"复数": "calves"}, "elf": {"复数": "elves"},
    "self": {"复数": "selves"}, "wife": {"复数": "wives"}, "scarf": {"复数": "scarves"},
    # 不规则比较级 / 最高级
    "good": {"比较级": "better", "最高级": "best"},
    "bad": {"比较级": "worse", "最高级": "worst"},
    "many": {"比较级": "more", "最高级": "most"},
    "much": {"比较级": "more", "最高级": "most"},
    "little": {"比较级": "less", "最高级": "least"},
    "far": {"比较级": "farther", "最高级": "farthest"},
    "old": {"比较级": "older", "最高级": "oldest"},
}

VOWELS = set("aeiou")
DOUBLED_EXCLUDE = set("wxy")


def doubled(stem: str) -> bool:
    if len(stem) < 3:
        return False
    return (
        stem[-1] not in DOUBLED_EXCLUDE
        and stem[-1] in "bcdfghjklmnpqrstvz"
        and stem[-1] == stem[-2]
        and stem[-3] in VOWELS
    )


def plural(w: str) -> str:
    if w.endswith(("s", "x", "ch", "sh", "z")):
        return w + "es"
    if w.endswith("y") and len(w) > 2 and w[-2] not in VOWELS:
        return w[:-1] + "ies"
    return w + "s"


def third_person(w: str) -> str:
    return plural(w)


def past(w: str) -> str:
    if w.endswith("e"):
        return w + "d"
    if w.endswith("y") and len(w) > 2 and w[-2] not in VOWELS:
        return w[:-1] + "ied"
    if doubled(w):
        return w + "ed"
    return w + "ed"


def ing(w: str) -> str:
    if w.endswith("ie"):
        return w[:-2] + "ying"
    if w.endswith("e") and not w.endswith("ee"):
        return w[:-1] + "ing"
    if doubled(w):
        return w + "ing"
    return w + "ing"


def comparative(w: str) -> str:
    if w.endswith("y") and len(w) > 2 and w[-2] not in VOWELS:
        return w[:-1] + "ier"
    if w.endswith("e"):
        return w + "r"
    if doubled(w):
        return w + "er"
    return w + "er"


def superlative(w: str) -> str:
    if w.endswith("y") and len(w) > 2 and w[-2] not in VOWELS:
        return w[:-1] + "iest"
    if w.endswith("e"):
        return w + "st"
    if doubled(w):
        return w + "est"
    return w + "est"


# 这些结尾的形容词通常用 more/most，不加 -er/-est
NO_ER_SUFFIX = ("ful", "less", "ous", "ive", "able", "ible", "ant", "ent", "ing", "ed", "al", "ic", "ish")


def takes_er(w: str) -> bool:
    if any(w.endswith(s) for s in NO_ER_SUFFIX):
        return False
    return len(re.findall(r"[aeiouy]+", w)) <= 2


def build_forms(word: str, pos: str) -> list[dict[str, str]]:
    w = word.strip().lower()
    if not w.isascii() or not w.isalpha() or len(w) < 2:
        return []
    forms: list[dict[str, str]] = []
    seen: set[str] = set()

    def add(name: str, value: str) -> None:
        if value and value != w and value not in seen:
            seen.add(value)
            forms.append({"name": name, "value": value})

    # 不规则优先；已覆盖的词性类别不再套规则，避免 went/goed、better/gooder 这类错误
    irregular = IRREGULAR.get(w, {})
    for name, value in irregular.items():
        add(name, value)
    irregular_labels = set(irregular.keys())

    tokens = {t.strip().strip('"') for t in re.split(r"[&,/]+", pos.lower())}
    is_noun = bool(tokens & {"n", "n."})
    is_verb = bool(tokens & {"v", "v.", "vt", "vi"})
    is_adj = bool(tokens & {"adj", "adj.", "a"})

    if is_noun and "复数" not in irregular_labels:
        add("复数", plural(w))
    if is_verb:
        if "三单" not in irregular_labels:
            add("三单", third_person(w))
        if not (irregular_labels & {"过去式", "过去分词", "过去式/过去分词"}):
            add("过去式/过去分词", past(w))
        if "现在分词" not in irregular_labels:
            add("现在分词", ing(w))
    if is_adj and takes_er(w):
        if "比较级" not in irregular_labels:
            add("比较级", comparative(w))
        if "最高级" not in irregular_labels:
            add("最高级", superlative(w))
    return forms[:8]


def fetch_all(url: str, key: str, limit: int | None) -> list[dict]:
    rows: list[dict] = []
    offset = 0
    while True:
        q = urllib.parse.urlencode({
            "select": "*",
            "is_deleted": "eq.false",
            "limit": "1000",
            "offset": str(offset),
            "order": "id.asc",
        })
        batch = json.loads(api(url, key, f"/rest/v1/word_item?{q}"))
        if not batch:
            break
        rows.extend(batch)
        offset += len(batch)
        if len(batch) < 1000 or (limit and len(rows) >= limit):
            break
    return rows[:limit] if limit else rows


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--dry-run", action="store_true", help="只预览统计与样例")
    ap.add_argument("--limit", type=int, default=None, help="只处理前 N 条")
    args = ap.parse_args()

    url, key = load_config()
    rows = fetch_all(url, key, args.limit)
    rows = list({row["id"]: row for row in rows}.values())
    # upsert 的 INSERT 分支会校验全部 NOT NULL 列，因此带回整行原值，只替换 forms_json
    payload = [
        {**r, "forms_json": json.dumps(build_forms(r["word"], r.get("pos") or ""), ensure_ascii=False)}
        for r in rows
    ]
    with_forms = sum(1 for p in payload if p["forms_json"] != "[]")
    print(f"词库总数 {len(rows)}，将生成词形变化 {with_forms} 条")
    for r, p in list(zip(rows, payload))[:8]:
        print(f"  {r['word']:14} ({r.get('pos') or '-':4}) -> {p['forms_json'][:160]}")

    if args.dry_run:
        print("dry-run：未写入云端")
        return
    for i in range(0, len(payload), 400):
        chunk = payload[i : i + 400]
        api(url, key, "/rest/v1/word_item?on_conflict=id", method="POST", body=chunk,
            prefer="resolution=merge-duplicates,return=minimal")
        print(f"已回填 {min(i + 400, len(payload))}/{len(payload)}", flush=True)
    print("完成")


if __name__ == "__main__":
    main()
