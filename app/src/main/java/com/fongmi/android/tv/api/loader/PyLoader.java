package com.fongmi.android.tv.api.loader;

import android.content.Context;

import com.fongmi.android.tv.App;
import com.github.catvod.crawler.Spider;
import com.github.catvod.crawler.SpiderNull;
import com.orhanobut.logger.Logger;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class PyLoader {

    private static final String TAG = "PyLoader";

    private final ConcurrentHashMap<String, Spider> spiders;
    private Object loader;
    private String recent;

    public PyLoader() {
        spiders = new ConcurrentHashMap<>();
        init();
    }

    public void clear() {
        for (Spider spider : spiders.values()) App.execute(spider::destroy);
        spiders.clear();
    }

    public void setRecent(String recent) {
        this.recent = recent;
    }

    private void init() {
        try {
            loader = Class.forName("com.fongmi.chaquo.Loader").newInstance();
        } catch (Throwable e) {
            // java flavor 不含 chaquo 模块时会失败；保留完整堆栈便于定位，不改变原有行为
            Logger.t(TAG).e(e, "Python 运行时初始化失败");
        }
    }

    public Spider getSpider(String key, String api, String ext) {
        try {
            if (spiders.containsKey(key)) return spiders.get(key);
            Method method = loader.getClass().getMethod("spider", Context.class, String.class);
            Spider spider = (Spider) method.invoke(loader, App.get(), api);
            spider.init(App.get(), ext);
            spiders.put(key, spider);
            return spider;
        } catch (Throwable e) {
            Logger.t(TAG).e(e, "加载 Python 爬虫失败：%s", api);
            return new SpiderNull();
        }
    }

    public Object[] proxyInvoke(Map<String, String> params) {
        try {
            Spider spider = params.containsKey("siteKey") ? BaseLoader.get().getSpider(params) : (recent == null ? null : spiders.get(recent));
            if (spider == null) {
                Logger.t(TAG).e("找不到 Python 爬虫，无法处理 proxy 请求：%s", params);
                return null;
            }
            return spider.proxyLocal(params);
        } catch (Throwable e) {
            Logger.t(TAG).e(e, "处理 Python proxy 请求失败");
            return null;
        }
    }
}
