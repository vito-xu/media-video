# 2.7.2 自编译说明（2026-11-18）

上游代码 `3c29f0eab`，产物为 `mobile-java-arm64_v8a`（androidx.media3 官方版替代私有 AAR）。

## 环境

| 组件 | 版本/路径 |
|---|---|
| JDK | 17（`~/jdks/jdk-17.0.20.1+1`） |
| Gradle | 8.9（`~/gradle/gradle-8.9`，与项目 wrapper 一致） |
| AGP | 8.7.3（源码自带） |
| SDK Platform | android-35（需补装） |
| build-tools | 35.0.0（需补装） |

```bash
sdkmanager "platforms;android-35" "build-tools;35.0.0"
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties
JAVA_HOME=~/jdks/jdk-17.0.20.1+1/Contents/Home \
  ~/gradle/gradle-8.9/bin/gradle assembleMobileJavaArm64_v8aDebug --no-daemon
# 产物: app/build/outputs/apk/mobileJavaArm64_v8a/debug/mobile-java-arm64_v8a.apk
```

## 上游缺失的私有 AAR 及替代

上游 `app/build.gradle` 用 `flatDir app/libs` 引用 20 个 `fongmi:*-release` AAR，仓库里 `app/libs` 是空的。

### 1. 仓库内自带源码 → 自行编译（11 个，成功）

`settings.gradle` 原本只 include `:app :catvod :chaquo :quickjs`，需要补上：

```gradle
include ':forcetech' ':thunder' ':jianpian' ':nanohttpd' ':tvbus' ':youtube' ':hook' ':zlive'
```

```bash
gradle :forcetech:assembleRelease ...（逐个）
# 产物 xxx/build/outputs/aar/xxx-release.aar → 复制到 app/libs/
```

### 2. DLNA 投屏（3 个）→ 上游开源仓库

源码：https://github.com/devin1014/DLNA-Cast（`dlna-core` / `dlna-dmc` / `dlna-dmr`，namespace 完全匹配 `com.android.cast.dlna.*`）

需要两处改动才能编：
- AGP `8.13.0` → `8.7.3`（配合本机 Gradle 8.9）
- `minSdk 24` → `21`（与主项目一致，否则 manifest 合并失败）

### 3. QuickJS JNI 层（`wrapper-android-release`）→ 自造

`quickjs` 模块引用 `com.whl.quickjs.android.QuickJSLoader`（只有 `init()` 一个调用点）。
自建最小 AAR：放入从官方 2.7.2 APK 提取的 `libquickjs-android-wrapper.so`，并重建：

```java
package com.whl.quickjs.android;
public final class QuickJSLoader {
    public static void init() { System.loadLibrary("quickjs-android-wrapper"); }
}
```

### 4. media3 系列（17 个）→ 官方 Maven 1.5.1

`lib-common/database/datasource/decoder/exoplayer/extractor/ui...` 全部替换：

```gradle
implementation 'androidx.media3:media3-exoplayer:1.5.1'
// ... 共 14 个（Maven 上有发布的）
```

**3 个 Maven 上没有**（需自编，官方不发布带 so 的包）：`decoder-ffmpeg`、`decoder-av1`、`decoder-iamf`。
app 代码只在**运行期反射**使用它们，编译期无引用 → 直接不引入。

## 为适配官方 media3 而修改的 app 代码（6 处）

FongMi 的 media3 是魔改版，以下私有 API 官方没有：

