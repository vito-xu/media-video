#!/usr/bin/env bash
# 把运行期配置发布到轻量仓库 vito-xu/media-video-config
#
# 主仓库含 Android 工程与构建产物（>90MB），超过 jsDelivr 50MB 限制，
# 因此只把 config.json / js / live 同步到独立轻量仓库。
#
# 设备统一使用 GitHub Pages 地址（固定 URL、缓存 10 分钟、更新即时）：
#   https://vito-xu.github.io/media-video-config/config.json
# jsDelivr 仅作备用，其分支缓存长达 12 小时且多节点不一致，不作为主地址。
#
# 用法: tools/publish-config.sh
# 可选: PUB_DIR=/path/to/checkout tools/publish-config.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PUB="${PUB_DIR:-$HOME/.cache/media-video-config}"
REPO="git@github.com:vito-xu/media-video-config.git"

# 上游 spider.jar 更新后自动对齐 md5（失败不阻断发布）
echo "==> 同步远程 jar md5"
python3 "$ROOT/tools/sync-jar-md5.py" || echo "    跳过（网络异常，保留原 md5）"

echo "==> 同步到 $PUB"
if [ ! -d "$PUB/.git" ]; then
  mkdir -p "$(dirname "$PUB")"
  git clone "$REPO" "$PUB"
fi

mkdir -p "$PUB/js" "$PUB/live" "$PUB/py"
rsync -a --delete "$ROOT/js/" "$PUB/js/"
rsync -a --delete "$ROOT/live/" "$PUB/live/"
# 账号中心等 py 爬虫与依赖一起发布（相对 api 地址 .py，依赖由 getDependence 下载）
# 排除本地测试凭证目录与 JSON，避免 cookie 被同步进公开仓库
rsync -a --delete --exclude 'account/' --exclude '*.json' --exclude '__pycache__/' --exclude '*.pyc' "$ROOT/py/" "$PUB/py/"
cp "$ROOT/config.json" "$PUB/config.json"

cd "$PUB"
if [ -z "$(git status --porcelain)" ]; then
  echo "==> 无变更，跳过提交"
else
  git add -A
  git commit -m "chore: 同步配置 $(date '+%Y-%m-%d %H:%M')"
  git push origin main
fi

echo "==> 清理 jsDelivr 缓存（备用地址用；GitHub Pages 无需 purge）"
# jsDelivr 的 @main 是分支缓存，按文件 purge 才能刷新 config.json 和 py 依赖
PURGE="https://purge.jsdelivr.net/gh/vito-xu/media-video-config@main"
curl -s --max-time 20 "$PURGE/" >/dev/null || true
curl -s --max-time 20 "$PURGE/config.json" >/dev/null || true
if [ -d "$PUB/py" ]; then
  while IFS= read -r file; do
    rel="${file#$PUB/}"
    curl -s --max-time 20 "$PURGE/$rel" >/dev/null || true
  done < <(find "$PUB/py" -type f -name '*.py' | sort)
fi

echo "==> 完成，设备配置地址（GitHub Pages，统一使用这个）："
echo "https://vito-xu.github.io/media-video-config/config.json"
echo "    （push 后 Pages 自动构建，约 1-2 分钟生效，缓存 10 分钟）"
echo "备用（jsDelivr，仅当 Pages 访问异常时）："
echo "https://cdn.jsdelivr.net/gh/vito-xu/media-video-config@main/config.json"
