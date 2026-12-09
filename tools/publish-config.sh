#!/usr/bin/env bash
# 把运行期配置发布到轻量仓库 vito-xu/media-video-config（供 jsDelivr 托管）
#
# 主仓库含 Android 工程与构建产物（>90MB），超过 jsDelivr 50MB 限制，
# 因此只把 config.json / js / live 同步到独立轻量仓库。
#
# 用法: tools/publish-config.sh
# 可选: PUB_DIR=/path/to/checkout tools/publish-config.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PUB="${PUB_DIR:-$HOME/.cache/media-video-config}"
REPO="git@github.com:vito-xu/media-video-config.git"

echo "==> 同步到 $PUB"
if [ ! -d "$PUB/.git" ]; then
  mkdir -p "$(dirname "$PUB")"
  git clone "$REPO" "$PUB"
fi

mkdir -p "$PUB/js" "$PUB/live"
rsync -a --delete "$ROOT/js/" "$PUB/js/"
rsync -a --delete "$ROOT/live/" "$PUB/live/"
cp "$ROOT/config.json" "$PUB/config.json"

cd "$PUB"
if [ -z "$(git status --porcelain)" ]; then
  echo "==> 无变更，跳过提交"
else
  git add -A
  git commit -m "chore: 同步配置 $(date '+%Y-%m-%d %H:%M')"
  git push origin main
fi

echo "==> 清理 jsDelivr 缓存"
curl -s --max-time 20 "https://purge.jsdelivr.net/gh/vito-xu/media-video-config@main/" >/dev/null || true

echo "==> 完成，设备配置地址："
echo "https://cdn.jsdelivr.net/gh/vito-xu/media-video-config@main/config.json"
