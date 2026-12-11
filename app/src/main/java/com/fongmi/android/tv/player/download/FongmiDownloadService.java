package com.fongmi.android.tv.player.download;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.Nullable;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadNotificationHelper;
import androidx.media3.exoplayer.offline.DownloadService;
import androidx.media3.exoplayer.scheduler.Scheduler;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.ui.activity.DownloadActivity;

import java.util.List;

/**
 * media3 离线下载前台服务。负责在后台执行下载并在通知栏显示进度。
 */
public class FongmiDownloadService extends DownloadService {

    public static final String CHANNEL_ID = "fongmi_download";
    private static DownloadNotificationHelper helper;

    public FongmiDownloadService() {
        // foregroundNotificationId, 更新间隔ms, channelId, 渠道名称资源, 渠道描述资源
        super(1001, 1000, CHANNEL_ID, R.string.download_channel_name, R.string.download_channel_description);
    }

    public static DownloadNotificationHelper helper(Context context) {
        if (helper == null) helper = new DownloadNotificationHelper(context.getApplicationContext(), CHANNEL_ID);
        return helper;
    }

    @Override
    protected DownloadManager getDownloadManager() {
        return DownloadUtil.getManager();
    }

    @Nullable
    @Override
    protected Scheduler getScheduler() {
        return null;
    }

    @Override
    protected Notification getForegroundNotification(List<Download> downloads, int notMetRequirements) {
        // 点击通知进入下载管理页
        Intent intent = new Intent(this, DownloadActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return helper(this).buildProgressNotification(this, R.drawable.ic_logo, pending, null, downloads, notMetRequirements);
    }
}
