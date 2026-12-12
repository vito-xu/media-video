#!/usr/bin/env python3
"""同步远程 spider.jar 的 md5 到 config.json

用途：飞宇/奴娜依赖上游维护的 spider.jar（qist.wyfc.qzz.io）。
上游更新 jar 后，config.json 里写死的 ;md5; 校验值会失效，
FongMi/JarLoader 会拒绝加载 → 两个站点报错。

本脚本下载最新 jar、计算 md5、回写 config.json 中所有引用，
保持始终使用上游最新版本。

用法:
  python3 tools/sync-jar-md5.py          # 只同步
  python3 tools/sync-jar-md5.py --check  # 只检查是否需要更新（不写入）
"""
import hashlib
import json
import re
import sys
import urllib.request

CONFIG = "config.json"
JAR_URL = "https://qist.wyfc.qzz.io/jar/spider.jar"


def fetch_md5(url, timeout=120):
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        data = r.read()
    return hashlib.md5(data).hexdigest(), len(data)


def main():
    check_only = "--check" in sys.argv
    new_md5, size = fetch_md5(JAR_URL)
    print(f"上游 jar: {size} bytes, md5={new_md5}")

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
    # 校验 JSON 合法再落盘
    data = json.loads(raw)
    with open(CONFIG, "w", encoding="utf-8") as f:
        json.dump(data, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"已更新 {CONFIG}，共替换 {len(old)} 处 → {new_md5}")
    print("下一步: tools/publish-config.sh")
    return 0


if __name__ == "__main__":
    sys.exit(main())
