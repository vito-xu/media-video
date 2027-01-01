package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FocusUtilTest {

    @Test
    public void decoratesOnlyInteractiveViewsWithoutExistingForeground() {
        assertTrue(FocusUtil.shouldDecorate(true, true, false, false));
        assertTrue(FocusUtil.shouldDecorate(true, false, false, false));
        assertTrue(FocusUtil.shouldDecorate(false, true, false, false));
    }

    @Test
    public void skipsNonInteractiveManagedOrAlreadyDecoratedViews() {
        assertFalse(FocusUtil.shouldDecorate(false, false, false, false));
        assertFalse(FocusUtil.shouldDecorate(true, true, true, false));
        assertFalse(FocusUtil.shouldDecorate(true, true, false, true));
    }

    @Test
    public void scrollDeltaKeepsFocusedItemFullyVisibleWithMargin() {
        // 视口 0..1000，边距 50：条目完全可见无需滚动
        assertEquals(0, FocusUtil.scrollDelta(200, 600, 0, 1000, 50));
        // 条目底部进入边缘/被裁切：向上滚动让其完整露出并留边距
        assertEquals(150, FocusUtil.scrollDelta(600, 1100, 0, 1000, 50));
        // 条目顶部在可视区上方：向下滚回并留边距
        assertEquals(-30, FocusUtil.scrollDelta(20, 400, 0, 1000, 50));
        // 条目高度超过视口时优先对齐顶部
        assertEquals(-40, FocusUtil.scrollDelta(10, 2000, 0, 1000, 50));
    }

    @Test
    public void scalesOnlyFixedOrWrapContentLayouts() {
        assertTrue(FocusUtil.canScaleLayout(320, 0f));
        assertTrue(FocusUtil.canScaleLayout(-2, 0f));
        assertFalse(FocusUtil.canScaleLayout(-1, 0f));
        assertFalse(FocusUtil.canScaleLayout(0, 0f));
        assertFalse(FocusUtil.canScaleLayout(320, 1f));
    }
}
