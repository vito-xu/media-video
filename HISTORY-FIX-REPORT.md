# 观看历史修复报告（P0-A / P0-B / P1-D）

- 项目：`media-video`（GitHub `vito-xu/media-video`）
- worktree：`/Users/xuyafeng/orca/workspaces/media-video/history-fix`
- 分支：`vito-xu/history-fix`
- 基线：`origin/main` = `b70d215`（含 r3 APK 提交）
- 日期：2026-12-13
- 性质：代码修复 + 主机侧验证。**未使用 Xiaomi Pad 真机，未修改主 checkout / 排查 worktree / 其它活跃 worktree；未改 `js/`、`config.json`、`live/`、`tools/`、`media-video-config`。**

## 结论摘要

| 项 | 结果 | 验证程度 |
|---|---|---|
| P0-A 14 天过滤导致空白 | 已移除时间过滤，改为 `createTime DESC` 全量；23 天前记录可列出 | 主机侧 SQL 演练通过；双端编译通过；未真机看 UI |
| P0-B 换配置丢历史 | 采用「轻量方案」：列表按全量 cid 读取，点击时用记录自带 `historyKey`（含原 cid）解析；删除按主键 key；站点失效有 Toast | 主机侧 SQL 演练通过；代码路径完整；未真机验证换配置 |
| P1-D 续播静默失败 | 线路/集名失配时回退首线路/首集，并先按 `episodeUrl` 匹配；任何失败都有 Toast，不再静默 `return` | 代码级 + 编译通过；未构造真机失配场景 |
| 升级条目不减少 | 无 schema/VERSION 变更，`identityHash` 不变；v32→v33 迁移 SQL 演练后 34 条不变 | 主机侧演练通过；未用真实旧版 APK/真机升级验证 |
| destructive migration | 未新增；现有 `fallbackToDestructiveMigration()` 保留，理由见 §三 | 已核对 generated `AppDatabase_Impl` |

---

## 一、提交与文件清单

### 1.1 提交

| SHA | 摘要 |
|---|---|
| `229d620` | `fix(history): 取消 14 天过滤并按全量读取历史` —— 数据层与列表读取/删除/清空；同步协议保持按配置。 |
| `ff97d72` | `fix(history): 历史续播按自身 key 解析并在失效时提示` —— 手机/电视播放页、线路适配器、入口传参、中英文提示串。 |
| `1f5513e` | `fix(history): 播放页内切换影片时清理上一条历史 key` —— 避免页内换片后续播错记录。 |
| `65400e0` | `fix(history): base URL 匹配仅在唯一集时生效` —— base 重复时返回 null，走首集+提示。 |
| `5251692` | `fix(history): 播放页 C8/C9 改用视图级提示并修正 fallback 判定` —— 详见 §九。 |
| `0acacba` | `docs: 添加观看历史修复报告（方案、迁移与自验证据）`（不含代码逻辑）。 |
| `e8043a6` / `ff42331` / `66d35a9` | 仅报告维护：PR 链接、最终 APK 校验值、残余风险补充。 |

> PR 的完整提交列表以 <https://github.com/vito-xu/media-video/pull/4/commits> 为准；上述 docs 提交之后的报告微调同样只改本文档。

已推送 `origin/vito-xu/history-fix` 并开 PR 到 `main`：<https://github.com/vito-xu/media-video/pull/4>（**未合并**，当前状态 `MERGEABLE / CLEAN`）。

### 1.2 改动文件清单

**共用数据层（main）**

- `app/src/main/java/com/fongmi/android/tv/bean/History.java`
  - `get()` 全量读取（不按 cid / 时间过滤）；`get(cid)` 改为该配置全量（原为 14 天）。
  - `find(key)` 按全局唯一 key 查询；单条 `delete()` 改为按主键 key 删除。
  - 新增 `deleteAll()`、`hasSite()`；`getSiteName()` 增加空站点保护。
  - 去重 `find()` 改用记录自己的 cid，避免跨配置误删。
- `app/src/main/java/com/fongmi/android/tv/db/dao/HistoryDao.java`
  - `findAll()` 加 `ORDER BY createTime DESC`；删除 `find(cid, createTime)`。
  - 新增 `findAllByCid(cid)`、`find(key)`、`deleteByKey(key)`。

