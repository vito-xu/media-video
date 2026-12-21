#!/usr/bin/env python3
"""检查分类定位关键回归点（静态校验；真机验收仍需单独执行）。"""

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TYPE_FRAGMENT = ROOT / "app/src/mobile/java/com/fongmi/android/tv/ui/fragment/TypeFragment.java"
TV_FRAGMENT = ROOT / "app/src/leanback/java/com/fongmi/android/tv/ui/fragment/VodFragment.java"
VOD_ADAPTER = ROOT / "app/src/mobile/java/com/fongmi/android/tv/ui/adapter/VodAdapter.java"
LIST_HOLDER = ROOT / "app/src/mobile/java/com/fongmi/android/tv/ui/holder/VodListHolder.java"
RECT_HOLDER = ROOT / "app/src/mobile/java/com/fongmi/android/tv/ui/holder/VodRectHolder.java"
OVAL_HOLDER = ROOT / "app/src/mobile/java/com/fongmi/android/tv/ui/holder/VodOvalHolder.java"
RES = ROOT / "app/src/mobile/res"


def require(condition: bool, message: str) -> None:
    if not condition:
        raise SystemExit(f"FAIL: {message}")
    print(f"OK: {message}")


def main() -> None:
    fragment = TYPE_FRAGMENT.read_text(encoding="utf-8")
    tv_fragment = TV_FRAGMENT.read_text(encoding="utf-8")
    adapter = VOD_ADAPTER.read_text(encoding="utf-8")

    focus_start = fragment.index("private void focusTarget(int index)")
    scroll_start = fragment.index("private void scrollToFocus(int position)", focus_start)
    pin_start = fragment.index("private void pinTarget()", scroll_start)
    focus_target_block = fragment[focus_start:scroll_start]
    focus_block = fragment[focus_start:pin_start]

    post_at = focus_target_block.index("mBinding.recycler.post(")
    require(
        "scrollToFocus(position)" in focus_target_block[post_at:],
        "命中滚动只在 recycler.post 内执行",
    )
    require(
        "getView() == null" in focus_target_block[post_at:],
        "post 回调使用 isAdded/getView 真实守卫",
    )
    require(
        focus_target_block[post_at:].splitlines()[1].strip() == "if (token != mFocusToken) return;",
        "手机 post 回调首行校验 mFocusToken，防止 detached RunQueue 在重建视图上执行旧滚动",
    )
    require(
        "mFocusToken" in focus_target_block and "mTarget == owner" in focus_target_block,
        "3 秒清除高亮/角标按 owner + 代次校验，旧定时器不影响新目标",
    )
    require(
        "scrollToPositionWithOffset(position, offset)" in focus_block,
        "目标不可见时使用 1/3 位置偏移，不贴顶对齐",
    )
    require(
        "offset > 0 && manager instanceof LinearLayoutManager" in focus_block
        and "manager.scrollToPosition(position)" in focus_block,
        "offset 为 0（未测量）时退化到无 offset 滚动，不回到顶对齐",
    )
    code_lines = [
        line.strip()
        for line in focus_block.splitlines()
        if not line.strip().startswith(("//", "*", "/*"))
    ]
    require(
        all("scrollToPositionWithOffset(position, 0)" not in line for line in code_lines),
        "命中定位代码不使用顶层 offset=0 锚点",
    )
    require(
        "isFocusVisibleEnough(position)" in focus_block and "getHeight() / 3" in focus_block,
        "仅目标不可见/可见比例低时校正到约 1/3 位置",
    )
    require(
        "recyclerRect.contains(targetRect)" in focus_block and "ratio >= 0.99f" in focus_block,
        "可见性探针不用 Rect.intersects 宽松判定，记录完整包含与高度比例",
    )
    require(
        "mAdapter.setTargetId(owner.getVodId())" in focus_target_block
        and "3 * 1000" in focus_target_block
        and "setTargetId(null)" in focus_target_block,
        "高亮/角标绑定同一目标并在约 3 秒后清除",
    )

    scan_start = fragment.index("private void onScan(int token")
    scan_end = fragment.index("private void appendDedup", scan_start)
    scan_block = fragment[scan_start:scan_end]
    require(
        scan_block.index("removePin();") < scan_block.index("focusCandidate(page.get(exact));"),
        "命中后先移除钉顶再定位目标",
    )
    require(
        "int index = mAdapter.indexOf(item);" in fragment,
        "命中后使用适配器实际索引而不是扫描页内索引",
    )

    adapter_start = adapter.index("public void setTargetId(String vodId)")
    adapter_end = adapter.index("private boolean isTarget", adapter_start)
    adapter_block = adapter[adapter_start:adapter_end]
    require(
        "notifyItemChanged(i)" in adapter and "notifyTargetItems" in adapter_block,
        "目标高亮/清除只重绑目标项 notifyItemChanged",
    )
    require(
        "notifyDataSetChanged()" not in adapter_block,
        "setTargetId 不再 notifyDataSetChanged 触发整页重绑",
    )

    # 电视端同步：真实守卫 + 代次 + 不可见时 1/3 偏移滚动
    tv_apply_start = tv_fragment.index("private void applyFocus(int row, int col)")
    tv_apply_end = tv_fragment.index("private boolean isTargetRowVisibleEnough", tv_apply_start)
    tv_apply = tv_fragment[tv_apply_start:tv_apply_end]
    require(
        "getView() == null" in tv_apply and "mFocusToken" in tv_apply,
        "电视端落焦使用真实守卫与代次 token",
    )
    require(
        "isTargetRowVisibleEnough(position)" in tv_apply
        and "visibleEnough || scrollOffset <= 0" in tv_apply
        and "setSelectedPosition(position, scrollOffset)" in tv_apply,
        "电视端仅在目标行不可见且 offset>0 时带 1/3 偏移滚动",
    )
    require(
        "private void focusChild(int token" in tv_fragment
        and "if (token != mFocusToken) return;" in tv_fragment,
        "电视端延迟落焦/重试受代次保护",
    )

    rect = RECT_HOLDER.read_text(encoding="utf-8")
    oval = OVAL_HOLDER.read_text(encoding="utf-8")
    lst = LIST_HOLDER.read_text(encoding="utf-8")
    for name, text in (("rect", rect), ("oval", oval), ("list", lst)):
        require("public void initView(Vod item, boolean target)" in text, f"{name} holder 支持目标绑定")
        require("binding.site.setText(R.string.locate_from_search)" in text, f"{name} holder 显示「来自搜索」角标")
    require("binding.image.setActivated(target)" in oval, "oval holder 用图片 activated 状态显示描边")

    list_xml = (RES / "layout/adapter_vod_list.xml").read_text(encoding="utf-8")
    require('android:id="@+id/site"' in list_xml, "list 布局包含角标 TextView")
    require('android:foreground="@drawable/selector_vod_foreground"' in list_xml, "list 布局使用目标描边 selector")
    require(
        (RES / "layout/adapter_vod_rect.xml").read_text(encoding="utf-8").count("selector_vod_foreground") == 1,
        "rect 布局使用目标描边 selector",
    )
    oval_xml = (RES / "layout/adapter_vod_oval.xml").read_text(encoding="utf-8")
    require("selector_vod_oval_foreground" in oval_xml and 'android:id="@+id/site"' in oval_xml, "oval 布局具备描边 selector 与角标")
    print("PASS: 手机/电视分类定位滚动、高亮与样式关键点检查通过")


if __name__ == "__main__":
    main()
