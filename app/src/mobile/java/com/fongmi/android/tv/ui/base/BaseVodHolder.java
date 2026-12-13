package com.fongmi.android.tv.ui.base;

import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Vod;

public abstract class BaseVodHolder extends RecyclerView.ViewHolder {

    public BaseVodHolder(@NonNull View itemView) {
        super(itemView);
    }

    public abstract void initView(Vod item);

    /**
     * 支援「在分類中定位」的目標高亮，預設沿用一般綁定。
     */
    public void initView(Vod item, boolean target) {
        initView(item);
        itemView.setActivated(target);
    }
}