| 文件 | 原代码 | 改为 |
|---|---|---|
| `player/Players.java` | `exo.setRender(Setting.getRender())` | 删除 |
| `player/exo/ExoUtil.java` | `new DefaultLoadControl(buffer)` | `DefaultLoadControl.Builder().setBufferDurationsMs(...)` |
| `player/exo/ExoUtil.java` | `builder.setForceUseRtpTcp(...)` | 删除 |
| `player/exo/ExoUtil.java` | `builder.setAds(Sniffer.getRegex(uri))` | 删除 |
| `player/exo/ExoUtil.java` | `.setBottomPosition(x)` | `.setBottomPaddingFraction(x)` |
| `ui/dialog/SubtitleDialog.java` | `addPosition/subPosition/getPosition/addTextSize/subTextSize/getTextSize/setUserDefaultTextSize` | 改用 `Setting` 存值 + 官方 `setBottomPaddingFraction`/`setFractionalTextSize` |
| `player/exo/TrackNameProvider.java` | `MimeTypes.AUDIO_AV3A` / `VIDEO_ProRes` / `APPLICATION_OCTET` | 字符串字面量 `"audio/av3a"` / `"video/x-prores"` / `"application/octet-stream"` |

## 内置直播源（2026-11-21 改为混合方案）

`live/cn.m3u` 共 **69 台**，三组：

| 分组 | 台数 | 来源 | 依赖 |
|---|---|---|---|
| 央视频道 | 30 | 本机 ysp-live（央视频官方 CDN，10M 码率 + 7 天回看） | **需本机 8767 服务在线** |
| 卫视频道 | 34 | 同上 | 同上 |
| 广东频道 | 5 | 公开静态源（38.75.136.137 / gztv） | 无 |

生成方式：`python3 tools/merge_ysp.py`

- 自动探测本机局域网 IP，拉 `http://<IP>:8767/all.m3u`，再并入广东 5 台
- **流地址写死成 `http://<局域网IP>:8767/xxx.m3u8`**：换网络/换 IP 必须重跑脚本并重新打包
- ysp-live 未启动时脚本直接报错退出（不会生成半残的 m3u）

### ysp-live 启动方法（无需 Docker）
```bash
# 源码约 190KB，纯标准库
curl -o ysp-live.py https://ghproxy.net/raw.githubusercontent.com/evanzme/ysp-live/main/ysp-live.py
env -u HTTP_PROXY -u HTTPS_PROXY python3 ysp-live.py 8767 --data-dir ./data --no-engine
```
`--no-engine` 跳过 Node WASM 兜底引擎。注意不要用 `curl -C -` 续传，会把源码和 Cloudflare 页面混在一起。

### 实测结论（重要）
- CCTV-1 等能直接拿到**高码率设备协议直链**（`tlivecloud-playback-cdn.ysp.cctv.cn`），平板直连，画质明显好于公开源
- 未升级到高码率的台会走 `http://<IP>:8767/proxy.ts` **由本机转发**，本机到 `cctv.cn` 只有 25-143KB/s，会卡（表现为错误码 2004）
- 央视频有风控：切台过快返回「您的操作过于频繁，请稍后再试」，需停留 10s+ 等待升级
- 因此：本机中转的 1080p 流不可用，只有升到高码率直链才流畅；NAS/软路由（家宽直连 + 24h 在线）才是这套的正常运行环境

### 旧的纯静态方案（已被替换，保留说明）
`tools/iptv_check.py --groups 央视频道,卫视频道,广东频道` 可从公开源池现测 58 台，
四层筛选（探活 → 解析最高档 → 真实拉 2 个分片 → 吞吐≥0.3MB/s 且余量≥2.0），
不依赖本机服务，但画质只有 720p 级别。需要"不依赖电脑"时可切回。

## 产物与原版官方 APK 的差异

| 项 | 官方 2.7.2 APK | 本产物 |
|---|---|---|
| 签名 | CN=FongMi | **Android Debug**（需卸载官方版才能装） |
| 大小 | 36 MB | 27 MB |
| Python 运行时 | 内置 `libpython3.8.so`（python flavor） | **无**（java flavor） |
| FFmpeg / AV1 / IAMF 解码 | 内置 so | **无**（Maven 不发布，运行期缺失则回退） |
| 字幕位置/字号微调 | FongMi 魔改 API | 改为官方等价 API（行为基本一致） |
| 广告过滤（setAds） | 有 | **无** |
| 迅雷 / ForceTV / QuickJS | 内置 | 内置（so 齐全） |

