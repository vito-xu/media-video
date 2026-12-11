package com.fongmi.android.tv.player.download;

import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.Nullable;
import androidx.media3.common.MimeTypes;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadCursor;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.offline.DownloadService;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Setting;
import com.fongmi.android.tv.player.exo.CacheManager;
import com.github.catvod.net.OkHttp;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 离线下载管理器（单例）。与播放端共用同一个 SimpleCache 与 OkHttp，
 * 保证「下载的内容」在播放时能命中缓存，实现离线/快速播放。
 */
public class DownloadUtil {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static volatile DownloadManager manager;

    public static DownloadManager getManager() {
        if (manager == null) synchronized (DownloadUtil.class) {
            if (manager == null) manager = create();
        }
        return manager;
    }

    private static DownloadManager create() {
        OkHttpDataSource.Factory http = new OkHttpDataSource.Factory(OkHttp.client());
        String ua = Setting.getUa();
        if (!TextUtils.isEmpty(ua)) http.setDefaultRequestProperties(Collections.singletonMap("User-Agent", ua));
        // 与播放共用同一个 SimpleCache 实例（CacheManager 单例），否则会因目录被双开而崩溃
        return new DownloadManager(App.get(), new StandaloneDatabaseProvider(App.get()), CacheManager.get().getCache(), http, EXECUTOR);
    }

    /** 缓存 key：去掉时效 query，与 MediaSourceFactory 保持一致，确保下载与播放命中同一份数据 */
    public static String cacheKey(String url) {
        return url != null && url.contains("?") ? url.substring(0, url.indexOf('?')) : url;
    }

    @Nullable
    private static String mimeType(String url) {
        return url != null && url.contains(".m3u8") ? MimeTypes.APPLICATION_M3U8 : null;
    }

    /** 添加下载任务（通过 DownloadService 启动前台服务驱动下载） */
    public static void download(String url) {
        if (TextUtils.isEmpty(url) || !url.startsWith("http")) return;
        String key = cacheKey(url);
        String mime = mimeType(url);
        DownloadRequest.Builder builder = new DownloadRequest.Builder(key, Uri.parse(url));
        if (mime != null) {
            // HLS/DASH 类型禁止自定义 cache key（分片 key 由内容自身决定），否则会抛 IllegalArgumentException
            builder.setMimeType(mime);
        } else {
            // 普通直链（mp4/flv）用去 query 的稳定 key，与播放端保持一致以便命中缓存
            builder.setCustomCacheKey(key);
        }
        DownloadService.sendAddDownload(App.get(), FongmiDownloadService.class, builder.build(), true);
    }

    public static List<Download> list() {
        List<Download> result = new ArrayList<>();
        DownloadCursor cursor = null;
        try {
            cursor = getManager().getDownloadIndex().getDownloads();
            while (cursor.moveToNext()) result.add(cursor.getDownload());
        } catch (IOException ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return result;
    }
}
