package com.fongmi.android.tv.utils;

import android.view.KeyEvent;

/**
 * 遥控器/外接媒体按键映射。
 * 仅做键值识别与累计状态计算，不依赖 View/Activity，便于本地单测。
 */
public final class RemoteKey {

    private RemoteKey() {
    }

    /**
     * 前进/后退方向：+1 快进，-1 快退，0 非跳转键。
     */
    public static int seekDirection(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD:
                return 1;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD:
                return -1;
            default:
                return 0;
        }
    }

    /**
     * 播放/暂停键：D-pad 确认键与媒体播放键。
     */
    public static boolean isPlayPause(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                return true;
            default:
                return false;
        }
    }

    /**
     * 确认/回车/空格类按键：在非全屏界面应优先交给当前聚焦的可点击控件，
     * 只有没有可点击焦点时才退化为播放/暂停。
     */
    public static boolean isCenterKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_SPACE:
                return true;
            default:
                return false;
        }
    }

    /**
     * 确认键是否应被 RemoteKey 消费为播放/暂停。
     * 全屏且控制条隐藏时保留快进/确认键的播放控制（与 coexist2 验收一致）；
     * 其余情况若当前焦点在可点击控件（播放器容器/控制条/选集等），必须放行让其执行点击逻辑，
     * 避免抢走「焦点在 app:id/video 上按 OK 最大化」之类的操作，也避免重复触发。
     */
    public static boolean shouldHandleCenter(boolean fullscreenHidden, boolean hasClickableFocus) {
        return fullscreenHidden || !hasClickableFocus;
    }

    public static boolean isNext(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_MEDIA_NEXT;
    }

    public static boolean isPrevious(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_MEDIA_PREVIOUS;
    }

    /**
     * 专用媒体传输键：即使控制条可见也应优先控制播放，不参与焦点导航。
     */
    public static boolean isMediaTransport(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD:
            case KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                return true;
            default:
                return false;
        }
    }

    /** 由遥控器专属媒体键触发的播放/暂停（区别于可被页面消费的 DPAD_CENTER）。 */
    public static boolean isMediaPlayPause(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                return true;
            default:
                return false;
        }
    }

    /** 全屏隐藏控制条时，用来唤出播放控制条的遥控按键（上/下/菜单）。 */
    public static boolean isControlReveal(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN || keyCode == KeyEvent.KEYCODE_MENU;
    }

    /**
     * 每次按键按下（含长按 repeat）按步长累计，抬起后再统一提交 seek。
     */
    public static final class SeekAccumulator {

        private int time;

        public int step(int direction, int intervalMs) {
            if (direction > 0) time += intervalMs;
            else if (direction < 0) time -= intervalMs;
            return time;
        }

        public boolean isEmpty() {
            return time == 0;
        }

        public int take() {
            int value = time;
            time = 0;
            return value;
        }

        public void reset() {
            time = 0;
        }
    }
}