结论：**H.264/AAC 的常规播放、JS 爬虫源、迅雷/组播能力都在**；缺 Python 源支持与部分特殊音频解码。
如需完整版，还需从 `FongMi/media` 编译该仓库 1.5.x 时期的 `decoder-ffmpeg/av1/iamf`（当前公开分支已到 3.11，版本不匹配）。

---

## 播放优化（2026-12-11）

针对「播放偶尔卡顿」做的三项改造，并顺手修复了 leanback（TV 版）原本编不过的问题。

### 1. 修复缓冲时间单位（卡顿主因）

- 现象：设置里「缓冲时间」滑块是 `1~10`（本意为**秒**），但 `ExoUtil.buildLoadControl()` 直接把它当**毫秒**传给 `setBufferDurationsMs(1, 5, 0, 0)`，实际缓冲只有 **1~10 毫秒**（ExoPlayer 官方默认是 50000ms），网络一抖动就 `BUFFERING`。
- 修复：
  - `ExoUtil.buildLoadControl(boolean live)`：`buf × 1000` 转毫秒；直播额外限制 ≤3 秒（低延迟），点播用用户设置值。
  - `Setting.getBuffer()`：默认值 `0`（会被夹成 1）改为 `5` 秒。

### 2. 开启「边播边缓存」

- 原实现 `MediaSourceFactory` 的 `setCacheWriteDataSinkFactory(null)` 表示**只读**，缓存永远不写盘（实测 `cache/exo` 仅 4KB）。
- 修复：
  - `CacheManager`：`NoOpCacheEvictor` → `LeastRecentlyUsedCacheEvictor(2GB)`，超限自动淘汰最久未用，避免占满存储。
  - `MediaSourceFactory(boolean cache)`：点播保留写 sink（边播边存），直播设 `null` 仅读（无限流不写爆盘）。
  - 直链常带时效 token（`?sign=...`），用 `setCustomCacheKey` 去掉 query 作为稳定缓存 key，避免每次 URL 不同导致永远命不中。
- 实测：点播播放后 `cache/exo` 从 0 持续增长到 17MB+，回看/拖动走本地缓存。

### 3. 预加载下一集

- `Players.preload(url, headers)`：后台用 `CacheDataSource` 读取目标地址前 **8MB** 写入缓存；仅 **WiFi + http(s) 直链**生效，避免移动流量偷跑。
- `VideoActivity`（mobile + leanback）：当前集开始播放后预热下一集；leanback 方向跟随 `isRevPlay`（倒序播放）。末集自动跳过。
- 局限：对 **mp4 直链** 换集提升明显；对 **m3u8** 主要缓存列表，分片仍现拉，收益有限但无害。

### 4. 修复 leanback 编译阻塞（DLNA）

leanback 版此前**无法编译**，`DLNARendererService.Companion.start(ctx, icon)` 调用了不存在的 API。该 AAR 实际提供的是 `startService(Context)`：

| 文件 | 原代码 | 改为 |
|---|---|---|
| `leanback/.../HomeActivity.java` | `DLNARendererService.Companion.start(this, R.drawable.ic_logo)` | `...startService(this)` |
| `leanback/.../receiver/BootReceiver.java` | `...start(App.get(), R.drawable.ic_logo)` | `...startService(App.get())` |

### 涉及文件清单

| 文件 | 改动 |
|---|---|
| `app/.../Setting.java` | `getBuffer()` 默认 5 秒 |
| `app/.../player/exo/ExoUtil.java` | 缓冲秒→毫秒；直播小缓冲；媒体源缓存开关 |
| `app/.../player/exo/CacheManager.java` | LRU 2GB 淘汰器 |
| `app/.../player/exo/MediaSourceFactory.java` | 点播写/直播只读；custom cache key |
| `app/.../player/Players.java` | `live()` 标记；`preload()` 预加载 |
| `mobile/.../VideoActivity.java` | 开播触发下一集预加载 |
| `leanback/.../VideoActivity.java` | 同上（跟随 `isRevPlay`） |
| `mobile|leanback/.../LiveActivity.java` | `Players.create(this).live()` |
| `leanback/.../HomeActivity.java`、`receiver/BootReceiver.java` | DLNA `startService` 修复 |

