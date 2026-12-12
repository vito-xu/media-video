#!/usr/bin/env python3
"""对比两个 spider.jar 版本的差异（基于 jadx 反编译）

依赖:
  - jadx（PATH 中可用，或设置 JADX 环境变量）

用法:
  python3 tools/diff-jar.py                     # 对比最近两个历史版本
  python3 tools/diff-jar.py <旧md5> <新md5>     # 指定版本
  python3 tools/diff-jar.py --list              # 列出历史版本

输出:
  - 新增 / 删除的类
  - 新增 / 删除的网络域名
  - 关键字符串变化（pvideo 版本、配置模板等）
"""
import hashlib
import json
import os
import re
import subprocess
import sys
from pathlib import Path

HISTORY = Path.home() / ".cache" / "jar-history"
WORK = Path.home() / ".cache" / "jar-diff"
JADX = os.environ.get("JADX", "jadx")

URL_RE = re.compile(r"https?://[a-zA-Z0-9._-]+")


def list_versions():
    items = sorted(HISTORY.glob("*.jar"), key=lambda p: p.stat().st_mtime)
    print(f"历史版本（{len(items)} 个）：")
    for p in items:
        meta = HISTORY / f"{p.stem}.json"
        ts = ""
        if meta.exists():
            ts = json.loads(meta.read_text(encoding="utf-8")).get("saved_at", "")
        print(f"  {p.stem}  {p.stat().st_size:>9} bytes  {ts}")
    return items


def decompile(md5):
    src = WORK / md5
    if (src / "sources").exists():
        print(f"  复用已反编译目录: {src}")
        return src
    jar = HISTORY / f"{md5}.jar"
    if not jar.exists():
        sys.exit(f"找不到 {jar}，先跑 tools/sync-jar-md5.py 留存")
    src.mkdir(parents=True, exist_ok=True)
    print(f"  反编译 {md5} ...")
    subprocess.run(
        [JADX, "-d", str(src), "--no-res", "--show-bad-code", str(jar)],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    )
    return src


def scan(src):
    """扫描反编译目录：类名集合、域名集合、关键字符串"""
    classes, urls, strings = set(), set(), set()
    for p in src.rglob("*.java"):
        rel = p.relative_to(src / "sources").with_suffix("")
        classes.add(str(rel).replace(os.sep, "."))
        try:
            text = p.read_text(encoding="utf-8", errors="ignore")
        except Exception:
            continue
        urls.update(URL_RE.findall(text))
        for kw in ("pvideo", "version.txt", "danmu", "proxyMode"):
            for m in re.finditer(re.escape(kw) + r"[^\"']{0,40}", text):
                strings.add(m.group(0)[:60])
    return classes, urls, strings


def diff_set(name, old, new):
    added = sorted(new - old)
    removed = sorted(old - new)
    print(f"\n=== {name}: +{len(added)} / -{len(removed)} ===")
    for x in added[:30]:
        print(f"  + {x}")
    if len(added) > 30:
        print(f"  ... 还有 {len(added) - 30} 个新增")
    for x in removed[:30]:
        print(f"  - {x}")
    if len(removed) > 30:
        print(f"  ... 还有 {len(removed) - 30} 个删除")


def main():
    versions = list_versions() if "--list" in sys.argv else []
    if "--list" in sys.argv:
        return

    if len(sys.argv) == 3:
        old_md5, new_md5 = sys.argv[1], sys.argv[2]
    else:
        items = sorted(HISTORY.glob("*.jar"), key=lambda p: p.stat().st_mtime)
        if len(items) < 2:
            sys.exit("历史版本不足 2 个，无法对比。先多跑几次 sync-jar-md5.py")
        old_md5, new_md5 = items[-2].stem, items[-1].stem

    print(f"对比: {old_md5} → {new_md5}")
    old_src = decompile(old_md5)
    new_src = decompile(new_md5)
    oc, ou, ostr = scan(old_src)
    nc, nu, nstr = scan(new_src)

    diff_set("类", oc, nc)
    diff_set("域名", ou, nu)
    diff_set("关键字符串", ostr, nstr)


if __name__ == "__main__":
    main()
