package com.fongmi.android.tv.player.exo;

import androidx.media3.common.C;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheKeyFactory;

/**
 * 下载与播放共用的缓存 key 规则。
 *
 * <p>HLS 的 DownloadRequest 不允许设置 customCacheKey，播放端 HLS 也不会把
 * MediaItem.customCacheKey 传给清单/分片请求，所以此前 HLS 实际一直使用“完整 URL”
 * 作为 key，带 token/expires 或重定向后带 query 的地址很容易与下载时写入的 key 对不上。
 * 这里统一把 URL query 去掉后再作为 key，并让播放端优先使用新 key、查不到时回退旧 key，
 * 以兼容修复前已经下载的数据。</p>
 */
public final class CacheKeys {

    /** 下载端固定写入去掉 query 的稳定 key。 */
    public static final CacheKeyFactory DOWNLOAD = CacheKeys::downloadKey;

    private CacheKeys() {
    }

    /** 播放端优先用稳定 key，找不到时回退旧版完整 URL key，兼容历史下载。 */
    public static CacheKeyFactory playback(Cache cache) {
        return spec -> {
            if (spec.key != null) return spec.key;
            String full = spec.uri.toString();
            String stable = stable(full);
            if (stable.equals(full)) return full;
            if (has(cache, stable)) return stable;
            if (has(cache, full)) return full;
            return stable;
        };
    }

    public static String stable(String url) {
        if (url == null) return "";
        int query = url.indexOf('?');
        return query > 0 ? url.substring(0, query) : url;
    }

    private static String downloadKey(DataSpec spec) {
        if (spec.key != null) return spec.key;
        return stable(spec.uri.toString());
    }

    private static boolean has(Cache cache, String key) {
        try {
            return cache.getCachedBytes(key, 0, C.LENGTH_UNSET) > 0;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