### 构建命令（两个 flavor 产物不同）

```bash
JAVA_HOME=~/jdks/jdk-17.0.20.1+1/Contents/Home \
  ~/gradle/gradle-8.9/bin/gradle assembleMobileJavaArm64_v8aDebug --no-daemon
# 手机版: app/build/outputs/apk/mobileJavaArm64_v8a/debug/mobile-java-arm64_v8a.apk

JAVA_HOME=~/jdks/jdk-17.0.20.1+1/Contents/Home \
  ~/gradle/gradle-8.9/bin/gradle assembleLeanbackJavaArm64_v8aDebug --no-daemon
# TV 版: app/build/outputs/apk/leanbackJavaArm64_v8a/debug/leanback-java-arm64_v8a.apk
```

> 两个 APK 包名相同（`com.fongmi.android.tv`），同一设备二选一：TV 盒子装 leanback，手机装 mobile。

---

## 离线下载（2026-12-11）

基于 media3 `DownloadManager` + `DownloadService` 实现完整离线下载（mp4 / HLS）。

### 能力
- 播放页**长按「信息」按钮**（仅手机端；TV 端不提供下载）→ 下载当前集
- **设置 →「下载管理」** 进入管理页：实时进度、全部暂停/继续、长按删除
- 通知栏进度（需开启 App 通知；通知被关闭时用设置入口）
- 下载内容写入与播放共用的 SimpleCache，下载后回详情页选集播放即可命中（离线可用）

### 关键实现与坑
- **共用缓存**：DownloadManager 与播放端共用 `CacheManager` 的同一个 `SimpleCache` 实例（双开会崩溃）
- **HLS 不能设 customCacheKey**：`DownloadRequest` 对 m3u8 传 customCacheKey 会抛 `IllegalArgumentException: customCacheKey must be null for type: 2`，仅 mp4 直链设置
- **headers 限制**：DownloadRequest 不支持 per-request headers，仅能用 DownloadManager upstream factory 的默认 UA；需特殊 Referer 的源可能 403
- **token 时效**：直链带短时效签名时，长视频下载可能中途失效
- 权限：`FOREGROUND_SERVICE_DATA_SYNC`、`POST_NOTIFICATIONS`；Service 声明 `foregroundServiceType="dataSync"`

### 新增 / 改动文件
| 文件 | 说明 |
|---|---|
| `player/download/DownloadUtil.java` | DownloadManager 单例、添加下载、列表 |
| `player/download/FongmiDownloadService.java` | 前台下载服务 + 通知 |
| `ui/activity/DownloadActivity.java` | 下载管理页（main 源集，双端通用） |
| `ui/adapter/DownloadAdapter.java` | 下载列表适配器 |
| `res/layout/activity_download.xml`、`item_download.xml` | 管理页布局 |
| `mobile/.../fragment/SettingFragment.java` + `fragment_setting.xml` | 设置页「下载管理」入口 |
| `mobile/.../VideoActivity.java` | 长按下载入口（仅手机） |
| `AndroidManifest.xml` | 下载服务、Activity、权限 |

---

## 32 位 ARM 共存版（2026-12-31）

为客厅 Redmi 电视（MiTV-MFTP0 / alita，Android 9 / API 28，仅 armeabi-v7a）新增独立共存变体，可与旧版 `com.fongmi.android.tv`（2.7.2 / versionCode 272）同时安装：

