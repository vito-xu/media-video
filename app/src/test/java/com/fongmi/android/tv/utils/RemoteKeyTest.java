package com.fongmi.android.tv.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import com.fongmi.android.tv.Constant;

import org.junit.Test;

public class RemoteKeyTest {

    @Test
    public void mapsCommonRemoteSeekKeys() {
        assertEquals(1, RemoteKey.seekDirection(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(1, RemoteKey.seekDirection(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD));
        assertEquals(1, RemoteKey.seekDirection(KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD));
        assertEquals(-1, RemoteKey.seekDirection(KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(-1, RemoteKey.seekDirection(KeyEvent.KEYCODE_MEDIA_REWIND));
        assertEquals(-1, RemoteKey.seekDirection(KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD));
        assertEquals(0, RemoteKey.seekDirection(KeyEvent.KEYCODE_DPAD_CENTER));
        assertEquals(0, RemoteKey.seekDirection(KeyEvent.KEYCODE_MEDIA_NEXT));
        assertEquals(0, RemoteKey.seekDirection(KeyEvent.KEYCODE_BACK));
    }

    @Test
    public void mapsPlayPauseAndEpisodeKeys() {
        assertTrue(RemoteKey.isPlayPause(KeyEvent.KEYCODE_DPAD_CENTER));
        assertTrue(RemoteKey.isPlayPause(KeyEvent.KEYCODE_ENTER));
        assertTrue(RemoteKey.isPlayPause(KeyEvent.KEYCODE_SPACE));
        assertTrue(RemoteKey.isPlayPause(KeyEvent.KEYCODE_NUMPAD_ENTER));
        assertTrue(RemoteKey.isPlayPause(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        assertTrue(RemoteKey.isPlayPause(KeyEvent.KEYCODE_MEDIA_PLAY));
        assertTrue(RemoteKey.isPlayPause(KeyEvent.KEYCODE_MEDIA_PAUSE));
        assertTrue(RemoteKey.isPlayPause(KeyEvent.KEYCODE_HEADSETHOOK));
        assertFalse(RemoteKey.isPlayPause(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertTrue(RemoteKey.isNext(KeyEvent.KEYCODE_MEDIA_NEXT));
        assertTrue(RemoteKey.isPrevious(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        assertFalse(RemoteKey.isNext(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD));
    }

    @Test
    public void mediaTransportDoesNotCaptureDpadNavigation() {
        assertTrue(RemoteKey.isMediaTransport(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD));
        assertTrue(RemoteKey.isMediaTransport(KeyEvent.KEYCODE_MEDIA_REWIND));
        assertTrue(RemoteKey.isMediaTransport(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        assertTrue(RemoteKey.isMediaTransport(KeyEvent.KEYCODE_MEDIA_NEXT));
        assertTrue(RemoteKey.isMediaTransport(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        assertFalse(RemoteKey.isMediaTransport(KeyEvent.KEYCODE_DPAD_LEFT));
        assertFalse(RemoteKey.isMediaTransport(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertFalse(RemoteKey.isMediaTransport(KeyEvent.KEYCODE_DPAD_CENTER));
    }

    @Test
    public void classifiesCenterKeysAndDelegatesToFocusedClickable() {
        assertTrue(RemoteKey.isCenterKey(KeyEvent.KEYCODE_DPAD_CENTER));
        assertTrue(RemoteKey.isCenterKey(KeyEvent.KEYCODE_ENTER));
        assertTrue(RemoteKey.isCenterKey(KeyEvent.KEYCODE_NUMPAD_ENTER));
        assertTrue(RemoteKey.isCenterKey(KeyEvent.KEYCODE_SPACE));
        assertFalse(RemoteKey.isCenterKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        assertTrue(RemoteKey.isMediaPlayPause(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
        assertTrue(RemoteKey.isMediaPlayPause(KeyEvent.KEYCODE_MEDIA_PLAY));
        assertFalse(RemoteKey.isMediaPlayPause(KeyEvent.KEYCODE_DPAD_CENTER));
        assertTrue(RemoteKey.isControlReveal(KeyEvent.KEYCODE_DPAD_UP));
        assertTrue(RemoteKey.isControlReveal(KeyEvent.KEYCODE_DPAD_DOWN));
        assertTrue(RemoteKey.isControlReveal(KeyEvent.KEYCODE_MENU));
        assertFalse(RemoteKey.isControlReveal(KeyEvent.KEYCODE_DPAD_LEFT));
        assertFalse(RemoteKey.isControlReveal(KeyEvent.KEYCODE_DPAD_CENTER));

        // 非全屏且焦点在可点击控件（如 app:id/video）时必须放行点击/最大化逻辑
        assertFalse(RemoteKey.shouldHandleCenter(false, true));
        // 非全屏且没有可点击焦点时退化为播放/暂停
        assertTrue(RemoteKey.shouldHandleCenter(false, false));
        // 全屏且控制条隐藏时保持原有播放/暂停控制，即使焦点在视频容器上
        assertTrue(RemoteKey.shouldHandleCenter(true, true));
        assertTrue(RemoteKey.shouldHandleCenter(true, false));
    }

    @Test
    public void accumulatesRepeatedSeekAndConsumesOnRelease() {
        RemoteKey.SeekAccumulator seek = new RemoteKey.SeekAccumulator();
        assertTrue(seek.isEmpty());
        assertEquals(10000, seek.step(1, Constant.INTERVAL_SEEK));
        assertEquals(20000, seek.step(1, Constant.INTERVAL_SEEK));
        assertEquals(30000, seek.step(1, Constant.INTERVAL_SEEK));
        assertFalse(seek.isEmpty());
        assertEquals(30000, seek.take());
        assertTrue(seek.isEmpty());
        assertEquals(0, seek.take());

        assertEquals(-10000, seek.step(-1, Constant.INTERVAL_SEEK));
        assertEquals(-20000, seek.step(-1, Constant.INTERVAL_SEEK));
        seek.reset();
        assertTrue(seek.isEmpty());
        assertEquals(0, seek.take());
    }
}
