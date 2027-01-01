package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UiPolicyTest {

    @Test
    public void detectsLargeLandscapeTvOnly() {
        // 1920x1080 / 320dpi = 960x540dp，Redmi TV 场景
        assertTrue(UiPolicy.isLargeLandscape(1920, 1080, 2f));
        // 普通手机横屏高度不足 480dp，不改变列数与详情文本策略
        assertFalse(UiPolicy.isLargeLandscape(2400, 1080, 3f));
        assertFalse(UiPolicy.isLargeLandscape(1080, 1920, 2f));
        // 平板横屏 1280x800dp 同样视作大横屏
        assertTrue(UiPolicy.isLargeLandscape(2560, 1600, 2f));
    }

    @Test
    public void tvDefaultColumnsFitMultipleCompleteRows() {
        // 电视默认 Large(size=2)：10 - 2 = 8 列，1080p 下 20 条首屏可由 5 列变 3 排，两排完整可见
        assertEquals(8, UiPolicy.columns(true, true, false, 2));
        assertEquals(10, UiPolicy.columns(true, true, false, 0));
        assertEquals(7, UiPolicy.columns(true, true, false, 3));
        // 手机竖屏/普通横屏保持原公式
        assertEquals(3, UiPolicy.columns(false, false, false, 2));
        assertEquals(5, UiPolicy.columns(true, false, false, 2));
    }

    @Test
    public void expandsDetailTextOnlyOnLargeLandscape() {
        assertTrue(UiPolicy.expandDetailText(true));
        assertFalse(UiPolicy.expandDetailText(false));
    }
}
