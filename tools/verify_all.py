#!/usr/bin/env python3
"""
全量验证 live/cn.m3u 里的每一条线路，输出对照报告。

为什么单独写：同一个频道有两条线路（本机 ysp-live / 静态公开源），
两者的可用性完全独立，必须分开测、分开展示，才知道"当前到底能不能看"。

并发策略：
  静态源   并发 12（普通 CDN，随便测）
  本机 ysp  并发 3（央视频风控，并发高了互相挤，还会触发限流）

用法：
  python3 tools/verify_all.py                    # 全量验证，写 verify-report.md
  python3 tools/verify_all.py --only ysp         # 只测本机线路
  python3 tools/verify_all.py --only static
"""
import argparse
import os
import re
import sys
import time
from concurrent.futures import ThreadPoolExecutor

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from iptv_check import deep_probe  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
M3U = os.path.join(ROOT, "live", "cn.m3u")
REPORT = os.path.join(ROOT, "verify-report.md")

YSP_HINT = re.compile(r"://(?:127\.0\.0\.1|192\.168\.\d+\.\d+|localhost):8767/")


def load():
    """返回 [{'name','group','url','src'}]，同频道可能多条"""
    items = []
    txt = open(M3U, encoding="utf-8").read()
    for m, n, u in re.findall(r"#EXTINF:-1 ([^\n]*),([^\n]+)\n(https?://[^\s]+)", txt):
        g = (re.search(r'group-title="([^"]*)"', m) or [None, "?"])[1]
        items.append({
            "name": n.strip(),
            "group": g,
            "url": u.strip(),
            "src": "ysp" if YSP_HINT.search(u) else "static",
        })
    return items


def run(items, workers, label):
    print(f"· {label}：{len(items)} 条，并发 {workers}", flush=True)
    out, done, t0 = {}, 0, time.time()
    with ThreadPoolExecutor(max_workers=workers) as ex:
        futs = {ex.submit(deep_probe, it["url"]): it for it in items}
        for f in futs:
            it = futs[f]
            r = f.result()
            done += 1
            if done % 10 == 0 or done == len(items):
                print(f"   {done}/{len(items)}  {int(time.time()-t0)}s", flush=True)
            out[it["url"]] = r
    return out


def fmt(r):
    if not r or not r.get("ok"):
        why = (r or {}).get("why", "失败")
        return f"✗ {why}"
    return f"✓ {r['quality']} 余量{r['margin']}x"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--only", choices=["ysp", "static"], default="")
    ap.add_argument("--static-workers", type=int, default=12)
    ap.add_argument("--ysp-workers", type=int, default=3)
    args = ap.parse_args()

    items = load()
    print(f"· 读入 {len(items)} 条线路，{len({i['name'] for i in items})} 个频道")

    ysp = [i for i in items if i["src"] == "ysp"]
    sta = [i for i in items if i["src"] == "static"]

    res = {}
    if args.only != "static" and ysp:
        res.update(run(ysp, args.ysp_workers, "本机 ysp-live"))
    if args.only != "ysp" and sta:
        res.update(run(sta, args.static_workers, "静态公开源"))

    # 按频道聚合
    chans = {}
    for it in items:
        chans.setdefault(it["name"], {"group": it["group"], "ysp": None, "static": None})
        chans[it["name"]][it["src"]] = it["url"]

    rows = []
    stat = {"双通": 0, "仅ysp": 0, "仅静态": 0, "全挂": 0}
    for name, info in chans.items():
        ry = res.get(info["ysp"]) if info["ysp"] else None
        rs = res.get(info["static"]) if info["static"] else None
        oky = bool(ry and ry.get("ok"))
        oks = bool(rs and rs.get("ok"))
        if oky and oks:
            stat["双通"] += 1
        elif oky:
            stat["仅ysp"] += 1
        elif oks:
            stat["仅静态"] += 1
        else:
            stat["全挂"] += 1
        rows.append((info["group"], name, fmt(ry) if info["ysp"] else "—",
                     fmt(rs) if info["static"] else "—"))

    order = {"央视频道": 0, "卫视频道": 1, "广东频道": 2}
    rows.sort(key=lambda r: (order.get(r[0], 9), r[1]))

    lines = [
        "# IPTV 全量验证报告",
        "",
        f"生成时间：{time.strftime('%Y-%m-%d %H:%M:%S')}　线路总数 {len(items)}　频道 {len(chans)}",
        "",
        "## 汇总",
        "",
        "| 状态 | 频道数 |",
        "|---|---|",
        f"| 主备双通 | {stat['双通']} |",
        f"| 仅本机 ysp 可用 | {stat['仅ysp']} |",
        f"| 仅静态源可用 | {stat['仅静态']} |",
        f"| **全部不可用** | **{stat['全挂']}** |",
        "",
        "## 明细",
        "",
        "| 分组 | 频道 | 主线路（本机） | 备用（静态） |",
        "|---|---|---|---|",
    ]
    for g, n, a, b in rows:
        lines.append(f"| {g} | {n} | {a} | {b} |")

    open(REPORT, "w", encoding="utf-8").write("\n".join(lines) + "\n")

    print("\n" + "=" * 56)
    for k, v in stat.items():
        print(f"  {k}: {v} 频道")
    print("=" * 56)
    print(f"✓ 报告：{REPORT}")

    bad = [r for r in rows if "✗" in r[2] and "✗" in r[3]]
    if bad:
        print(f"\n⚠️ 完全不可用的 {len(bad)} 个频道：")
        print("   " + " / ".join(f"{r[1]}({r[0]})" for r in bad))


if __name__ == "__main__":
    main()
