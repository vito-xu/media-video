package com.fongmi.android.tv.ui.activity;

import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadService;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.player.download.DownloadUtil;
import com.fongmi.android.tv.player.download.FongmiDownloadService;
import com.fongmi.android.tv.ui.adapter.DownloadAdapter;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.Util;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;

/**
 * 下载管理页：展示下载列表与实时进度，支持单条暂停/继续/播放/重试、
 * 全部暂停/继续、清空与长按底部菜单。布局按 mobile / leanback 两套资源适配。
 */
public class DownloadActivity extends BaseActivity {

    /** 用户主动暂停单条下载时使用的 stopReason（0 为未暂停） */
    private static final int STOP_REASON_USER = 1;
    private static final long PROGRESS_INTERVAL = 1000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private View content;

    private final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            syncProgress();
            handler.postDelayed(this, PROGRESS_INTERVAL);
        }
    };

    private final DownloadManager.Listener listener = new DownloadManager.Listener() {

        @Override
        public void onDownloadChanged(DownloadManager manager, Download download, @Nullable Exception finalException) {
            runOnUiThread(() -> {
                adapter.update(download, finalException);
                refreshState();
            });
        }

        @Override
        public void onDownloadRemoved(DownloadManager manager, Download download) {
            runOnUiThread(() -> {
                adapter.remove(download.request.id);
                refreshState();
            });
        }
    };

    private DownloadAdapter adapter;
    private RecyclerView list;
    private View empty;
    private ImageView pause;
    private ImageView clear;

    @NonNull
    @Override
    protected ViewBinding getBinding() {
        if (content == null) content = getLayoutInflater().inflate(R.layout.activity_download, null, false);
        return new ViewBinding() {
            @NonNull
            @Override
            public View getRoot() {
                return content;
            }
        };
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        pause = findViewById(R.id.pause);
        clear = findViewById(R.id.clear);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setItemAnimator(null);
        list.setAdapter(adapter = new DownloadAdapter(list, new DownloadAdapter.Listener() {
            @Override
            public void onItemClick(Download download) {
                onDownloadClick(download);
            }

            @Override
            public void onItemLongClick(Download download) {
                showMenu(download);
            }
        }));
        pause.setOnClickListener(v -> toggleAll());
        clear.setOnClickListener(v -> confirmClearAll());
    }

    @Override
    protected void onStart() {
        super.onStart();
        DownloadUtil.getManager().addListener(listener);
        refreshAll();
        handler.removeCallbacks(progressTick);
        handler.post(progressTick);
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacks(progressTick);
        DownloadUtil.getManager().removeListener(listener);
    }

    private void refreshAll() {
        adapter.setItems(DownloadUtil.list());
        refreshState();
        focusFirstOnTv();
    }

    /** 每秒按 position 局部刷新进度，不做全量 notifyDataSetChanged */
    private void syncProgress() {
        adapter.updateAll(DownloadUtil.list());
        refreshState();
    }

    private void refreshState() {
        empty.setVisibility(adapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
        boolean active = hasActive();
        pause.setImageResource(active ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
        pause.setContentDescription(getString(active ? R.string.download_pause : R.string.download_resume));
    }

    private boolean hasActive() {
        for (Download download : adapter.getItems()) {
            if (isActive(download.state)) return true;
        }
        return false;
    }

    private boolean isActive(int state) {
        return state == Download.STATE_QUEUED || state == Download.STATE_DOWNLOADING || state == Download.STATE_RESTARTING;
    }

    private void toggleAll() {
        if (hasActive()) {
            DownloadService.sendSetStopReason(this, FongmiDownloadService.class, null, STOP_REASON_USER, true);
        } else {
            DownloadService.sendSetStopReason(this, FongmiDownloadService.class, null, Download.STOP_REASON_NONE, true);
            DownloadService.sendResumeDownloads(this, FongmiDownloadService.class, true);
        }
    }

    private void onDownloadClick(Download download) {
        switch (download.state) {
            case Download.STATE_DOWNLOADING:
            case Download.STATE_QUEUED:
            case Download.STATE_RESTARTING:
                pauseOne(download);
                break;
            case Download.STATE_STOPPED:
                resumeOne(download);
                break;
            case Download.STATE_COMPLETED:
                play(download);
                break;
            case Download.STATE_FAILED:
                retry(download);
                break;
            case Download.STATE_REMOVING:
                break;
        }
    }

    private void pauseOne(Download download) {
        DownloadService.sendSetStopReason(this, FongmiDownloadService.class, download.request.id, STOP_REASON_USER, true);
    }

    private void resumeOne(Download download) {
        DownloadService.sendSetStopReason(this, FongmiDownloadService.class, download.request.id, Download.STOP_REASON_NONE, true);
    }

    private void retry(Download download) {
        DownloadService.sendAddDownload(this, FongmiDownloadService.class, download.request, true);
    }

    /** 已下载项用原地址播放；播放端与下载共用 SimpleCache，离线可命中 */
    private void play(Download download) {
        try {
            VideoActivity.start(this, download.request.uri.toString());
        } catch (Throwable ignored) {
        }
    }

    private void confirmClearAll() {
        if (adapter.getItemCount() == 0) return;
        confirm(getString(R.string.download_clear_title), getString(R.string.download_clear_message), () ->
                DownloadService.sendRemoveAllDownloads(this, FongmiDownloadService.class, true));
    }

    private void confirmDelete(Download download) {
        confirm(getString(R.string.download_delete_title), getString(R.string.download_delete_message, displayName(download)), () ->
                DownloadService.sendRemoveDownload(this, FongmiDownloadService.class, download.request.id, true));
    }

    private String displayName(Download download) {
        DownloadUtil.Meta meta = DownloadUtil.Meta.from(download.request);
        String name = TextUtils.isEmpty(meta.name) ? getString(R.string.download_unknown_title) : meta.name;
        String episode = meta.number > 0 ? getString(R.string.download_episode, meta.number) : meta.episode;
        return TextUtils.isEmpty(episode) ? name : name + " · " + episode;
    }

    private void showMenu(Download download) {
        if (download.state == Download.STATE_REMOVING) return;
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(8), 0, dp(8));

        TextView title = textView(getString(R.string.download_menu_title), 16, textPrimary());
        title.setPadding(dp(24), dp(16), dp(24), dp(8));
        content.addView(title);
        content.addView(row(dialog, getString(R.string.download_menu_delete), ColorStateList.valueOf(ContextCompat.getColor(this, R.color.download_failed)), () -> confirmDelete(download)));
        content.addView(row(dialog, getString(R.string.download_menu_retry), textPrimary(), () -> retry(download)));

        dialog.setContentView(content);
        dialog.show();
        com.fongmi.android.tv.utils.FocusUtil.install(dialog);
        expandSheet(dialog);
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child.isFocusable()) {
                child.post(child::requestFocus);
                break;
            }
        }
    }

    private void confirm(String titleText, String messageText, Runnable onConfirm) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(20), dp(24), dp(16));

        TextView title = textView(titleText, 16, textPrimary());
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        content.addView(title);

        TextView message = textView(messageText, 14, secondaryText());
        message.setPadding(0, dp(12), 0, dp(20));
        content.addView(message);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        TextView cancel = action(getString(R.string.dialog_negative), textPrimary(), () -> dialog.dismiss());
        TextView ok = action(getString(R.string.download_menu_delete), ColorStateList.valueOf(ContextCompat.getColor(this, R.color.download_failed)), () -> {
            dialog.dismiss();
            onConfirm.run();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        actions.addView(cancel, params);
        actions.addView(ok, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        content.addView(actions);

        dialog.setContentView(content);
        dialog.show();
        com.fongmi.android.tv.utils.FocusUtil.install(dialog);
        expandSheet(dialog);
        cancel.post(cancel::requestFocus);
    }

    /** 长按菜单/确认弹窗在平板/TV 大屏强制展开，避免操作按钮被截断（D3 删除入口可用性）。 */
    private void expandSheet(BottomSheetDialog dialog) {
        FrameLayout sheet = dialog.findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet == null) return;
        BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(sheet);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        behavior.setSkipCollapsed(true);
    }

    private TextView row(BottomSheetDialog dialog, String text, ColorStateList color, Runnable action) {
        TextView view = textView(text, 16, color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(24), dp(16), dp(24), dp(16));
        view.setBackground(selectableBackground());
        view.setFocusable(true);
        view.setOnClickListener(v -> {
            dialog.dismiss();
            action.run();
        });
        return view;
    }

    private TextView action(String text, ColorStateList color, Runnable action) {
        TextView view = textView(text, 15, color);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(16), dp(14), dp(16), dp(14));
        view.setBackground(selectableBackground());
        view.setFocusable(true);
        view.setOnClickListener(v -> action.run());
        return view;
    }

    private TextView textView(String text, int size, ColorStateList color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private ColorStateList textPrimary() {
        TypedArray array = getTheme().obtainStyledAttributes(new int[]{android.R.attr.textColorPrimary});
        try {
            ColorStateList colors = array.getColorStateList(0);
            return colors == null ? ColorStateList.valueOf(Color.WHITE) : colors;
        } finally {
            array.recycle();
        }
    }

    private ColorStateList secondaryText() {
        TypedArray array = getTheme().obtainStyledAttributes(new int[]{android.R.attr.textColorSecondary});
        try {
            ColorStateList colors = array.getColorStateList(0);
            return colors == null ? textPrimary() : colors;
        } finally {
            array.recycle();
        }
    }

    private Drawable selectableBackground() {
        TypedArray array = getTheme().obtainStyledAttributes(new int[]{android.R.attr.selectableItemBackground});
        try {
            return array.getDrawable(0);
        } finally {
            array.recycle();
        }
    }

    private int dp(int value) {
        return ResUtil.dp2px(value);
    }

    private void focusFirstOnTv() {
        if (!isTv() || list.hasFocus()) return;
        list.post(() -> {
            if (list.getChildCount() > 0) list.getChildAt(0).requestFocus();
            else list.requestFocus();
        });
    }

    private boolean isTv() {
        return Util.isTvBox() || getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK);
    }
}
