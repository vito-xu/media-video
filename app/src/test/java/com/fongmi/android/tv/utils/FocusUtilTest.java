package com.fongmi.android.tv.utils;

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
    public void scalesOnlyFixedOrWrapContentLayouts() {
        assertTrue(FocusUtil.canScaleLayout(320, 0f));
        assertTrue(FocusUtil.canScaleLayout(-2, 0f));
        assertFalse(FocusUtil.canScaleLayout(-1, 0f));
        assertFalse(FocusUtil.canScaleLayout(0, 0f));
        assertFalse(FocusUtil.canScaleLayout(320, 1f));
    }
}
