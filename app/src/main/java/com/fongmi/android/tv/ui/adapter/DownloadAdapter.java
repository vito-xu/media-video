package com.fongmi.android.tv.ui.adapter;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.media3.exoplayer.offline.Download;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.player.download.DownloadUtil;
import com.fongmi.android.tv.utils.ImgUtil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class DownloadAdapter extends RecyclerView.Adapter<DownloadAdapter.ViewHolder> {

    public interface Listener {

        void onItemClick(Download download);

        void onItemLongClick(Download download);
    }

    private final List<Download> items = new ArrayList<>();
    private final Map<String, Long> lastBytes = new HashMap<>();
    private final Map<String, Long> lastTimes = new HashMap<>();
    private final Map<String, Long> speeds = new HashMap<>();
    private final Map<String, String> failures = new HashMap<>();
    private final Map<String, Long> removedAt = new HashMap<>();
    private final RecyclerView recycler;
    private final Listener listener;

    public DownloadAdapter(RecyclerView recycler, Listener listener) {
        this.recycler = recycler;
        this.listener = listener;
    }

    public List<Download> getItems() {
        return items;
    }

    public void setItems(List<Download> list) {
        List<Download> old = new ArrayList<>(items);
        DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return old.size();
            }

            @Override
            public int getNewListSize() {
                return list.size();
            }

            @Override
            public boolean areItemsTheSame(int oldPosition, int newPosition) {
                return old.get(oldPosition).request.id.equals(list.get(newPosition).request.id);
            }

            @Override
            public boolean areContentsTheSame(int oldPosition, int newPosition) {
                Download a = old.get(oldPosition);
                Download b = list.get(newPosition);
                return a.state == b.state && a.getBytesDownloaded() == b.getBytesDownloaded()
                        && a.contentLength == b.contentLength && a.stopReason == b.stopReason;
            }
        });
        items.clear();
        items.addAll(list);
        lastBytes.clear();
        lastTimes.clear();
        speeds.clear();
        removedAt.clear();
        diff.dispatchUpdatesTo(this);
    }

    /** 状态变化：按 id 更新对应行；可见时直接刷新视图，避免全量刷新抢焦点 */
    public void update(Download download, @Nullable Exception exception) {
        String id = download.request.id;
        if (isRemoved(id, download)) return;
        int index = indexOf(id);
        if (index < 0) {
            items.add(download);
            notifyItemInserted(items.size() - 1);
            return;
        }
        if (download.state == Download.STATE_FAILED && exception != null) {
            String message = exception.getMessage();
            failures.put(id, TextUtils.isEmpty(message) ? exception.getClass().getSimpleName() : message);
        } else if (download.state != Download.STATE_FAILED) {
            failures.remove(id);
        }
        boolean stateChanged = items.get(index).state != download.state;
        trackSpeed(download);
        items.set(index, download);
        ViewHolder holder = findHolder(index);
        if (holder != null) holder.bindState(download);
        else if (stateChanged) notifyItemChanged(index);
    }

    /**
     * 定时进度刷新：只替换已有 position 的数据并直接刷新可见行，
     * 不做 notifyDataSetChanged，电视上不会丢焦点。
     */
    public void updateAll(List<Download> list) {
        Set<String> ids = new HashSet<>();
        for (Download download : list) ids.add(download.request.id);
        for (int i = items.size() - 1; i >= 0; i--) {
            if (ids.contains(items.get(i).request.id)) continue;
            items.remove(i);
            notifyItemRemoved(i);
        }
        for (Download download : list) {
            String id = download.request.id;
            if (isRemoved(id, download)) continue;
            int index = indexOf(id);
            if (index < 0) {
                items.add(download);
                notifyItemInserted(items.size() - 1);
                continue;
            }
            if (download.state != Download.STATE_FAILED) failures.remove(id);
            boolean stateChanged = items.get(index).state != download.state;
            trackSpeed(download);
            items.set(index, download);
            ViewHolder holder = findHolder(index);
            if (holder != null) holder.bindState(download);
            else if (stateChanged) notifyItemChanged(index);
        }
    }

    public void remove(String id) {
        removedAt.put(id, System.currentTimeMillis());
        int index = indexOf(id);
        if (index < 0) return;
        items.remove(index);
        lastBytes.remove(id);
        lastTimes.remove(id);
        speeds.remove(id);
        failures.remove(id);
        notifyItemRemoved(index);
    }

    /**
     * 删除请求发出后，Media3 可能还会回传一次旧状态；只有 startTime 晚于删除时间的
     * 重新下载才允许重新出现在列表里。
     */
    private boolean isRemoved(String id, Download download) {
        Long at = removedAt.get(id);
        if (at == null) return false;
        if (download.startTimeMs > at) {
            removedAt.remove(id);
            return false;
        }
        return true;
    }

    private int indexOf(String id) {
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).request.id.equals(id)) return i;
        }
        return -1;
    }

    @Nullable
    private ViewHolder findHolder(int index) {
        RecyclerView.ViewHolder holder = recycler.findViewHolderForAdapterPosition(index);
        return holder instanceof ViewHolder ? (ViewHolder) holder : null;
    }

    /** 用字节差估算速度（Download 本身不提供速度字段），仅在下载中记录 */
    private void trackSpeed(Download download) {
        String id = download.request.id;
        if (download.state != Download.STATE_DOWNLOADING) {
            lastBytes.remove(id);
            lastTimes.remove(id);
            if (download.state != Download.STATE_QUEUED) speeds.remove(id);
            return;
        }
        long bytes = Math.max(download.getBytesDownloaded(), 0);
        long now = SystemClock.elapsedRealtime();
        Long oldBytes = lastBytes.get(id);
        Long oldTime = lastTimes.get(id);
        if (oldBytes != null && oldTime != null && now > oldTime && bytes >= oldBytes) {
            long delta = bytes - oldBytes;
            if (delta > 0) speeds.put(id, delta * 1000 / Math.max(1, now - oldTime));
        }
        lastBytes.put(id, bytes);
        lastTimes.put(id, now);
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new ViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_download, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        holder.bind(items.get(position), true);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public class ViewHolder extends RecyclerView.ViewHolder {

        private final ImageView image;
        private final TextView name;
        private final TextView status;
        private final TextView percent;
        private final TextView hint;
        private final ProgressBar progress;
        private final boolean tv;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            tv = "tv".equals(itemView.getTag());
            image = itemView.findViewById(R.id.image);
            name = itemView.findViewById(R.id.name);
            status = itemView.findViewById(R.id.status);
            percent = itemView.findViewById(R.id.percent);
            hint = itemView.findViewById(R.id.hint);
            progress = itemView.findViewById(R.id.progress);
            itemView.setOnClickListener(v -> {
                int p = getBindingAdapterPosition();
                if (p != RecyclerView.NO_POSITION && listener != null) listener.onItemClick(items.get(p));
            });
            itemView.setOnLongClickListener(v -> {
                int p = getBindingAdapterPosition();
                if (p != RecyclerView.NO_POSITION && listener != null) listener.onItemLongClick(items.get(p));
                return true;
            });
            itemView.setOnFocusChangeListener((v, hasFocus) -> {
                if (!hasFocus) return;
                int p = getBindingAdapterPosition();
                if (p == RecyclerView.NO_POSITION) return;
                recycler.post(() -> {
                    if (recycler.getScrollState() == RecyclerView.SCROLL_STATE_IDLE) recycler.smoothScrollToPosition(p);
                });
            });
        }

        public void bind(Download download, boolean full) {
            if (full) {
                DownloadUtil.Meta meta = DownloadUtil.Meta.from(download.request);
                String title = title(itemView.getContext(), meta);
                name.setText(title);
                ImgUtil.loadVod(title, meta.pic, image);
            }
            bindState(download);
        }

        /** 只更新状态、进度与操作提示，不动海报和焦点 */
        public void bindState(Download download) {
            Context context = itemView.getContext();
            DownloadUtil.Meta meta = DownloadUtil.Meta.from(download.request);
            int state = download.state;
            int progressValue = progress(download);
            long bytes = Math.max(download.getBytesDownloaded(), 0);
            long total = contentLength(download);
            boolean completed = state == Download.STATE_COMPLETED;
            boolean failed = state == Download.STATE_FAILED;

            progress.setVisibility(completed ? View.GONE : View.VISIBLE);
            progress.setProgress(progressValue);
            int color = stateColor(context, state);
            progress.setProgressTintList(ColorStateList.valueOf(color));
            progress.setProgressBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(context, R.color.white_15)));

            status.setTextColor(color);
            status.setText(statusText(context, download, meta, bytes, total, progressValue));

            if (tv && percent != null) {
                percent.setVisibility(completed || failed || state == Download.STATE_REMOVING ? View.GONE : View.VISIBLE);
                percent.setTextColor(color);
                percent.setText(context.getString(R.string.download_percent, progressValue));
            }
            if (tv && hint != null) {
                hint.setTextColor(state == Download.STATE_STOPPED ? ContextCompat.getColor(context, R.color.white_50) : ContextCompat.getColor(context, R.color.white_70));
                hint.setText(context.getString(R.string.download_tv_action, actionText(context, state)));
            }
            itemView.invalidate();
        }

        private String title(Context context, DownloadUtil.Meta meta) {
            String name = TextUtils.isEmpty(meta.name) ? context.getString(R.string.download_unknown_title) : meta.name;
            String episode = episodeText(context, meta);
            return TextUtils.isEmpty(episode) ? name : name + " · " + episode;
        }

        private String episodeText(Context context, DownloadUtil.Meta meta) {
            if (meta.number > 0) return context.getString(R.string.download_episode, meta.number);
            return TextUtils.isEmpty(meta.episode) ? "" : meta.episode;
        }

        private String statusText(Context context, Download download, DownloadUtil.Meta meta, long bytes, long total, int progressValue) {
            String quality = TextUtils.isEmpty(meta.quality) ? "" : meta.quality + " · ";
            String size = size(context, bytes);
            String totalText = total > 0 ? size(context, total) : "";
            String amount = totalText.isEmpty() ? size : size + " / " + totalText;
            switch (download.state) {
                case Download.STATE_QUEUED:
                    return quality + context.getString(R.string.download_state_queued) + " · " + amount;
                case Download.STATE_DOWNLOADING:
                    String speed = speedText(context, speeds.get(download.request.id));
                    return quality + context.getString(R.string.download_state_downloading) + " · " + amount + (speed.isEmpty() ? "" : " · " + speed);
                case Download.STATE_STOPPED:
                    return quality + context.getString(R.string.download_state_paused) + " · " + amount;
                case Download.STATE_COMPLETED:
                    return context.getString(R.string.download_state_completed) + " · " + size(context, total > 0 ? total : bytes) + " · " + context.getString(R.string.download_action_play);
                case Download.STATE_FAILED:
                    return context.getString(R.string.download_state_failed) + " · " + failureReason(context, download) + " · " + context.getString(R.string.download_action_retry);
                case Download.STATE_RESTARTING:
                    return quality + context.getString(R.string.download_state_restarting) + " · " + amount;
                case Download.STATE_REMOVING:
                    return context.getString(R.string.download_state_removing);
                default:
                    return quality + context.getString(R.string.download_state_queued) + " · " + amount;
            }
        }

        private String actionText(Context context, int state) {
            switch (state) {
                case Download.STATE_DOWNLOADING:
                case Download.STATE_QUEUED:
                case Download.STATE_RESTARTING:
                    return context.getString(R.string.download_hint_pause);
                case Download.STATE_STOPPED:
                    return context.getString(R.string.download_hint_resume);
                case Download.STATE_COMPLETED:
                    return context.getString(R.string.download_hint_play);
                case Download.STATE_FAILED:
                    return context.getString(R.string.download_hint_retry);
                default:
                    return context.getString(R.string.download_hint_wait);
            }
        }

        private String failureReason(Context context, Download download) {
            String reason = failures.get(download.request.id);
            return TextUtils.isEmpty(reason) ? context.getString(R.string.download_failed_reason_unknown) : reason;
        }

        private int progress(Download download) {
            float value = download.getPercentDownloaded();
            if (value < 0) {
                long total = contentLength(download);
                value = total > 0 ? Math.max(download.getBytesDownloaded(), 0) * 100f / total : 0;
            }
            return Math.max(0, Math.min(100, Math.round(value)));
        }

        private long contentLength(Download download) {
            return download.contentLength > 0 ? download.contentLength : -1;
        }

        private String size(Context context, long bytes) {
            return Formatter.formatFileSize(context, Math.max(bytes, 0));
        }

        private String speedText(Context context, Long speed) {
            if (speed == null || speed <= 0) return "";
            return context.getString(R.string.download_speed, Formatter.formatFileSize(context, speed));
        }

        private int stateColor(Context context, int state) {
            if (state == Download.STATE_FAILED) return ContextCompat.getColor(context, R.color.download_failed);
            if (state == Download.STATE_STOPPED) return ContextCompat.getColor(context, R.color.white_50);
            if (state == Download.STATE_DOWNLOADING) return ContextCompat.getColor(context, R.color.accent);
            return ContextCompat.getColor(context, R.color.white_70);
        }
    }
}
