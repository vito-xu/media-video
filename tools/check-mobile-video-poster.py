#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
静态校验 mobile/leanback activity_video 布局变体与 poster 访问防护。

用法:
  python3 tools/check-mobile-video-poster.py
  python3 tools/check-mobile-video-poster.py <apk>

不依赖设备；传入 APK 时会额外用 aapt2 检查打包后的所有 activity_video 布局变体。
"""
import glob
import os
import re
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FLAVORS = ["mobile", "leanback"]
POSTER_ID = "@+id/poster"
POSTER_ATTRS = [
    'android:layout_width="match_parent"',
    'android:layout_height="match_parent"',
    'android:scaleType="fitCenter"',
    'android:visibility="gone"',
]

errors = []
checks = []


def pass_check(msg):
    checks.append(msg)
    print("PASS: " + msg)


def fail_check(msg):
    errors.append(msg)
    print("FAIL: " + msg)


def layout_files(flavor):
    return sorted(glob.glob(os.path.join(ROOT, "app/src/" + flavor + "/res/layout*/activity_video.xml")))


def check_layout(path):
    text = open(path, encoding="utf-8").read()
    rel = os.path.relpath(path, ROOT)
    if POSTER_ID not in text:
        fail_check(rel + " 缺少 " + POSTER_ID)
        return
    poster_at = text.find(POSTER_ID)
    exo_at = text.find('@+id/exo')
    widget_at = text.find('@+id/widget')
    if not (exo_at != -1 and exo_at < poster_at):
        fail_check(rel + " poster 不在 PlayerView 之后")
        return
    if widget_at == -1 or not (poster_at < widget_at):
        fail_check(rel + " poster 不在 widget/control include 之前")
        return
    tag_start = text.rfind("<ImageView", 0, poster_at)
    tag_end = text.find("/>", poster_at)
    if tag_start == -1 or tag_end == -1:
        fail_check(rel + " 无法定位 poster ImageView 节点")
        return
    node = text[tag_start:tag_end]
    missing = [attr for attr in POSTER_ATTRS if attr not in node]
    if missing:
        fail_check(rel + " poster 属性与默认布局不一致，缺少: " + ", ".join(missing))
        return
    pass_check(rel + " 含 poster，层级与属性一致")


def method_range(java, signature):
    start = java.find(signature)
    if start == -1:
        return None
    brace = java.find("{", start)
    depth = 0
    for i in range(brace, len(java)):
        if java[i] == "{":
            depth += 1
        elif java[i] == "}":
            depth -= 1
            if depth == 0:
                return (brace + 1, i)
    return None


def method_body(java, signature):
    bounds = method_range(java, signature)
    return "" if bounds is None else java[bounds[0]:bounds[1]]


def check_java(flavor):
    path = os.path.join(ROOT, "app/src/" + flavor + "/java/com/fongmi/android/tv/ui/activity/VideoActivity.java")
    rel = os.path.relpath(path, ROOT)
    java = open(path, encoding="utf-8").read()
    for name in ("setPoster", "clearPoster"):
        body = method_body(java, "private void " + name + "(")
        if not body:
            fail_check(rel + " 未找到 " + name)
            continue
        first = body.find("mBinding.poster")
        guard = body.find("mBinding.poster == null")
        if first != -1 and (guard == -1 or guard > first):
            fail_check(rel + " " + name + " 在访问 mBinding.poster 前没有 null 防护")
        else:
            pass_check(rel + " " + name + " 有 mBinding.poster null 防护")

    ranges = []
    for name in ("setPoster", "clearPoster"):
        bounds = method_range(java, "private void " + name + "(")
        if bounds is not None:
            ranges.append(bounds)
    for match in re.finditer(r"mBinding\.poster", java):
        if any(a <= match.start() <= b for a, b in ranges):
            continue
        line_start = java.rfind("\n", 0, match.start()) + 1
        line_end = java.find("\n", match.start())
        line = java[line_start:line_end].strip()
        if "mBinding.poster != null" not in line and "mBinding.poster == null" not in line:
            fail_check(rel + " 存在未防护的 poster 访问: " + line)
            return
    pass_check(rel + " 所有 mBinding.poster 访问均有 null 防护")

    img = open(os.path.join(ROOT, "app/src/main/java/com/fongmi/android/tv/utils/ImgUtil.java"), encoding="utf-8").read()
    body = method_body(img, "public static void poster(")
    if "if (view == null) return;" not in body:
        fail_check("ImgUtil.poster 缺少 view null 防护")
    else:
        pass_check("ImgUtil.poster 有 view null 防护")


def find_aapt2():
    found = shutil.which("aapt2")
    if found:
        return found
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if sdk:
        candidates = sorted(glob.glob(os.path.join(sdk, "build-tools", "*", "aapt2")), reverse=True)
        if candidates:
            return candidates[0]
    return None


def check_apk(apk):
    if not os.path.isfile(apk):
        fail_check("APK 不存在: " + apk)
        return
    aapt2 = find_aapt2()
    if aapt2 is None:
        fail_check("找不到 aapt2，无法检查 APK 布局")
        return
    entries = subprocess.check_output(["unzip", "-Z1", apk], text=True).splitlines()
    layouts = [e for e in entries if re.fullmatch(r"res/layout[^/]*/activity_video\.xml", e)]
    if not layouts:
        fail_check("APK 中没有 activity_video 布局: " + apk)
        return
    resources = subprocess.check_output([aapt2, "dump", "resources", apk], text=True, errors="replace")
    match = re.search(r"resource (0x[0-9a-fA-F]+) id/poster", resources)
    if not match:
        fail_check("APK 资源中没有 id/poster: " + apk)
        return
    poster_id = match.group(1)
    for entry in sorted(layouts):
        tree = subprocess.check_output([aapt2, "dump", "xmltree", apk, "--file", entry], text=True, errors="replace")
        if poster_id not in tree:
            fail_check(apk + " :: " + entry + " 中没有 poster 节点（" + poster_id + "）")
        else:
            pass_check(apk + " :: " + entry + " 含 poster 节点（" + poster_id + "）")


def main():
    for flavor in FLAVORS:
        layouts = layout_files(flavor)
        if not layouts:
            fail_check(flavor + " 没有找到 activity_video 布局")
        for layout in layouts:
            check_layout(layout)
        check_java(flavor)
    if len(sys.argv) > 1:
        check_apk(sys.argv[1])
    print("")
    if errors:
        print("RESULT: FAIL (%d 项)" % len(errors))
        return 1
    print("RESULT: PASS (%d 项检查)" % len(checks))
    return 0


if __name__ == "__main__":
    sys.exit(main())