**手机端（mobile）**

- `ui/activity/HistoryActivity.java`：点击历史改为传完整 `History`（含 historyKey）。
- `ui/activity/VideoActivity.java`
  - 新增 `start(Activity, History)`；新增 `historyKey` extra 与 `isFromHistory()`。
  - `checkHistory()` 优先按 `historyKey` 找记录（旧 cid 也能续播），找不到再按当前配置 key。
  - 历史来源站点失效时在详情请求前 Toast 提示。
  - `seamless()` 增加 URL 匹配 + 首集回退 + 提示；`checkFlag()` 检测线路名失效并提示。
- `ui/adapter/FlagAdapter.java`：`setActivated()` 返回真正生效的线路；线路名失效时显式激活首线路；新增 `contains()`。
- `ui/adapter/HistoryAdapter.java`：清空改为 `History.deleteAll()`。
- `ui/dialog/SyncDialog.java`：同步仍只发送当前配置历史（保持原协议语义，避免把修复扩大成跨配置同步）。

**电视端（leanback）**

- `ui/activity/HomeActivity.java`：历史点击传完整 `History`；清空改为 `History.deleteAll()`。
- `ui/activity/VideoActivity.java`：
  - 新增 `start(Activity, History)` 与 `historyKey` 解析。
  - `checkHistory()` 优先按 `historyKey` 查找。
  - `setFlagActivated()` 在线路名失效时回退首线路并复用真实剧集列表。
  - `seamless()` 增加 URL 匹配 + 首集回退 + 提示；`checkFlag()` 补线路失效提示。

**资源**

- `app/src/main/res/values/strings.xml`、`values-zh-rCN/strings.xml`、`values-zh-rTW/strings.xml`
  - `history_site_missing`、`history_flag_fallback`、`history_episode_fallback`。

**未改动**：`AppDatabase.java`、`Migrations.java`、Room schema 导出文件（`app/schemas/**`）、`Keep`/`Track` 主键模型。

---

## 二、方案说明

### 2.1 P0-A：取消 14 天过滤

- `History.get()` → `HistoryDao.findAll()`：`SELECT * FROM History ORDER BY createTime DESC`。
- 不再出现 `createTime >= now-14d`；没有新增任何按时间/条数的自动清理。
- 手动删除、单条删除、清空入口全部保留。

### 2.2 P0-B：选择「轻量方案」及理由

**选择**：查询不加 cid 条件（全量展示）；点击时把完整 `historyKey` 带入播放页，用记录自己的 key / cid 解析；删除按主键 key。

**理由**：

1. 硬约束优先：`History.key` 是主键且尾段内嵌 cid。若「去 cid」重写 key，需要 v33→v34 迁移并处理「同 siteKey+vodId、不同 cid」的键冲突；冲突合并会改变历史条数（违反「升级后条目不减少」），失败还可能触发 destructive fallback。
2. 轻量方案**零 schema 变更、零迁移**，旧库（含 cid=3 的 17 条孤儿）原样保留，升级后必然仍能列出。
3. 需要的能力都已覆盖：列表全量可见；点击按记录自身 key 续播；删除/清空不再受当前 cid 限制；站点失效有提示。
4. 风险可控：不改 Keep/Track 主键模型，不影响收藏。

**行为约定（交付口径）**：

- 历史页展示所有配置的记录，按 `createTime DESC`。
- 点击记录：用记录内的 `historyKey`（含原 cid）找回并续播；继续观看时进度写回**该记录自己的 cid 行**，不会再产生同剧新行。
- 播放页内切到另一部影片时会清理 `historyKey`，避免沿用上一条历史导致续播错记录。
- 站点已从当前配置移除：Toast「该历史的来源站点已不在当前配置，正在尝试搜索同名影片」，随后走详情失败后的同名搜索兜底（不做旧 key 数据修复）。
- 单条删除按主键 key，旧 cid 记录也能删；清空为全局删除（与列表全局展示一致）。
- 同步功能仍按单个配置收发（未扩大为跨配置覆盖）。

### 2.3 P1-D：续播失败必须可见

处理顺序：