- flavor：`armeabi_v7a_coexist`（新增于 `abi` dimension，不改动现有 `arm64_v8a` / `armeabi_v7a` 变体与输出名）
- 包名：`com.fongmi.android.tv.coexist`（`applicationIdSuffix ".coexist"`）
- 显示名：`Fongmi TV 新版`（flavor 资源覆盖 `app_name`，默认 / zh-CN / zh-TW 均生效）
- 模式：mobile + java + 仅 `armeabi-v7a`
- 共存关键：`com.fongmi.quickjs.Provider` 原硬编码 authority `com.fongmi.quickjs.provider` 会与旧版同名冲突导致无法安装；改为 `manifestPlaceholders.quickjsProviderAuthority`，默认值保持旧版不变，共存 flavor 覆盖为 `com.fongmi.android.tv.coexist.quickjs.provider`
- QuickJS 32 位原生库：现有 `app/libs/wrapper-android-release.aar` 只含 arm64-v8a；共存 flavor 单独提供 `app/src/armeabi_v7a_coexist/jniLibs/armeabi-v7a/libquickjs-android-wrapper.so`（取自 Maven Central `wang.harlon.quickjs:wrapper-android:2.1.0`，sha256 `0264e50e1d94e63532527f8cc283bc0a27d9bcef86c1fd76b60772633ccc24eb`），原 arm64 构建不受影响

```bash
JAVA_HOME=~/jdks/jdk-17.0.20.1+1/Contents/Home \
  ~/gradle/gradle-8.9/bin/gradle clean assembleMobileJavaArmeabi_v7a_coexistRelease --no-daemon
# 产物: app/build/outputs/apk/mobileJavaArmeabi_v7a_coexist/release/mobile-java-armeabi_v7a_coexist.apk
```

说明：本版本仅完成静态校验与 GitHub Release 发布，未连接电视或模拟器做安装/启动验证。

## 共存版遥控器快进修复（2.7.2-r7-coexist2 / versionCode 277）

- 问题：mobile 形态的 `VideoActivity` 没有 `dispatchKeyEvent`/`onKey*`，mobile `CustomKeyDownVod` 仅处理触摸手势；`PlayerView` 设置 `use_controller=false`（`res/values/styles.xml`），media3 控制器为空，D-pad/媒体键无法到达 seek；同时 `SessionCallback` 未实现 `onFastForward`/`onRewind`，媒体键经 MediaSession 分发时也是空操作。
- 修复：
  - 新增 `utils/RemoteKey.java`（纯键值映射 + 长按累计器），`VideoActivity.dispatchKeyEvent` 在播放器全屏且控制条隐藏时处理 D-pad 左/右、确认键，媒体键（快进/快退/播放暂停/上一首/下一首）只要播放有效优先处理。
  - 快进/快退键：`DPAD_RIGHT`/`MEDIA_FAST_FORWARD`/`MEDIA_SKIP_FORWARD` 与 `DPAD_LEFT`/`MEDIA_REWIND`/`MEDIA_SKIP_BACKWARD`，每次按下（含长按 repeat）累计 ±10s，抬起后 250ms 提交 seek。
  - 确认/播放键：`DPAD_CENTER`/`ENTER`/`SPACE`/`NUMPAD_ENTER`/`MEDIA_PLAY_PAUSE`/`MEDIA_PLAY`/`MEDIA_PAUSE`/`HEADSETHOOK`；媒体上一首/下一首映射到 `checkPrev()/checkNext()`。
  - `SessionCallback` 补 `onFastForward/onRewind`（±10s），`Players.setPlaybackState` 增加 `ACTION_FAST_FORWARD | ACTION_REWIND`。
- 版本：仅在 `armeabi_v7a_coexist` flavor 覆盖 `versionCode 277` / `versionName "2.7.2-r7-coexist2"`，其余 flavor 保持 276 / `2.7.2-r7` 不变。
- 验证：`testMobileJavaArmeabi_v7a_coexistDebugUnitTest`（RemoteKey 键值/累计单测）；本地 API 28（x86 debug）模拟器用 `input keyevent` 验证 DPAD_RIGHT +10s、DPAD_LEFT −10s、MEDIA_FAST_FORWARD +10s、MEDIA_REWIND −10s、DPAD_CENTER 暂停/播放、`--longpress 22` 累计 +20s；后台 MediaSession 路径也验证了 +10s（到达片尾被钳制到 180s）。

## 共存版全屏最大化与遥控焦点高亮修复（2.7.2-r7-coexist3 / versionCode 278）

