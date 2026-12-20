#!/usr/bin/env python3
"""检查分类定位在手机端的关键回归点（只做静态校验，真机验收仍需单独执行）。"""

from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TYPE_FRAGMENT = ROOT / "app/src/mobile/java/com/fongmi/android/tv/ui/fragment/TypeFragment.java"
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
    adapter = VOD_ADAPTER.read_text(encoding="utf-8")

    start = fragment.index("private void focusTarget(int index)")
    end = fragment.index("private void pinTarget()", start)
    focus_block = fragment[start:end]
    require(
        "scrollToFocus(position)" in focus_block,
        "命中后通过 scrollToFocus 滚动目标",
    )
    require(
        "manager.scrollToPosition(position)" in focus_block,
        "定位滚动使用 LayoutManager.scrollToPosition，避免偏移锚点留下隐藏行",
    )
    code_lines = [
        line.strip()
        for line in focus_block.splitlines()
        if not line.strip().startswith(("//", "*", "/*"))
    ]
    require(
        all("scrollToPositionWithOffset(position, 0)" not in line for line in code_lines),
        "命中定位代码不使用 scrollToPositionWithOffset(position, 0)",
    )
    require(
        "mBinding.recycler.post(" in focus_block,
        "滚动在 notify 之后的 RecyclerView 消息中执行",
    )
    require(
        "mAdapter.setTargetId(mTarget.getVodId())" in focus_block
        and "3 * 1000" in focus_block
        and "mAdapter.setTargetId(null)" in focus_block,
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
    require(
        "this.targetId = vodId;" in adapter and "notifyDataSetChanged();" in adapter,
        "目标高亮通过适配器 targetId 绑定刷新",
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
    print("PASS: 手机端分类定位滚动/高亮关键点检查通过")


if __name__ == "__main__":
    main()
