#!/usr/bin/env python3
"""
IPTV 频道质量检测（包装 tools/vendor/iptv_toolkit，MIT 许可）

用法：
  python3 tools/quality.py speed <m3u8-url>            单流深测：实测吞吐 + 判到哪一档
  python3 tools/quality.py check <m3u 文件> [选项]      批量初筛：并发看哪些能应答
  python3 tools/quality.py info <m3u 文件>              播放列表统计（频道/分组/重复）
  python3 tools/quality.py groups <m3u 文件>            分组清单

check 常用选项：
  -n 30                     只测前 30 条
  -w 10                     并发数（别超过 12，并发高会互相抢带宽造成误判）
  -t 8                      单条超时秒数
  --save-working work.m3u   把可用的导出成新播放列表
  -f json                   machine-readable 输出

分工说明（重要）：
  check  = 只校验列表能否应答 → 便宜、快，但「假死源」会漏（列表有、分片 404）
  speed  = 真实下载 10 秒分片算吞吐 → 准，但一条一条来，适合复验关键频道
  批量深测请用 tools/iptv_check.py（它会对每个候选真实拉 2 个分片）

判定档位参考行业通行的带宽需求，并留 50% 余量：
  480p 3Mbps / 720p 5Mbps / 1080p 10Mbps / 4K 25Mbps
"""
import os
import sys

# 必须最先清掉代理：urllib 会读环境变量，走代理会让吞吐完全失真
for _k in list(os.environ):
    if "proxy" in _k.lower():
        os.environ.pop(_k, None)

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "vendor"))

from iptv_toolkit.cli import main  # noqa: E402

if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]) or 0)