### 问题 1：详情页无法最大化

- **真实根因**：mobile `VideoActivity` 的 `app:id/video` 只有触摸手势监听（`setOnTouchListener`），**没有 `OnClickListener`**（leanback 版有 `mBinding.video.setOnClickListener(view -> onVideo())`）。遥控器焦点在 `app:id/video` 上按 `DPAD_CENTER` 时，View 走 `performClick()` 但无点击回调，全屏/最大化不触发；退出全屏后 `exitFullscreen()` 也未把焦点交还视频容器。
- **修复**：
  - `VideoActivity.initEvent()` 给 `mBinding.video` 补 `setOnClickListener(view -> onVideo())`；`onVideo()` 在详情态调用 `enterFullscreen()`（与触摸双击一致），全屏控制条可见时收起控制条。
  - `RemoteKey.shouldHandleCenter(fullscreenHidden, hasClickableFocus)`：非「全屏且控制条隐藏」时，焦点在可点击控件（`app:id/video`/控制条/选集等）上必须把确认键交还 View 自身点击；仅无点击焦点时才作为播放/暂停；全屏隐藏控制条时保持 coexist2 验收的播放/暂停行为。
  - `enterFullscreen()` 隐藏视频焦点框并 `requestFocus()` 视频容器；`exitFullscreen()` 恢复焦点框并把焦点还给 `app:id/video`；`setDetail()` 在非全屏且无焦点时默认聚焦视频容器。
  - `VideoActivity` 全屏隐藏控制条时新增：上/下/菜单键（`RemoteKey.isControlReveal`）唤出控制条并聚焦播放键；`Back` 收起控制条并把焦点还给视频容器。
  - `CollectActivity`：搜索框聚焦时按 `DPAD_DOWN` 把焦点交给历史/热门词/搜索结果（原 EditText 吃掉方向键，遥控器无法离开输入框）。

### 问题 2：遥控焦点不可见/不明显

- **真实根因**：mobile 布局面向触摸，绝大多数 clickable 控件没有 `state_focused` 背景/selector，`RecyclerView` 项虽可聚焦但无焦点视觉；底部导航只能触摸，无法用遥控器到达。
- **修复**：
  - 新增共用 `utils/FocusUtil.java`：在 mobile `BaseActivity`/`BaseFragment`/`BaseDialog`/各 `AlertDialog` 挂载后统一为可聚焦/可点击控件叠加焦点前景 StateListDrawable（**4dp 白色外框 + 2.5dp 琥珀内框 + 半透明琥珀底色**；已有前景的控件用 LayerDrawable 包一层保留原 ripple/selector，例如 MaterialButton）；小控件/卡片/图标额外通过 `StateListAnimator` 聚焦放大 1.06 倍并抬升 8dp 阴影；整行 `match_parent`/带 weight 控件只加粗描边不缩放。点击时通过 `child.post()` 补扫，覆盖 RecyclerView 异步 item。
  - `shape_item`、`shape_accent` 改为 selector，加入 focused 高亮态（padding 与默认态一致，避免文字跳动）；`selector_vod_foreground`/`selector_vod_oval_foreground` 增加 focused 态；`adapter_vod`、`item_download` 前景改用带 focused 的 `selector_vod_foreground`。
  - `AutoComplete`/AlertDialog 列表：`FocusUtil.install(Dialog)` 把 `AlertDialog` 的 `ListView` 改为逐行可聚焦（`CheckedTextView` 行可聚焦并转发 `performItemClick`），初始聚焦已选项，支持上下逐项移动与焦点框显示；按钮也叠加焦点框。
  - `MainActivity`：补齐底部导航遥控可达性——内容区最上方（顶栏/分类条）继续按上或按菜单键聚焦底部导航当前项；底部导航内按上回到内容焦点；左右切换导航项、确认键切页；`onNavigationItemSelected` 后按上可进入新页面内容。
  - `MainActivity` 修复首页横向分类条四向导航：焦点在分类条（RecyclerView 本身或某个分类项）时，按向下直接聚焦内容网格首项，按向上聚焦顶部搜索栏，解决分类条横向 RecyclerView 吃掉上下键、遥控器无法下到海报区的卡死问题。
  - `VideoActivity` 详情态视频容器焦点由 `FocusUtil.setRingEnabled` 管理，全屏隐藏，退出全屏恢复。