1. 先按历史集名在线路内匹配（原逻辑）。
2. 匹配不到 → 按历史 `episodeUrl` 匹配（先精确，再忽略 `?query`）。
3. 仍匹配不到 → 回退该线路首集，Toast「未找到上次观看的集数，已从「X」开始播放」。
4. 线路名本身已失效 → 回退首线路，Toast「原线路已失效，已自动切换到可用线路」。
5. 连剧集列表都没有 → Toast「No flag data」；线路为空仍走原有 `ErrorEvent.flag()`。
6. 全程不再出现「静默 return 导致点了没反应」。

手机端与电视端逻辑对齐；Toast 使用共用 `Notify`，两端都可见。

### 2.4 双端生效

`History` / `HistoryDao` 为共用层，手机与 leanback 自动生效；两端各自的 `VideoActivity`、历史入口与清空逻辑均已同步修改。

---

## 三、迁移与数据安全

### 3.1 Schema / identityHash 结论

- `AppDatabase.VERSION` 仍为 **33**；未新增/修改 Entity 字段；`app/schemas/**` 无改动。
- `app/schemas/com.fongmi.android.tv.db.AppDatabase/33.json` 的 `identityHash` = `52e51ac2d24c028878314c9ba50e8008`，与证据设备 r3 一致。
- clean 构建后生成的 `app/build/generated/ap_generated_sources/mobileJavaArm64_v8aDebug/out/.../AppDatabase_Impl.java` 中：
  - `INSERT OR REPLACE INTO room_master_table ... '52e51ac2d24c028878314c9ba50e8008'`
  - `..., "52e51ac2d24c028878314c9ba50e8008", "5a7c912dcd136aa5ca41f36382334522"`（schema + legacy hash）
  说明本次 DAO 改动没有改变 Room 的实体校验哈希。

### 3.2 升级路径

- **v33 → 新包（v33）**：版本一致、identityHash 一致，Room 不执行迁移；34 条历史原样保留。
- **v32 → 新包**：只走 `MIGRATION_32_33`（`ALTER TABLE Live ADD COLUMN keep ...`），不触碰 History；已用 SQL 演练，34 条（含 cid=3 的 17 条）不变。
- **v30/v31 → 新包**：沿用仓库原有 `MIGRATION_30_31`、`31_32`、`32_33`，本次未改。
- 观察项 H（旧库 31→32 若 History 缺 cid 列会失败）属于既有风险，本任务未改迁移；见 §五。

### 3.3 幂等性与回滚

- 本方案**没有新增迁移**，因此不存在「迁移重跑」问题；升级对 History 是纯读取行为变更。
- 代码回滚：revert 两个提交即可；数据层未做任何改写，回滚后旧查询仍能读到全部行（只是重新被 14 天/cid 过滤隐藏）。
- 若后续要改为「key 去 cid」的根治方案，需要单独的 v34 迁移 + 冲突合并设计，不在本次范围。

### 3.4 现有 `fallbackToDestructiveMigration()`：保留，不移除

- 位置：`AppDatabase.create()`。
- 保留理由：
  1. 本次不改 schema/VERSION，正常升级不会触发它；移除它不会改善本次历史问题。
  2. 移除后，遇到无法识别的旧库版本/异常迁移会从「整库重建」变成「App 无法打开数据库（启动即崩）」，属于更大范围的行为变更，且没有真实旧库矩阵可验证。
  3. 证据设备的 r2→r3 与本次 identityHash 一致，观察到的清库无法归因于该 fallback。
- 已知风险：未来若迁移 SQL 抛错，仍可能整库销毁。建议单独立项：迁移前自动备份 + 失败时保留原库并提示，而不是在历史修复里顺手改。

---

## 四、自验证据

### 4.1 构建（clean 双端）

```bash
cd /Users/xuyafeng/orca/workspaces/media-video/history-fix
export JAVA_HOME=$HOME/jdks/jdk-17.0.20.1+1/Contents/Home
~/gradle/gradle-8.9/bin/gradle clean assembleMobileJavaArm64_v8aDebug assembleLeanbackJavaArm64_v8aDebug --no-daemon
```

关键输出：

```text
> Task :app:assembleMobileJavaArm64_v8aDebug
> Task :app:assembleLeanbackJavaArm64_v8aDebug
BUILD SUCCESSFUL in 2m 26s
122 actionable tasks: 111 executed, 11 up-to-date
```

