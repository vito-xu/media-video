#!/usr/bin/env python3
"""同步远程 spider.jar 的 md5 到 config.json，并留存历史版本

用途：飞宇/奴娜依赖上游维护的 spider.jar（qist.wyfc.qzz.io）。
上游更新 jar 后，config.json 里写死的 ;md5; 校验值会失效，
FongMi/JarLoader 会拒绝加载 → 两个站点报错。

同时把每个版本的 jar 按 md5 存入 ~/.cache/jar-history/，
供 tools/diff-jar.py 做版本对比（新增类、URL 变化等）。

用法:
  python3 tools/sync-jar-md5.py          # 同步 + 留存
  python3 tools/sync-jar-md5.py --check  # 只检查是否需要更新
  python3 tools/sync-jar-md5.py --list   # 列出已留存的历史版本
"""
import datetime
import hashlib
import json
import re
import shutil
import sys
import urllib.request
from pathlib import Path

CONFIG = "config.json"
JAR_URL = "https://qist.wyfc.qzz.io/jar/spider.jar"
HISTORY = Path.home() / ".cache" / "jar-history"


def fetch(url, timeout=120):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


def save_history(data, md5):
    """按 md5 存档，已存在则跳过。返回是否新存档。"""
    HISTORY.mkdir(parents=True, exist_ok=True)
    jar = HISTORY / f"{md5}.jar"
    if jar.exists():
        return False
    jar.write_bytes(data)
    meta = {
        "md5": md5,
        "size": len(data),
        "source": JAR_URL,
        "saved_at": datetime.datetime.now().isoformat(timespec="seconds"),
    }
    (HISTORY / f"{md5}.json").write_text(
        json.dumps(meta, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    return True


def list_history():
    if not HISTORY.exists():
        print("暂无历史版本")
        return
    items = sorted(HISTORY.glob("*.json"), key=lambda p: p.stat().st_mtime)
    print(f"历史版本（{len(items)} 个）：")
    for p in items:
        m = json.loads(p.read_text(encoding="utf-8"))
        print(f"  {m['md5']}  {m['size']:>9} bytes  {m['saved_at']}")


def main():
    if "--list" in sys.argv:
        list_history()
        return 0

    check_only = "--check" in sys.argv
    data = fetch(JAR_URL)
    new_md5 = hashlib.md5(data).hexdigest()
    print(f"上游 jar: {len(data)} bytes, md5={new_md5}")

    is_new = save_history(data, new_md5)
    print(f"历史留存: {'已存档新版本' if is_new else '该版本已存在'}")

    with open(CONFIG, encoding="utf-8") as f:
        raw = f.read()
    old = sorted(set(re.findall(r"spider\.jar;md5;([0-9a-f]{32})", raw)))

    if old == [new_md5]:
        print("配置已是最新，无需更新")
        return 0
    print(f"配置当前 md5: {old or '无'}")

    if check_only:
        print("需要更新（--check 模式不写入）")
        return 0

    for m in old:
        raw = raw.replace(m, new_md5)
    data_json = json.loads(raw)
    with open(CONFIG, "w", encoding="utf-8") as f:
        json.dump(data_json, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"已更新 {CONFIG}，共替换 {len(old)} 处 → {new_md5}")
    print("下一步: tools/publish-config.sh")
    return 0


if __name__ == "__main__":
    sys.exit(main())