### 版本与构建

- 仅 `armeabi_v7a_coexist` flavor 升到 `versionCode 278` / `versionName "2.7.2-r7-coexist3"`，其余 flavor（含 arm64 手机版）保持 276 / `2.7.2-r7`；包名、显示名、QuickJS authority、仅 `armeabi-v7a` 均保持不变。
- 新增单测：`RemoteKeyTest`（确认键归属/媒体键/控制条唤出键）、`FocusUtilTest`（焦点装饰与缩放策略）。
- 验证：本地 API 28 模拟器（1920x1080 / 320dpi，`tvbox28_tv1080` 副本 AVD）与 clean release 构建；证据目录 `verify-coexist3/`（含截图与日志）。模拟器非真实 Redmi 电视，真机仍需源站/主人确认（见该目录 README）。

## 共存版焦点样式收敛（2.7.2-r7-coexist4 / versionCode 279）

- 反馈：coexist3 的焦点高亮「有点夸张」——4dp 白色外框 + 2.5dp 琥珀内框 + 33% 琥珀底色 + 1.06x 放大 + 8dp 抬升，且琥珀色与本 App 原有的「已选中/激活」黄色文字语义冲突。
- 调研结论（Android TV Focus system 指南 / Compose for TV Material3 / 本仓库 leanback）：
  - Android TV 官方建议按场景混合使用 Scale（默认 1.025 / 1.05 / 1.1）、Border、Glow（2–32dp）、Color，不应无差别叠加；
  - 本仓库 leanback 资源为 1.5dp 白色细描边（`shape_vod_focused`/`shape_video_focused`），列表项/芯片聚焦为 `black_40` 背景 + 1.5dp 白边，无缩放、无彩色填充；
  - Compose TV 常用 2dp 白色聚焦框 + 轻微缩放/抬升，焦点（focused）与选中（selected/activated）用不同视觉表达。
- 调整：
  - `FocusUtil`：去掉琥珀底色/琥珀内框；改为 2dp 白色细框 + 1.5dp 外侧暗色细边（浅色弹窗同样可见）；缩放从 1.06x 降到 1.04x，抬升从 8dp 降到 4dp；不覆盖各页面原有 activated/selected 黄色选中样式；
  - `shape_vod_focus` / `shape_vod_oval_focus` / `shape_item_focused` / `shape_accent_focused` 同步改为白 2dp + 暗边 1.5dp 细描边（无琥珀填充）；`shape_item` 聚焦保持原 padding 与 `black_40`，避免文字跳动；
  - 行为不变：仅 `armeabi_v7a_coexist` 版本继续递增到 `versionCode 279` / `versionName "2.7.2-r7-coexist4"`，其余 flavor 保持 276 / `2.7.2-r7`；仍沿用 coexist 包名、显示名、authority 与仅 armeabi-v7a。
- 验证：本地 API28 1920x1080/320dpi 模拟器对比截图（首页海报/分类芯片/设置行/浅色弹窗行/详情视频容器/选集/控制条）与单测；细节见 `verify-coexist4/`。

## 共存版 1080p 列表滚动/详情页显示修复（2.7.2-r7-coexist5 / versionCode 280）