APK（绝对路径）：

- 手机：`/Users/xuyafeng/orca/workspaces/media-video/history-fix/app/build/outputs/apk/mobileJavaArm64_v8a/debug/mobile-java-arm64_v8a.apk`
  - 28,374,383 bytes；MD5 `23119ecc29df59965eafec0de489da1c`
- 电视：`/Users/xuyafeng/orca/workspaces/media-video/history-fix/app/build/outputs/apk/leanbackJavaArm64_v8a/debug/leanback-java-arm64_v8a.apk`
  - 28,903,865 bytes；MD5 `5ad873fe71a232d834c861b5e3803d2b`

构建只有既有的 deprecation/unchecked 提示，无错误。

### 4.2 主机侧 DB 演练（v33 真实 schema）

> 说明：`HISTORY-EVIDENCE/` 中只有截图与统计 txt，**没有可直接复制的 `tv` 数据库文件**。因此按证据中的条数（34）、cid 分布（1/2/3/4 = 8/4/17/5）、siteKey、时间范围和真实 `33.json` 建表 SQL 重建了等价库，用于复现旧行为与验证新查询。原始证据目录未写入。

- 演练库：`/private/var/folders/5s/qrk_2_pn37j5lq3v84yl7f_40000gn/T/opencode/history-fix-evidence/tv-v33.db`
- 建库脚本：同目录 `build-v33.sql`
- `PRAGMA user_version` = 33；`room_master_table.identity_hash` = `52e51ac2d24c028878314c9ba50e8008`

关键命令与输出：

```text
# 修复后全量查询（History.findAll）
SELECT COUNT(*) FROM History ORDER BY createTime DESC;
34

# cid 分布
1|8
2|4
3|17
4|5

# 修复前：14 天过滤（阈值 2026-11-29 02:13）+ 当前 cid=4
SELECT COUNT(*) FROM History WHERE cid = 4 AND createTime >= <阈值>;
0

# 修复前：只按当前 cid=4
SELECT COUNT(*) FROM History WHERE cid = 4;
5

# 修复后排序前 3（23 天前记录已在列表）
4|独家黑幕第二季|2026-11-19 22:14:44
4|基督山伯爵夫人|2026-11-19 22:13:15
4|街头霸王2026|2026-11-19 06:02:40

# cid=3 孤儿记录（17 条）新查询可见
SELECT COUNT(*) FROM History WHERE cid = 3;
17

# 点击 cid=3 记录：按历史自带 key（新逻辑）
SELECT cid, vodName FROM History WHERE key='hd-dy@@@https://hd-dy.cc/hddy/210724/@@@3';
3|汪汪队立大功第十一季

# 旧的「当前配置 cid 拼 key」查不到（旧逻辑）
SELECT COUNT(*) FROM History WHERE key='hd-dy@@@https://hd-dy.cc/hddy/210724/@@@4';
0

# 升级 v32→v33（MIGRATION_32_33）后核对
version|33|history|34|cid3|17|hash|52e51ac2d24c028878314c9ba50e8008

# 单条删除（按主键 key）后
COUNT(*)=33，cid=3 剩 16（证明旧 cid 记录可删）
```

**结论**：23 天前记录可显示；换配置后旧 cid（含 cid=3 孤儿）可列出、可按自身 key 命中；升级演练条数不减少。

### 4.3 续播提示

- 代码级验证：`seamless()` 的 `return` 前已有 URL 匹配/首集回退/Toast；线路名失配在 `checkFlag()`（手机）或 `setFlagActivated()`（电视）回退首线路并 Toast；站点失效在 `getDetail()` 前 Toast。
- 编译验证：手机/电视 Debug 均通过。
- **未构造真机「源端改线路名/集名」场景**，因此此项只能说「代码已覆盖、编译通过」，不能声称真机已修复（见 §六）。

---

## 五、剩余风险

