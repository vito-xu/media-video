package com.fongmi.android.tv.player.exo;

import androidx.media3.common.C;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.cache.Cache;
import androidx.media3.datasource.cache.CacheKeyFactory;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 下载与播放共用的缓存 key 规则。
 *
 * <p>HLS 的 DownloadRequest 不允许设置 customCacheKey，播放端 HLS 也不会把
 * MediaItem.customCacheKey 传给清单/分片请求，所以此前 HLS 实际一直使用“完整 URL”
 * 作为 key，带 token/expires 或重定向后带 query 的地址很容易与下载时写入的 key 对不上。
 *
 * <p>这里只剔除易变鉴权参数白名单，其余 query 原样保留；回环地址、proxy 形态以及
 * 含 url/do/path/file 等身份参数的 URL 一律不归一化，宁可 miss 也不能把不同内容映射到
 * 同一 key。播放端优先使用稳定 key，查不到时回退旧完整 URL key，以兼容修复前已经下载
 * 的数据。旧完整 URL key 在删除时可能成为孤儿，由 SimpleCache 的 LRU 兜底，未发布不迁移。
 */
public final class CacheKeys {

    /** 无条件剔除的易变鉴权参数（大小写不敏感）。 */
    private static final Set<String> VOLATILE = new HashSet<>(Arrays.asList(
            "token", "expires", "sign", "signature", "auth", "auth_key",
            "wssecret", "wstime", "hdntl"));

    /**
     * 短名参数也可能是业务身份（例如 ?ac=detail&t=5&id=9 的 t=5），
     * 只有值是全数字且长度 >= 10（秒/毫秒/yyyyMMddHHmmss）才按易变时间戳剔除。
     */
    private static final Set<String> SHORT_VOLATILE = new HashSet<>(Arrays.asList(
            "e", "t", "ts", "time"));

    /** query 中出现这些参数说明 URL 本身是内容标识，不能做归一化。 */
    private static final Set<String> IDENTITY = new HashSet<>(Arrays.asList(
            "url", "do", "path", "file"));

    /** 下载端固定写入归一化后的稳定 key。 */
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

    /**
     * 返回可安全复用的缓存 key。无法确定安全时返回完整 URL（失败方向是 miss，
     * 不是把不同内容合并到同一 key）。
     */
    public static String stable(String url) {
        if (url == null || url.isEmpty()) return "";
        // 拼接源 mediaId（*** / |||）不是普通 URL，显式短路，避免依赖 URI 解析失败。
        if (url.contains("***") || url.contains("|||")) return url;
        int hash = url.indexOf('#');
        String fragment = hash >= 0 ? url.substring(hash) : "";
        String withoutFragment = hash >= 0 ? url.substring(0, hash) : url;
        int queryStart = withoutFragment.indexOf('?');
        if (queryStart <= 0) return url;

        String base = withoutFragment.substring(0, queryStart);
        String query = withoutFragment.substring(queryStart + 1);
        if (!safeToNormalize(withoutFragment, base, query)) return url;

        StringBuilder kept = new StringBuilder();
        boolean removed = false;
        int start = 0;
        while (start <= query.length()) {
            int end = query.indexOf('&', start);
            if (end < 0) end = query.length();
            String pair = query.substring(start, end);
            if (!pair.isEmpty()) {
                int equals = pair.indexOf('=');
                String rawKey = equals < 0 ? pair : pair.substring(0, equals);
                String rawValue = equals < 0 ? "" : pair.substring(equals + 1);
                if (isVolatile(decodeKey(rawKey), decodeKey(rawValue))) {
                    removed = true;
                } else {
                    if (kept.length() > 0) kept.append('&');
                    kept.append(pair);
                }
            }
            if (end == query.length()) break;
            start = end + 1;
        }

        if (!removed) return url;
        if (kept.length() == 0) return base + fragment;
        return base + "?" + kept + fragment;
    }

    /**
     * 只对普通 http(s) URL 做参数级归一化；回环、proxy 形态和身份型 query
     * 一律保留完整 URL。
     */
    private static boolean safeToNormalize(String withoutFragment, String base, String query) {
        // 旧式分号分隔 query 不常见；无法可靠判断时保留完整 URL，避免误删身份参数。
        if (query.indexOf(';') >= 0) return false;
        URI uri;
        try {
            uri = new URI(withoutFragment);
        } catch (Throwable ignored) {
            return false;
        }
        String scheme = uri.getScheme();
        if (scheme != null && "proxy".equalsIgnoreCase(scheme)) return false;

        String host = uri.getHost();
        if (host != null) {
            String h = host.toLowerCase(Locale.ROOT);
            if (h.startsWith("localhost") || h.equals("127.0.0.1") || h.equals("::1")
                    || h.equals("[::1]") || h.startsWith("127.")) return false;
        }
        String authority = uri.getRawAuthority();
        if (authority != null) {
            String a = authority.toLowerCase(Locale.ROOT);
            if (a.startsWith("localhost") || a.startsWith("127.") || a.startsWith("[::1]") || a.startsWith("::1")) return false;
        }

        String path = uri.getRawPath();
        if (path != null && path.toLowerCase(Locale.ROOT).contains("proxy")) return false;
        if (base.toLowerCase(Locale.ROOT).contains("/proxy")) return false;

        int start = 0;
        while (start <= query.length()) {
            int end = query.indexOf('&', start);
            if (end < 0) end = query.length();
            String pair = query.substring(start, end);
            if (!pair.isEmpty()) {
                int equals = pair.indexOf('=');
                String rawKey = equals < 0 ? pair : pair.substring(0, equals);
                if (IDENTITY.contains(decodeKey(rawKey).toLowerCase(Locale.ROOT))) return false;
            }
            if (end == query.length()) break;
            start = end + 1;
        }
        return true;
    }

    private static String decodeKey(String key) {
        try {
            return URLDecoder.decode(key, StandardCharsets.UTF_8.name());
        } catch (Throwable ignored) {
            return key;
        }
    }

    private static boolean isVolatile(String key, String value) {
        String k = key.toLowerCase(Locale.ROOT);
        if (VOLATILE.contains(k)) return true;
        return SHORT_VOLATILE.contains(k) && isLongNumeric(value);
    }

    /** 至少 10 位纯数字才视为秒/毫秒/yyyyMMddHHmmss 时间戳。 */
    private static boolean isLongNumeric(String value) {
        if (value == null || value.length() < 10) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') return false;
        }
        return true;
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