- 反馈：Redmi TV（Android 9 / API28，1920x1080 / 320dpi，纯 armeabi-v7a）安装 coexist3（versionCode 278）后，进入资源列表「显示内容不多、往下按几下无法继续、显示不完整」；另补充详情页 1080p 横屏视频 440px 下方内容重叠、选集被截断、简介截断且焦点卡在简介。
- 根因（代码/实测）：
  1. `fragment_vod.xml` 原 CoordinatorLayout 中 `pager` 实测高度 810px、顶部偏移 214px，在 920px 内容区内底部延伸到 1024px，超出 56dp 底栏上沿 104px；`RecyclerView` 实际高度 730/834px 而可见区域被父容器裁到 968px，导致末排被底栏遮挡且滚动范围少算。
  2. `CustomScroller.onScrolled` 仅在 `SCROLL_STATE_IDLE` 以外且 `!canScrollVertically(1)` 时翻页；遥控焦点移动/`requestChildFocus` 属于程序化滚动（state 常为 IDLE），`checkMore()` 首屏又能滚动即返回，导致分类/资源列表永远只加载第 1 页（20 条）；同时 `MainActivity` 未拦截列表末排 DOWN，最后一项后焦点直接落到底部导航 `vod` 且无法继续。
  3. 电视横屏 1080p 下 `Product.getColumn` 仅 5 列（~345x477px 海报卡），706px 网格高度只能完整显示 1 排+半排；详情页 `activity_video.xml` 内层 LinearLayout 使用 `match_parent`，横屏 592px 视口下简介/选集区超出且 NestedScrollView 不可滚；`content`/`actor` 默认 2 行/1 行截断；`exitFullscreen` 在大屏横屏仍请求竖屏（真机忽略后形成横向详情布局）。
- 修复：
  - 列表：`fragment_vod.xml` 改为固定顶部栏 + 内层 CoordinatorLayout 精确占用剩余高度（`0dp/weight=1`），底栏不再遮挡；TV 大横屏（`UiPolicy.isLargeLandscape`，>=900x480dp）列数基准 7→10（默认 Large 为 8 列），1080p 首屏 2 整排+第 3 排，20 条可完整滚动；`FocusUtil.ensureVisible()` 监听全局焦点，对每个焦点控件的 RecyclerView/NestedScrollView/ScrollView 祖先按完整 bounds+16dp 安全边距校正滚动（跳过滚动容器自身焦点与焦点框）。
  - 翻页：`CustomScroller` 去掉 `SCROLL_STATE_IDLE` 门槛，`onScrolled` 任意向下滚动都按提前 2 排阈值预取；`attach()`/`requestLoadMore()` 支持 `MainActivity` 在列表末排按 DOWN 主动触发；`checkMore()` 在数据到达及下一帧按真实可见位置自动补齐；`onScrolled` 回调改为返回 boolean，避免扫描/All 搜索等场景 loading 卡死。搜索页 `CollectActivity` 同样接入。
  - 焦点：`MainActivity` 记录内容区焦点、底栏 UP 恢复焦点到内容；内容列表末排 DOWN 消费并预取下一页，不再跳到底栏或悬浮按钮；列表焦点保持在条目完整可见区域。
  - 详情页：`activity_video.xml` 内容容器改 `wrap_content`、底部 padding 8dp→64dp；`VideoActivity` 在电视大横屏默认展开简介/演员（maxLines=MAX）；`exitFullscreen` 大屏横屏保持横屏（手机仍回竖屏），退出全屏仍恢复 `app:id/video` 焦点；`NestedScrollView` 由 `FocusUtil.ensureVisible` 逐项滚动，概览/线路/选集/简介/More 全部可达且完整显示。
  - 保留 coexist2/3/4 已验收：RemoteKey 快进/快退/媒体键、详情 video 聚焦按 OK 最大化、退出恢复焦点、细描边焦点样式均未改动；仅 `armeabi_v7a_coexist` 升至 versionCode 280 / 2.7.2-r7-coexist5，其余 flavor 保持 276 / 2.7.2-r7。
- 回归与验证：`FocusUtilTest` / `RemoteKeyTest` / 新增 `CustomScrollerTest` / `UiPolicyTest` 共 13 项通过；clean `assembleMobileJavaArmeabi_v7a_coexistRelease` + 旧 `assembleMobileJavaArm64_v8aRelease` 成功；API28 1920x1080/320dpi 模拟器 release APK 证据与真机边界见 `verify-coexist5/README.md`。
