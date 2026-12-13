package com.fongmi.chaquo;

import android.content.Context;

import androidx.annotation.Keep;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import com.github.catvod.utils.Path;

public class Loader {

    private PyObject app;

    @Keep
    private void init(Context context) {
        try {
            if (!Python.isStarted()) Python.start(new AndroidPlatform(context));
            app = Python.getInstance().getModule("app");
        } catch (Throwable e) {
            // 把启动失败原因带出去，交由 PyLoader 记录完整诊断日志
            throw new IllegalStateException("Python 运行时启动失败", e);
        }
    }

    @Keep
    public Spider spider(Context context, String api) {
        if (app == null) init(context);
        PyObject obj = app.callAttr("spider", Path.py().getAbsolutePath(), api);
        return new Spider(app, obj, api);
    }
}
