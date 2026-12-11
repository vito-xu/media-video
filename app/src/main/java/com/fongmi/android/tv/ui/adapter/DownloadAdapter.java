package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.media3.exoplayer.offline.Download;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;

import java.util.ArrayList;
import java.util.List;

public class DownloadAdapter extends RecyclerView.Adapter<DownloadAdapter.ViewHolder> {

    public interface OnLongClickListener {

        void onLongClick(Download download);
    }

    private final List<Download> items = new ArrayList<>();
    private final OnLongClickListener listener;

    public DownloadAdapter(OnLongClickListener listener) {
        this.listener = listener;
    }

    public void setItems(List<Download> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_download, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final TextView name;
        private final TextView status;
        private final ProgressBar progress;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.name);
            status = itemView.findViewById(R.id.status);
            progress = itemView.findViewById(R.id.progress);
            itemView.setOnLongClickListener(v -> {
                int p = getBindingAdapterPosition();
                if (p != RecyclerView.NO_POSITION && listener != null) listener.onLongClick(items.get(p));
                return true;
            });
        }

        public void bind(Download download) {
            String uri = download.request.uri.toString();
            name.setText(uri.substring(uri.lastIndexOf('/') + 1));
            int percent = (int) download.getPercentDownloaded();
            progress.setProgress(percent);
            status.setText(stateText(download.state) + "  " + percent + "%");
        }
    }

    private String stateText(int state) {
        switch (state) {
            case Download.STATE_QUEUED:
                return "排队中";
            case Download.STATE_DOWNLOADING:
                return "下载中";
            case Download.STATE_COMPLETED:
                return "已完成";
            case Download.STATE_FAILED:
                return "失败";
            case Download.STATE_STOPPED:
                return "已停止";
            case Download.STATE_RESTARTING:
                return "重试中";
            default:
                return "";
        }
    }
}