1. **未真机回归**：本次未使用 Xiaomi Pad（正被 r3 验收占用），手机/电视 UI 行为均未在真机点击验证。
2. **站点 key 失效后的数据不可恢复**：只给提示 + 同名搜索兜底，不修旧 key（按任务约定）。
3. **电视端空历史整行移除**：未改（任务明确不在范围），因此电视端「无历史时入口消失」的观感仍存在。
4. **旧库迁移观察项 H**：v30/v31 的 `MIGRATION_31_32` 若旧 History 缺 `cid` 列仍可能失败并触发 destructive fallback；本次未改，需单独验证。
5. **历史列表可能变长**：全量展示后无分页/自动清理，属于预期行为，但长列表性能未测。
6. **Keep/Track 与旧 cid 的关联**：从旧 cid 历史进入播放时，Keep/Track 仍使用当前配置 key；不影响历史续播，但收藏/字幕轨不会挂到旧记录上（不在本次范围）。
7. **同步语义**：历史页全量，但同步仍按单配置；跨配置历史不会通过「同步」互相覆盖。
8. **同 siteKey+vodId 的跨配置重复**：旧 cid 记录与当前 cid 新播放可能各留一条（轻量方案不做 key 去重），历史页会出现同名两条；属于展示层问题，后续可按站点/cid 归并。
9. **旧 key 语义漂移**：若某站点 key 被新配置复用但 vodId 含义改变，按 siteKey+vodId 打开的可能不是同一部片；属于源配置层面的数据问题，不做修复。

## 六、必须在真机上确认的清单

按任务要求原样列出，需协调者排期（建议仍避开正在做 r3 回归的 Xiaomi Pad，另找手机/盒子）：

1. 升级安装后打开历史：34 条（或设备实际条数）全部可见，含 23 天前记录；排序为最近观看在前。
2. 切换/重建配置（例如把配置 URL 换成新 id）后：旧配置历史仍可见；点击旧配置记录能打开详情、续播到原进度，且继续观看后仍只有一条记录。
3. 点击 `hd-dy` / `hcfdckf` / `极速资源` 等当前配置已移除的站点记录：出现「来源站点已不在当前配置…」提示，并进入同名搜索兜底，不崩溃、不静默。
4. 源端改线路名后点击历史：回退首线路并提示「原线路已失效…」，能开始播放。
5. 源端改集名后点击历史：回退首集并提示「未找到上次观看的集数…」，能开始播放。
6. 单条删除旧配置记录：列表即时移除，冷启动后不复活（PiP 复活为 P2，不在本任务）。
7. 清空历史：所有配置记录被清空，冷启动后仍为空。
8. 电视端：首页「最近观看」行能展示旧配置/23 天前记录；点击续播；长按删除；提示 Toast 可见。
9. 真机升级矩阵：v30/v31/v32 旧库 → 新 APK，历史条数不减少（重点复核观察项 H）。
10. 无痕模式相关行为（P1-C）未改，若设备仍开启无痕，测试前需确认，避免干扰历史写入判断。

## 七、回滚方式

- 代码：`git revert ff97d72 229d620`（或直接回退分支到 `b70d215`）。
- 数据：本次没有执行任何 DB 写入/迁移，回滚不需要恢复数据库；旧记录仍在原表中。
- APK：回装 r3（`apk/fongmi-tv-2.7.2-r3-mobile-java-arm64_v8a.apk`）即可。

## 八、声明

- 本次只改了上述 tracked 文件；未触碰主 checkout、排查 worktree、其它活跃 worktree。
- 未使用 Xiaomi Pad 真机；电视端未真机复现。
- 无法在主机侧证明的部分（真机 UI、真实源端改名、真实旧库升级）均已明确标注，不声称「已修复」。

## 九、返修记录：C8/C9 播放页提示不可见（P2-2）

### 9.1 结论

- **C9 确实从未弹出**：`Flag.find()` 自身有「单集直接返回该集 / position 兜底 / strict=false 返回第 0 集」等内部兜底，旧代码用 `episode == null` 判断是否 fallback，于是单集场景 `episode` 非空、`fallback=false`，C9 分支根本不执行；`if (episode.isActivated()) return` 又排在提示之前。
- **C8 的 Toast 时机不可靠**：旧代码在 `onItemClick(history)`（起播、切全屏、窗口变化）之后才 `Notify.show`；`Notify` 是全局单例，下一条 Toast 会 cancel 上一条。模拟器上用临时 Toast 探针在旧时机调用：同一张截图里视图横幅可见、Toast 不存在；另一次运行时 `dumpsys window windows | grep -ic Toast` 为 0。说明该时机下 Toast 路径抓不到（至少在本模拟器可复现），但不排除 MIUI 上偶发可见。
- 因此不是 QA 连拍的问题，而是「C9 没发 + C8 的 Toast 时机/单例 cancel 不可靠」。

