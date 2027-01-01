package com.fongmi.android.tv.utils;

/**
 * 大屏/横屏（电视、平板）布局策略的纯逻辑集合。
 * 不依赖 Android 类，便于单元测试；实际像素/密度由调用方传入。
 */
public final class UiPolicy {

    private UiPolicy() {
    }

    /** 电视/大屏横屏判定：宽 >= 900dp 且高 >= 480dp（1080p/320dpi 电视为 960x540dp）。 */
    public static boolean isLargeLandscape(int widthPx, int heightPx, float density) {
        if (density <= 0) return false;
        float widthDp = widthPx / density;
        float heightDp = heightPx / density;
        return widthDp >= 900f && heightDp >= 480f;
    }

    /** 横屏列数基准：电视大横屏用 10（默认 Large 时 8 列、两排完整可见），普通横屏保持 7。 */
    public static int landscapeBase(boolean largeLandscape) {
        return largeLandscape ? 10 : 7;
    }

    /** 与 Product.getColumn 一致：图片尺寸档位 0=Small 最大列数，3=Extra 最少列数。 */
    public static int columns(boolean landscape, boolean largeLandscape, boolean pad, int size) {
        int count = landscape ? landscapeBase(largeLandscape) : 5;
        if (pad) count++;
        return Math.max(1, Math.abs(size - count));
    }

    /** 电视大横屏默认展开简介/演员文本，避免 2 行/1 行截断；手机保持原有折叠交互。 */
    public static boolean expandDetailText(boolean largeLandscape) {
        return largeLandscape;
    }
}
