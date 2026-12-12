package com.fongmi.android.tv.player.download;

import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MimeTypes;
import androidx.media3.database.StandaloneDatabaseProvider;
import androidx.media3.datasource.cache.CacheDataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.offline.DefaultDownloadIndex;
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadCursor;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadRequest;
import androidx.media3.exoplayer.offline.DownloadService;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Setting;
import com.fongmi.android.tv.player.exo.CacheKeys;
import com.fongmi.android.tv.player.exo.CacheManager;
import com.github.catvod.net.OkHttp;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
        // 与播放共用同一个 SimpleCache 实例（CacheManager 单例），否则会因目录被双开而崩溃。
        // 下载端统一使用去掉 query 的稳定 cache key；HLS 的清单/分片也走同一规则。
        CacheDataSource.Factory cacheFactory = new CacheDataSource.Factory()
                .setCache(CacheManager.get().getCache())
                .setUpstreamDataSourceFactory(http)
                .setCacheKeyFactory(CacheKeys.DOWNLOAD);
        DefaultDownloaderFactory downloaderFactory = new DefaultDownloaderFactory(cacheFactory, EXECUTOR);
        return new DownloadManager(App.get(), new DefaultDownloadIndex(new StandaloneDatabaseProvider(App.get())), downloaderFactory);
    }

    /** 缓存 key：去掉时效 query，与 MediaSourceFactory 保持一致，确保下载与播放命中同一份数据 */
    public static String cacheKey(String url) {
        return url != null && url.contains("?") ? url.substring(0, url.indexOf('?')) : url;
    }

    @Nullable
    private static String mimeType(String url) {
        return url != null && url.contains(".m3u8") ? MimeTypes.APPLICATION_M3U8 : null;
    }

    /** 兼容旧调用：没有展示元数据时只记录下载地址 */
    public static void download(String url) {
        download(url, null, null, -1, null, null);
    }

    /**
     * 添加下载任务（通过 DownloadService 启动前台服务驱动下载）。
     * 片名/集数/海报/清晰度写入 DownloadRequest.data，供下载列表离线展示。
     */
    public static void download(String url, @Nullable String name, @Nullable String episode, int number, @Nullable String pic, @Nullable String quality) {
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
        builder.setData(new Meta(name, episode, number, pic, quality).toBytes());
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
        // 索引里的进度每 5 秒才落库；用内存中的当前下载覆盖，保证界面每秒刷新到最新字节数
        List<Download> current = getManager().getCurrentDownloads();
        for (int i = 0; i < result.size(); i++) {
            for (Download download : current) {
                if (download.request.id.equals(result.get(i).request.id)) {
                    result.set(i, download);
                    break;
                }
            }
        }
        return result;
    }

    /**
     * 下载项的展示元数据，随 DownloadRequest.data 一起持久化。
     * 旧版本下载没有该数据，读取时返回空对象，由界面做兜底。
     */
    public static class Meta {

        public String name;
        public String episode;
        public int number;
        public String pic;
        public String quality;

        public Meta() {
            this.number = -1;
        }

        public Meta(@Nullable String name, @Nullable String episode, int number, @Nullable String pic, @Nullable String quality) {
            this.name = name;
            this.episode = episode;
            this.number = number;
            this.pic = pic;
            this.quality = quality;
        }

        public byte[] toBytes() {
            return App.gson().toJson(this).getBytes(StandardCharsets.UTF_8);
        }

        @NonNull
        public static Meta from(@Nullable DownloadRequest request) {
            if (request == null || request.data == null || request.data.length == 0) return new Meta();
            try {
                Meta meta = App.gson().fromJson(new String(request.data, StandardCharsets.UTF_8), Meta.class);
                return meta == null ? new Meta() : meta;
            } catch (Throwable ignored) {
                return new Meta();
            }
        }
    }
}
