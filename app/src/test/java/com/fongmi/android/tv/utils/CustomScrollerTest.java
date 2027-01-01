package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.fongmi.android.tv.ui.custom.CustomScroller;

import org.junit.Test;

public class CustomScrollerTest {

    @Test
    public void loadsMoreWhenLastRowReachedEvenWithoutScrollStateChange() {
        // 20 条、8 列：提前两排（>=4）预取；遥控焦点滚动同样触发
        assertTrue(CustomScroller.shouldLoadMore(4, 20, 8, true));
        assertTrue(CustomScroller.shouldLoadMore(19, 20, 8, true));
        // 40 条、8 列：只有进入最后两排（>=24）才预取下一页，避免连续翻页
        assertFalse(CustomScroller.shouldLoadMore(19, 40, 8, true));
        assertTrue(CustomScroller.shouldLoadMore(24, 40, 8, true));
        // 已经完全不能向下滚动（首屏不足一屏）必须继续补页
        assertTrue(CustomScroller.shouldLoadMore(5, 10, 8, false));
        // 列表样式（1 列）在倒数第二条即预取
        assertFalse(CustomScroller.shouldLoadMore(17, 20, 1, true));
        assertTrue(CustomScroller.shouldLoadMore(18, 20, 1, true));
        // 空列表不触发
        assertFalse(CustomScroller.shouldLoadMore(-1, 0, 8, false));
    }
}
