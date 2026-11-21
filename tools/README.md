# 频道质量检测工具

两套工具，分工不同。

## 1. `iptv_check.py` — 批量深测（主力）

```bash
python3 tools/iptv_check.py --groups 央视频道,卫视频道,广东频道
python3 tools/iptv_check.py --fast            # 只探活，不拉分片
python3 tools/iptv_check.py --no-fetch        # 用缓存源池，只重测
python3 tools/iptv_check.py --deep 6 --workers 40 --deep-workers 12
```

**四层筛选**

| 层 | 做什么 | 判据 |
|---|---|---|
| L1 探活 | 取 m3u8 前 8KB | 含 `#EXTM3U` |
| L2 解析 | master 取**最高档**（最坏情况）；单码率直接用分片表 | 拿到真实分片 URL |
| L3 拉流 | 真实下载前 2 个分片（单片限 1.5MB / 4s） | 记录字节与耗时 |
| L4 判定 | 吞吐 ≥0.3MB/s 且 缓冲余量（吞吐÷码率）≥2.0 | 两个分片都要成功 |

**输出字段**（`live/cn.bak.txt`）

```
频道名  分组  源画质  分辨率  吞吐  余量  延迟  URL
CCTV-1  央视频道  源720p  0p  0.35MB/s  余量2.3x  826ms  http://...
```

- **源画质**：由内容码率判断（480p≥1.2Mbps / 720p≥2.5 / 1080p≥6 / 4K≥15），反映画面本身
- **余量**：吞吐÷码率，≥2 表示还留一倍缓冲；这是「会不会卡」的核心指标
- 两者独立：余量高但画质低 = 线路快、源本身糊

**已知坑（改代码前必读）**

1. 302 重定向后必须用**最终 URL** 解析相对分片路径，否则分片全 404
2. 请求不能走环境变量代理（`build_opener(ProxyHandler({}))`），否则吞吐失真
3. 深测并发 ≤12，过高会互相抢带宽造成误杀
4. 单次快照有波动，重要场景跑两轮取交集

## 2. `quality.py` — 单条精测（辅助）

包装 `tools/vendor/iptv_toolkit`（MIT，36KB，零依赖），用于交叉验证。

```bash
python3 tools/quality.py speed <m3u8-url>        # 实测吞吐 + 判到哪一档
python3 tools/quality.py check <m3u> -n 30 -w 10 # 批量初筛
python3 tools/quality.py info <m3u>              # 频道/分组/重复统计
python3 tools/quality.py groups <m3u>
```

`speed` 输出示例：

```
Downloaded  : 1.8 MB in 21.1s (1 HLS segments)
Throughput  : 0.7 Mbps
  [no ] SD (480p)        needs ~3 Mbps (+50% margin = 4.5)
  [no ] HD (720p)        needs ~5 Mbps (+50% margin = 7.5)
  [no ] Full HD (1080p)  needs ~10 Mbps (+50% margin = 15)
  [no ] 4K (2160p)       needs ~25 Mbps (+50% margin = 37.5)
```

**注意**：`check` 只校验列表能否应答，不拉分片 —— 假死源（列表有、分片 404）会漏。
关键频道请用 `speed` 复验，批量请用 `iptv_check.py`。

## 行业参考值

来源：GY/T《IPTV 音视频技术质量要求和测量方法》、YD/T 3777-2020

| 指标 | 合格线 |
|---|---|
| 首帧时延 | 1080p ≤0.8s，4K ≤1.2s |
| 频道切换 | ≤2s |
| 卡顿率 | 直播 ≤1.2%（≥200ms 连续无帧算一次） |
| 码率 | 1080p 4-8Mbps；4K ≥36Mbps（AVS2） |
| 码率波动 | ≤15% |
| 丢包率 | 理想 0%，>1.5% 必卡 |
| I 帧间隔 | ≤2s |

检测时段很重要：**20:00-22:00 复测**，凌晨能跑的源晚上可能全挂。
