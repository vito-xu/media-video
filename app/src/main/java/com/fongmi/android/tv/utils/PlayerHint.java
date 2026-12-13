package com.fongmi.android.tv.utils;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * 播放页视图级提示条。
 *
 * <p>播放页起播/切全屏时，Toast 可能被窗口转场吞掉或被视频层压住，历史回退提示
 * 改挂到 Activity 内容根布局上：普通 View，不抢遥控焦点，随 Activity 一起显示，
 * 几秒后自动隐藏。</p>
 */
public class PlayerHint {

    private static final long DURATION = 4000;
    private final Activity activity;
    private TextView view;
    private final Runnable hide = () -> {
        if (view != null) view.setVisibility(View.GONE);
    };

    private PlayerHint(Activity activity) {
        this.activity = activity;
    }

    public static PlayerHint create(Activity activity) {
        return new PlayerHint(activity);
    }

    public void show(CharSequence text) {
        if (TextUtils.isEmpty(text) || activity.isFinishing() || activity.isDestroyed()) return;
        ViewGroup content = (ViewGroup) activity.findViewById(android.R.id.content);
        if (content == null) return;
        TextView hint = ensure(content);
        hint.removeCallbacks(hide);
        hint.setText(text);
        hint.setVisibility(View.VISIBLE);
        hint.bringToFront();
        hint.postDelayed(hide, DURATION);
        Log.d("PlayerHint", "show: " + text);
    }

    private TextView ensure(ViewGroup content) {
        if (view != null) return view;
        TextView hint = new TextView(activity);
        hint.setTextColor(Color.WHITE);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(16), dp(10), dp(16), dp(10));
        hint.setBackground(background());
        hint.setElevation(dp(8));
        hint.setVisibility(View.GONE);
        // 电视端遥控焦点不能被提示条截走
        hint.setFocusable(false);
        hint.setFocusableInTouchMode(false);
        hint.setClickable(false);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.topMargin = dp(80);
        content.addView(hint, params);
        view = hint;
        return hint;
    }

    private GradientDrawable background() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(0xCC000000);
        drawable.setCornerRadius(dp(8));
        return drawable;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, activity.getResources().getDisplayMetrics()));
    }
}
