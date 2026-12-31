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
