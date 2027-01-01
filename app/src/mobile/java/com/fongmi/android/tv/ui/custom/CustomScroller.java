package com.fongmi.android.tv.ui.custom;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fongmi.android.tv.bean.Result;

import java.util.Map;
import java.util.WeakHashMap;

public class CustomScroller extends RecyclerView.OnScrollListener {

    private static final Map<RecyclerView, CustomScroller> ATTACHED = new WeakHashMap<>();

    private final Callback callback;
    private boolean loading;
    private boolean enable;
    private int page;

    public CustomScroller(Callback callback) {
        this.callback = callback;
        this.enable = true;
        this.page = 1;
    }

    /** 绑定到 RecyclerView，供页面按键在列表末尾主动请求下一页。 */
    public void attach(RecyclerView view) {
        ATTACHED.put(view, this);
    }

    /** 由外部（如 MainActivity 在列表末尾按 DOWN）请求加载更多；成功发起返回 true。 */
    public static boolean requestLoadMore(RecyclerView view) {
        CustomScroller scroller = ATTACHED.get(view);
        return scroller != null && scroller.loadMoreIfNeeded(view);
    }

    /**
     * 纯逻辑：当前最后可见项是否已进入预加载阈值（最后一行）或已无法继续向下滚动。
     * 供单测和 onScrolled/checkMore 共用。
     */
    public static boolean shouldLoadMore(int lastVisible, int itemCount, int spanCount, boolean canScrollDown) {
        if (itemCount <= 0) return false;
        if (!canScrollDown) return true;
        if (lastVisible < 0) return false;
        int span = Math.max(1, spanCount);
        // 提前两排预取下一页，避免遥控器按到底时等待网络造成一次空按
        return lastVisible >= itemCount - span * 2;
    }

    private int getSpanCount(RecyclerView view) {
        RecyclerView.LayoutManager manager = view.getLayoutManager();
        if (manager instanceof GridLayoutManager) return ((GridLayoutManager) manager).getSpanCount();
        return 1;
    }

    private int getLastVisible(RecyclerView view) {
        RecyclerView.LayoutManager manager = view.getLayoutManager();
        if (manager instanceof LinearLayoutManager) return ((LinearLayoutManager) manager).findLastVisibleItemPosition();
        return view.getChildCount() > 0 ? view.getChildCount() - 1 : RecyclerView.NO_POSITION;
    }

    public boolean isNearEnd(RecyclerView view) {
        if (view.getAdapter() == null) return false;
        return shouldLoadMore(getLastVisible(view), view.getAdapter().getItemCount(), getSpanCount(view), view.canScrollVertically(1));
    }

    /**
     * 不依赖滚动状态：遥控焦点移动、ensureVisible、触摸拖动都会触发 onScrolled（可能仍是 SCROLL_STATE_IDLE），
     * 只要进入最后一行阈值就预加载下一页，修复旧实现仅在非 IDLE 且完全滚到底时才翻页的问题。
     */
    @Override
    public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
        if (dy <= 0) return;
        loadMoreIfNeeded(view);
    }

    /** 满足条件时发起加载；loading 在回调前同步置位，避免重复请求。 */
    public boolean loadMoreIfNeeded(RecyclerView view) {
        if (isDisable() || isLoading() || callback == null) return false;
        if (!isNearEnd(view)) return false;
        int next = page + 1;
        if (!callback.onLoadMore(String.valueOf(next))) return false;
        page = next;
        loading = true;
        return true;
    }

    public void reset() {
        enable = true;
        loading = false;
        page = 1;
    }

    public int addPage() {
        return ++page;
    }

    public boolean first() {
        return page == 1;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public boolean isLoading() {
        return loading;
    }

    public void setLoading(boolean loading) {
        this.loading = loading;
    }

    public boolean isDisable() {
        return !enable;
    }

    public void setEnable(int pageCount) {
        this.enable = page < pageCount || pageCount == 0;
    }

    public void endLoading(Result result) {
        if (result.getList().isEmpty()) page--;
        setEnable(result.getPageCount());
        setLoading(false);
    }

    public interface Callback {
        /** 返回 true 表示已真正发起请求（loading 由调用方/本类统一维护）。 */
        boolean onLoadMore(String page);
    }
}