### 9.2 修复

- 新增视图级提示 `PlayerHint`（`app/src/main/java/com/fongmi/android/tv/utils/PlayerHint.java`）：挂在 `android.R.id.content` 顶部居中，深色圆角背景，4 秒自动隐藏；`focusable=false`，不抢电视遥控焦点；随 Activity 视图存在，不依赖 Toast 窗口。
- C9 判定改为 `matchesRemarks()`（按 `Flag.find` 的 rule1-rule4 判断是否真命中）+ URL 唯一匹配；`find` 走了内部兜底也置 `fallback=true`，提示在 `isActivated` 早退之前发出。
- C8 提前到 `onItemClick(history)` 之前显示，避免被起播/转场吞掉。
- 手机与 leanback 对齐；未改 P3-3/P3-4 行为，未新增字符串（复用已有 `history_flag_fallback` / `history_episode_fallback`）。

关键行号（本次提交后）：

| 端 | 内容 | 行号 |
|---|---|---|
| mobile | `seamless()` | 654–690 |
| mobile | `matchesRemarks()` / `findEpisodeByUrl()` | 695–704 / 709–722 |
| mobile | C8 提示 | 1120 |
| leanback | `seamless()` | 602–638 |
| leanback | `matchesRemarks()` / `findEpisodeByUrl()` | 643–652 / 657–670 |
| leanback | C8 提示 | 1056 |
| 共用 | `PlayerHint.show()` | 47–58 |

### 9.3 运行时证据（AVD `tvbox28`，x86 API 28，leanback/mobile x86 Debug 包）

- 证据目录：`/private/var/folders/5s/qrk_2_pn37j5lq3v84yl7f_40000gn/T/opencode/history-fix-evidence/`
- 测试源：本机 `http://10.0.2.2:18080` 假采集源（多集 `第01-03集`、单集 `正片`）；历史记录用 `oldline/HD国语/第99集` 等制造线路名、集名失配。
- 截图（绝对路径）：
  - `emu-leanback-C8.png` / `emu-leanback-C8-final.png`：leanback 线路失效，显示「Original line is no longer available…」
  - `emu-leanback-C9-single.png`：leanback 单集 `正片`、历史集名 `HD国语`，显示「Last episode not found. Starting from 正片.」
  - `emu-leanback-id102.png`：leanback 多集无匹配 `第99集`，显示从 `第01集` 开始
  - `emu-mobile-id100.png` / `emu-mobile-id101.png`：手机端 C8 / C9 同样可见
  - `probe-toast-2s.png`：临时旧时机 Toast 探针，同一张截图只有视图横幅、没有 Toast（另一次运行 `dumpsys window windows | grep -ic Toast` = 0）
  - `emu-leanback-id103.png`：集名/线路都匹配时无提示（无假阳性）
- logcat 关键行：

```text
D PlayerHint: show: Original line is no longer available. Switched to another line.
D HistoryHint: episode fallback: remarks=HD国语 matched=false episode=正片
D PlayerHint: show: Last episode not found. Starting from 正片.
D HistoryHint: episode fallback: remarks=第99集 matched=false episode=第01集
```

- `dumpsys activity activities`：`mResumedActivity: .../.ui.activity.VideoActivity`；`dumpsys window windows`：`mCurrentFocus=Window{... com.fongmi.android.tv/...VideoActivity}`，说明提示显示时播放页在前台。
- 说明：模拟器为英文 locale，截图显示英文；中文串已存在于 `values-zh-rCN/zh-rTW`。

### 9.4 仍需真机复验（手机端）

1. 中文 locale 下 C8/C9 文案、字体大小与位置（模拟器只验了英文）。
2. MIUI/全面屏/手势条/横竖屏切换下横幅可见性（本次用 AOSP x86 模拟器逼近，未用 Xiaomi Pad）。
3. 播放页内切集/切线路、PiP、投屏时横幅不遮挡关键控件、不抢焦点。
4. 电视盒子真机（本次仅 AVD `tvbox28`）的 D-pad 焦点与 4K/1080p 缩放表现。

