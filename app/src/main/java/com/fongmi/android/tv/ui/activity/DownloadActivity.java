package com.fongmi.android.tv.ui.activity;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.media3.exoplayer.offline.Download;
import androidx.media3.exoplayer.offline.DownloadManager;
import androidx.media3.exoplayer.offline.DownloadService;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.player.download.DownloadUtil;
import com.fongmi.android.tv.player.download.FongmiDownloadService;
import com.fongmi.android.tv.ui.adapter.DownloadAdapter;

import java.util.List;

/**
 * 下载管理页：展示下载列表与进度，支持全部暂停/继续、长按删除。
 * 已下载内容与播放共用缓存，回到详情页选集播放即可命中（离线可用）。
 */
public class DownloadActivity extends AppCompatActivity {

    private DownloadAdapter adapter;
    private TextView empty;

    private final DownloadManager.Listener listener = new DownloadManager.Listener() {

        @Override
        public void onDownloadChanged(DownloadManager manager, Download download, @Nullable Exception finalException) {
            runOnUiThread(DownloadActivity.this::refresh);
        }

        @Override
        public void onDownloadRemoved(DownloadManager manager, Download download) {
            runOnUiThread(DownloadActivity.this::refresh);
        }
    };

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_download);
        empty = findViewById(R.id.empty);
        RecyclerView list = findViewById(R.id.list);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(adapter = new DownloadAdapter(this::onDelete));
        findViewById(R.id.pause).setOnClickListener(v -> DownloadService.sendPauseDownloads(this, FongmiDownloadService.class, true));
        findViewById(R.id.resume).setOnClickListener(v -> DownloadService.sendResumeDownloads(this, FongmiDownloadService.class, true));
    }

    @Override
    protected void onStart() {
        super.onStart();
        DownloadUtil.getManager().addListener(listener);
        refresh();
    }

    @Override
    protected void onStop() {
        super.onStop();
        DownloadUtil.getManager().removeListener(listener);
    }

    private void refresh() {
        List<Download> items = DownloadUtil.list();
        adapter.setItems(items);
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void onDelete(Download download) {
        DownloadService.sendRemoveDownload(this, FongmiDownloadService.class, download.request.id, true);
    }
}
