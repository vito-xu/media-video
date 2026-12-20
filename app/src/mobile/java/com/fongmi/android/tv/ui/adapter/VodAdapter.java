package com.fongmi.android.tv.ui.adapter;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.AdapterVodListBinding;
import com.fongmi.android.tv.databinding.AdapterVodOvalBinding;
import com.fongmi.android.tv.databinding.AdapterVodRectBinding;
import com.fongmi.android.tv.ui.base.BaseVodHolder;
import com.fongmi.android.tv.ui.base.ViewType;
import com.fongmi.android.tv.ui.holder.VodListHolder;
import com.fongmi.android.tv.ui.holder.VodOvalHolder;
import com.fongmi.android.tv.ui.holder.VodRectHolder;

import java.util.ArrayList;
import java.util.List;

public class VodAdapter extends RecyclerView.Adapter<BaseVodHolder> {

    private final OnClickListener mListener;
    private final List<Vod> mItems;
    private final Style style;
    private final int[] size;
    private String targetId;

    public VodAdapter(OnClickListener listener, Style style, int[] size) {
        this.mListener = listener;
        this.mItems = new ArrayList<>();
        this.style = style;
        this.size = size;
    }

    public interface OnClickListener {

        void onItemClick(Vod item);

        boolean onLongClick(Vod item);
    }

    public Style getStyle() {
        return style;
    }

    public void addAll(List<Vod> items) {
        int position = mItems.size();
        mItems.addAll(items);
        notifyItemRangeInserted(position, items.size());
        android.util.Log.d("ScrollTrace", "addAll pos=" + position + " count=" + items.size() + " total=" + mItems.size());
    }

    /**
     * 在列表最前面插入「來自搜尋」的釘頂卡片。
     */
    public void addFirst(Vod item) {
        mItems.add(0, item);
        notifyItemInserted(0);
    }

    public void removeAt(int position) {
        if (position < 0 || position >= mItems.size()) return;
        mItems.remove(position);
        notifyItemRemoved(position);
    }

    public List<Vod> getItems() {
        return mItems;
    }

    public int indexOf(Vod item) {
        return mItems.indexOf(item);
    }

    /**
     * 目標高亮的 vodId，null 表示清除高亮。
     * 分類頁 item 沒有 site（siteKey 為空），同頁又是單站點，因此只比較 vodId。
     */
    public void setTargetId(String vodId) {
        String oldId = this.targetId;
        this.targetId = vodId;
        android.util.Log.d("ScrollTrace", "setTargetId id=" + vodId + " total=" + mItems.size());
        if (oldId != null && oldId.equals(vodId)) {
            notifyTargetItems(vodId);
            return;
        }
        if (oldId != null) notifyTargetItems(oldId);
        if (vodId != null) notifyTargetItems(vodId);
    }

    /**
     * 只重绑旧/新目标项，避免 notifyDataSetChanged 让所有可见项图片重绑并触发额外 layout。
     */
    private void notifyTargetItems(String vodId) {
        if (vodId == null) return;
        for (int i = 0; i < mItems.size(); i++) {
            Vod item = mItems.get(i);
            if (item != null && vodId.equals(item.getVodId())) notifyItemChanged(i);
        }
    }

    private boolean isTarget(Vod item) {
        return item != null && targetId != null && targetId.equals(item.getVodId());
    }

    public void clear() {
        mItems.clear();
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return mItems.size();
    }

    @Override
    public int getItemViewType(int position) {
        return style.getViewType();
    }

    @Override
    public void onBindViewHolder(@NonNull BaseVodHolder holder, int position) {
        Vod item = mItems.get(position);
        holder.initView(item, isTarget(item));
    }

    @NonNull
    @Override
    public BaseVodHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        switch (viewType) {
            case ViewType.LIST:
                return new VodListHolder(AdapterVodListBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), mListener);
            case ViewType.OVAL:
                return new VodOvalHolder(AdapterVodOvalBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), mListener).size(size);
            default:
                return new VodRectHolder(AdapterVodRectBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false), mListener).size(size);
        }
    }
}
