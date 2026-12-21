package com.fongmi.android.tv.ui.fragment;

import android.annotation.SuppressLint;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.FocusHighlight;
import androidx.leanback.widget.HorizontalGridView;
import androidx.leanback.widget.ItemBridgeAdapter;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ListRowPresenter;
import androidx.leanback.widget.Presenter;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Filter;
import com.fongmi.android.tv.bean.Page;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.SearchTarget;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.FragmentVodBinding;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.ui.activity.CollectActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.CustomRowPresenter;
import com.fongmi.android.tv.ui.custom.CustomScroller;
import com.fongmi.android.tv.ui.custom.CustomSelector;
import com.fongmi.android.tv.ui.presenter.FilterPresenter;
import com.fongmi.android.tv.ui.presenter.VodPresenter;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.TargetMatcher;
import com.github.catvod.utils.Prefers;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.common.collect.Lists;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class VodFragment extends BaseFragment implements CustomScroller.Callback, VodPresenter.OnClickListener {

    // 繼續查找的硬性上限：5 頁 / 300 條 / 8 秒，串行請求不併發
    private static final int MAX_SCAN_PAGE = 5;
    private static final int MAX_SCAN_ITEM = 300;
    private static final long SCAN_TIMEOUT = 8 * 1000;
    private static final long SCAN_INTERVAL = 300;

    private HashMap<String, String> mExtends;
    private FragmentVodBinding mBinding;
    private ArrayObjectAdapter mAdapter;
    private ArrayObjectAdapter mLast;
    private CustomScroller mScroller;
    private SiteViewModel mViewModel;
    private List<Filter> mFilters;
    private List<Page> mPages;
    private SearchTarget mTarget;
    private ListRow mPinRow;
    private final List<Vod> mTargetItems = new ArrayList<>();
    private boolean mOpen;
    private boolean mTargetPending;
    private boolean mScanning;
    // 掃描代次：取消 / 清除目標 / 銷毀視圖時自增，過期回呼直接丟棄，避免舊回呼被新一輪掃描認領
    private int mScanToken;
    private int mScanRequests;
    private int mScanPage;
    private int mScanSize;
    private long mScanDeadline;
    private Runnable mFocusRunnable;
    private int mFocusToken;
    private Page mPage;

    public static VodFragment newInstance(String key, String typeId, Style style, HashMap<String, String> extend, boolean folder) {
        return newInstance(key, typeId, style, extend, folder, null);
    }

    public static VodFragment newInstance(String key, String typeId, Style style, HashMap<String, String> extend, boolean folder, SearchTarget target) {
        Bundle args = new Bundle();
        args.putString("key", key);
        args.putString("typeId", typeId);
        args.putBoolean("folder", folder);
        args.putParcelable("style", style);
        args.putSerializable("extend", extend);
        args.putParcelable("target", target);
        VodFragment fragment = new VodFragment();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKey() {
        return getArguments().getString("key");
    }

    private String getTypeId() {
        return mPages.isEmpty() ? getArguments().getString("typeId") : getLastPage().getVodId();
    }

    private SearchTarget getTarget() {
        return getArguments() == null ? null : getArguments().getParcelable("target");
    }

    private List<Filter> getFilter() {
        return Filter.arrayFrom(Prefers.getString("filter_" + getKey() + "_" + getTypeId()));
    }

    private HashMap<String, String> getExtend() {
        Serializable extend = getArguments().getSerializable("extend");
        return extend == null ? new HashMap<>() : (HashMap<String, String>) extend;
    }

    private boolean isFolder() {
        return getArguments().getBoolean("folder");
    }

    private Site getSite() {
        return VodConfig.get().getSite(getKey());
    }

    private Page getLastPage() {
        return mPages.get(mPages.size() - 1);
    }

    private Style getStyle() {
        return isFolder() ? Style.list() : getSite().getStyle(mPages.isEmpty() ? getArguments().getParcelable("style") : getLastPage().getStyle());
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentVodBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        mPages = new ArrayList<>();
        mExtends = getExtend();
        mFilters = getFilter();
        mTarget = getTarget();
        mTargetPending = mTarget != null;
        // 首屏固定是第 1 頁，之後「繼續查找」從上次掃到的頁碼往後接
        mScanPage = 1;
        setRecyclerView();
        setViewModel();
        setFilters();
    }

    @Override
    protected void initData() {
        getVideo();
    }

    @SuppressLint("RestrictedApi")
    private void setRecyclerView() {
        CustomSelector selector = new CustomSelector();
        selector.addPresenter(Vod.class, new VodPresenter(this, Style.list()));
        selector.addPresenter(ListRow.class, new CustomRowPresenter(16), VodPresenter.class);
        selector.addPresenter(ListRow.class, new CustomRowPresenter(8, FocusHighlight.ZOOM_FACTOR_NONE, HorizontalGridView.FOCUS_SCROLL_ALIGNED), FilterPresenter.class);
        mBinding.recycler.addOnScrollListener(mScroller = new CustomScroller(this));
        mBinding.recycler.setAdapter(new ItemBridgeAdapter(mAdapter = new ArrayObjectAdapter(selector)));
        mBinding.recycler.setHeader(getActivity().findViewById(R.id.recycler));
        mBinding.recycler.setVerticalSpacing(ResUtil.dp2px(16));
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.action.observe(getViewLifecycleOwner(), result -> Notify.show(result.getMsg()));
        mViewModel.result.observe(getViewLifecycleOwner(), this::setContent);
    }

    private void setContent(Result result) {
        boolean first = mScroller.first();
        int size = result.getList().size();
        if (size > 0) addVideo(result);
        mScroller.endLoading(result);
        checkPosition(first);
        // 先處理定位（可能釘頂），再決定是否自動補頁
        handleTarget(result, first, size);
        checkMore(size);
        hideProgress();
    }

    private void setFilters() {
        for (Filter filter : mFilters) {
            if (mExtends.containsKey(filter.getKey())) {
                filter.setActivated(mExtends.get(filter.getKey()));
            }
        }
    }

    private void setClick(ArrayObjectAdapter adapter, String key, Value item) {
        for (int i = 0; i < adapter.size(); i++) ((Value) adapter.get(i)).setActivated(item);
        adapter.notifyArrayItemRangeChanged(0, adapter.size());
        if (item.isActivated()) mExtends.put(key, item.getV());
        else mExtends.remove(key);
        onRefresh();
    }

    private void getVideo() {
        mScroller.reset();
        getVideo(getTypeId(), "1");
    }

    private void getVideo(String typeId, String page) {
        boolean first = "1".equals(page);
        if (first) mLast = null;
        if (first) showProgress();
        int filterSize = mOpen ? mFilters.size() : 0;
        boolean clear = first && mAdapter.size() > filterSize;
        if (clear) mAdapter.removeItems(filterSize, mAdapter.size() - filterSize);
        // 定位首屏也走 locateCategory（strict + failed）：普通 categoryContent 會把網路/解析失敗
        // 壓成空列表，被誤報成「該分類沒有資料」
        if (first && mTarget != null) {
            // 記下發起時的目標：首屏在飛時切篩選 / 返回會 clearTarget 並發普通請求，舊結果不能再寫回列表
            SearchTarget owner = mTarget;
            mViewModel.locateCategory(getKey(), typeId, page, mExtends, (result, failed) -> onTargetFirstLoad(owner, result, failed));
            return;
        }
        mViewModel.categoryContent(getKey(), typeId, page, true, mExtends);
    }

    /**
     * 定位首屏結果：失敗時維持原約定回落詳情入口，但文案明確為「分類載入失敗」；
     * 成功（含真空列表）仍走一般結果流程，由 handleTarget 分辨「沒有資料」。
     */
    private void onTargetFirstLoad(SearchTarget owner, Result result, boolean failed) {
        if (owner != mTarget) return;
        if (!isAdded() || getView() == null || mBinding == null || getActivity() == null) return;
        if (!failed) {
            setContent(result);
            return;
        }
        mScroller.setLoading(false);
        hideProgress();
        degrade(R.string.locate_failed);
    }

    private void addVideo(Result result) {
        Style style = result.getStyle(getStyle());
        List<Vod> items = result.getList();
        if (mTarget != null) {
            // 定位模式下以 siteKey + vodId 去重，避免跨頁重複展示，並記錄自然順序供行列定位
            List<Vod> filtered = new ArrayList<>();
            for (Vod item : items) if (!targetExists(item) && !targetExists(filtered, item)) filtered.add(item);
            if (filtered.isEmpty()) return;
            mTargetItems.addAll(filtered);
            items = filtered;
        }
        if (style.isList()) mAdapter.addAll(mAdapter.size(), items);
        else addGrid(items, style);
    }

    private boolean targetExists(Vod item) {
        for (Vod exist : mTargetItems) if (sameKey(exist, item)) return true;
        return false;
    }

    private boolean targetExists(List<Vod> items, Vod item) {
        for (Vod exist : items) if (sameKey(exist, item)) return true;
        return false;
    }

    private boolean sameKey(Vod a, Vod b) {
        return a.getSiteKey().equals(b.getSiteKey()) && a.getVodId().equals(b.getVodId());
    }

    private int targetIndexOf(Vod item) {
        for (int i = 0; i < mTargetItems.size(); i++) if (sameKey(mTargetItems.get(i), item)) return i;
        return -1;
    }

    private void checkPosition(boolean first) {
        if (mPage != null && mPage.getPosition() > 0) mBinding.recycler.hideHeader();
        if (mPage != null && mPage.getPosition() < 1) mBinding.recycler.showHeader();
        if (mPage != null) mBinding.recycler.setSelectedPosition(mPage.getPosition());
        else if (first && !mOpen) mBinding.recycler.moveToTop();
        mPage = null;
    }

    private void checkMore(int count) {
        // 只有「正在掃描 / 首屏定位待命」時暫停翻頁；釘頂只是展示，命中或掃描結束後照常翻頁
        if (isPagingBlocked()) return;
        if (mScroller.isDisable() || count == 0 || mAdapter.size() >= 5) return;
        getVideo(getTypeId(), String.valueOf(mScroller.addPage()));
    }

    /**
     * 翻頁閘門：只有掃描中（含首屏定位待命）才擋，避免掃描請求與翻頁請求互相插隊。
     * 釘頂列不參與：取消掃描 / 達到上限 / 切後台停掃後 mPinRow 仍在，
     * 若把釘頂算進閘門，列表滾到底會永久不再載入，使用者會誤以為只有這幾頁。
     */
    private boolean isPagingBlocked() {
        return mScanning || mTargetPending;
    }

    private boolean checkLastSize(List<Vod> items, Style style) {
        if (mLast == null || items.size() == 0) return false;
        int size = Product.getColumn(style) - mLast.size();
        if (size == 0) return false;
        size = Math.min(size, items.size());
        mLast.addAll(mLast.size(), new ArrayList<>(items.subList(0, size)));
        addGrid(new ArrayList<>(items.subList(size, items.size())), style);
        return true;
    }

    private void addGrid(List<Vod> items, Style style) {
        if (checkLastSize(items, style)) return;
        List<ListRow> rows = new ArrayList<>();
        for (List<Vod> part : Lists.partition(items, Product.getColumn(style))) {
            mLast = new ArrayObjectAdapter(new VodPresenter(this, style));
            mLast.setItems(part, null);
            rows.add(new ListRow(mLast));
        }
        mAdapter.addAll(mAdapter.size(), rows);
    }

    private ListRow getRow(Filter filter) {
        FilterPresenter presenter = new FilterPresenter(filter.getKey());
        ArrayObjectAdapter adapter = new ArrayObjectAdapter(presenter);
        presenter.setOnClickListener((key, item) -> setClick(adapter, key, item));
        adapter.setItems(filter.getValue(), null);
        return new ListRow(adapter);
    }

    private void showProgress() {
        if (!mOpen) mBinding.progress.getRoot().setVisibility(View.VISIBLE);
    }

    private void hideProgress() {
        mBinding.progress.getRoot().setVisibility(View.GONE);
    }

    private void showFilter() {
        List<ListRow> rows = new ArrayList<>();
        for (Filter filter : mFilters) rows.add(getRow(filter));
        App.post(() -> {
            if (!isAdded() || getView() == null || mBinding == null) return;
            mBinding.recycler.scrollToPosition(0);
        }, 48);
        mAdapter.addAll(0, rows);
        hideProgress();
    }

    private void hideFilter() {
        mAdapter.removeItems(0, mFilters.size());
    }

    public void toggleFilter(boolean open) {
        // 切換篩選時清除目標，避免把釘頂列誤當成篩選列
        if (mTarget != null) clearTarget();
        if (open) showFilter();
        else hideFilter();
        mOpen = open;
    }

    public void onRefresh() {
        // 刷新時清除定位狀態，避免重新搶焦點
        clearTarget();
        getVideo();
    }

    public boolean canBack() {
        return !mPages.isEmpty();
    }

    public void goBack() {
        if (mPages.size() == 1) mBinding.recycler.setMoveTop(true);
        mPages.remove(mPage = getLastPage());
        onRefresh();
    }

    public boolean goRoot() {
        if (mPages.isEmpty()) return false;
        mPages.clear();
        clearTarget();
        getVideo();
        return true;
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) {
            mViewModel.action(getKey(), item.getAction());
        } else if (item.isFolder()) {
            clearTarget();
            mPages.add(Page.get(item, mBinding.recycler.getSelectedPosition()));
            mBinding.recycler.setMoveTop(false);
            getVideo(item.getVodId(), "1");
        } else {
            if (getSite().isIndex()) CollectActivity.start(getActivity(), item.getVodName());
            else VideoActivity.start(getActivity(), getKey(), item.getVodId(), item.getVodName(), item.getVodPic(), isFolder() ? item.getVodName() : null);
        }
    }

    @Override
    public boolean onLongClick(Vod item) {
        CollectActivity.start(getActivity(), item.getVodName());
        return true;
    }

    @Override
    public void onLoadMore(String page) {
        // 只有掃描中才擋翻頁；釘頂不擋，取消/結束掃描後可繼續翻頁
        if (isPagingBlocked()) return;
        mScroller.setLoading(true);
        getVideo(getTypeId(), page);
    }

    @Override
    public void setUserVisibleHint(boolean isVisibleToUser) {
        super.setUserVisibleHint(isVisibleToUser);
        if (!isVisibleToUser && mBinding != null && getView() != null) mBinding.recycler.moveToTop();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mScanning = false;
        // 視圖銷毀後不再接收任何在飛回呼
        mScanToken++;
        mFocusToken++;
        if (mFocusRunnable != null) {
            App.removeCallbacks(mFocusRunnable);
            mFocusRunnable = null;
        }
    }

    /**
     * 返回鍵優先取消掃描；取消成功時回傳 true，呼叫端不退出頁面。
     */
    public boolean cancelLocate() {
        if (!mScanning) return false;
        mScanning = false;
        // 作廢在飛回呼：否則「繼續查找」重開一輪後，舊回呼會被當成新一輪結果再開一條鏈
        mScanToken++;
        Notify.show(R.string.locate_cancelled);
        // 取消後已掃出的內容與釘頂都保留、翻頁也恢復；再給一次「繼續查找 / 打開詳情」，不留死路
        showActions(R.string.locate_cancelled);
        return true;
    }

    // ===== 在分類中定位 =====

    private void handleTarget(Result result, boolean first, int size) {
        if (mTarget == null || !mTargetPending || !first) return;
        mTargetPending = false;
        if (size == 0) {
            degrade(R.string.locate_no_data);
            return;
        }
        int exact = TargetMatcher.indexExact(result.getList(), mTarget);
        if (exact >= 0) {
            focusItem(result.getList().get(exact));
            return;
        }
        List<Vod> candidates = TargetMatcher.candidates(result.getList(), mTarget);
        if (candidates.size() == 1) {
            focusItem(candidates.get(0));
        } else if (candidates.size() > 1) {
            // 名稱兜底多候選：先讓使用者用遙控器選一個，再按 tab→行→列落焦點
            showCandidates(candidates, false);
        } else {
            pinTarget();
        }
    }

    private void focusItem(Vod item) {
        int index = targetIndexOf(item);
        if (index < 0) {
            pinTarget();
            return;
        }
        focusTarget(index, false);
    }

    private void showCandidates(List<Vod> candidates, boolean pinned) {
        if (getActivity() == null || getActivity().isFinishing()) return;
        List<Vod> items = candidates.size() > 10 ? candidates.subList(0, 10) : candidates;
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) labels[i] = candidateLabel(items.get(i));
        new MaterialAlertDialogBuilder(getActivity())
                .setTitle(R.string.locate_choose_candidate)
                .setItems(labels, (dialog, which) -> {
                    if (mTarget == null) return;
                    removePin();
                    focusItem(items.get(which));
                })
                .setNegativeButton(R.string.dialog_negative, (dialog, which) -> {
                    if (mTarget == null) return;
                    // 取消候選：回到「未命中 / 直接打開詳情」狀態
                    if (pinned) showActions(R.string.locate_not_found);
                    else pinTarget();
                })
                .show();
    }

    private String candidateLabel(Vod item) {
        StringBuilder builder = new StringBuilder(item.getVodName());
        if (!item.getVodYear().isEmpty()) builder.append(" · ").append(item.getVodYear());
        String extra = item.getVodRemarks().isEmpty() ? item.getVodArea() : item.getVodRemarks();
        if (!extra.isEmpty()) builder.append(" · ").append(extra);
        return builder.toString();
    }

    private void focusTarget(int index, boolean pinned) {
        if (getStyle().isList()) {
            // 列表樣式時每個資源就是一列，直接定位到該列
            applyFocus(pinned ? 0 : index, 0);
        } else {
            int column = Math.max(1, Product.getColumn(getStyle()));
            int row = pinned ? 0 : index / column;
            int col = pinned ? 0 : index % column;
            applyFocus(row, col);
        }
        Notify.show(pinned ? R.string.locate_not_found : R.string.locate_found);
    }

    /**
     * 焦點順序：先選中目標列（tab 已由 VodActivity 率先選好），
     * 等列佈局完成後再取該列的 HorizontalGridView，按列索引落焦點。
     * 300ms 延遲刻意避開 VodActivity tab 切換的 100ms 延遲與 moveToTop()。
     */
    private void applyFocus(int row, int col) {
        int filterOffset = mOpen ? mFilters.size() : 0;
        int position = filterOffset + row;
        int token = ++mFocusToken;
        if (mFocusRunnable != null) App.removeCallbacks(mFocusRunnable);
        mFocusRunnable = () -> {
            if (token != mFocusToken) return;
            if (!isAdded() || getView() == null || mBinding == null || !canTakeFocus()) return;
            boolean visibleEnough = isTargetRowVisibleEnough(position);
            int scrollOffset = Math.max(0, mBinding.recycler.getHeight() / 3);
            if (visibleEnough || scrollOffset <= 0) mBinding.recycler.setSelectedPosition(position);
            else mBinding.recycler.setSelectedPosition(position, scrollOffset);
            android.util.Log.d("ScrollTrace", "tvFocusScroll row=" + position + " col=" + col + " alreadyVisible=" + visibleEnough + " offset=" + (visibleEnough || scrollOffset <= 0 ? 0 : scrollOffset));
            App.post(() -> focusChild(token, position, col, 0), 200);
        };
        App.post(mFocusRunnable, 300);
    }

    /**
     * 目标行是否已完整落在列表可视区内且可见高度比例足够高。
     */
    private boolean isTargetRowVisibleEnough(int position) {
        RecyclerView.ViewHolder holder = mBinding.recycler.findViewHolderForAdapterPosition(position);
        if (holder == null) return false;
        Rect targetRect = new Rect();
        if (!holder.itemView.getGlobalVisibleRect(targetRect)) return false;
        Rect recyclerRect = new Rect();
        if (!mBinding.recycler.getGlobalVisibleRect(recyclerRect)) return false;
        int itemHeight = holder.itemView.getHeight();
        float ratio = itemHeight > 0 ? targetRect.height() / (float) itemHeight : 0f;
        return recyclerRect.contains(targetRect) && ratio >= 0.99f;
    }

    /**
     * 定時落焦前確認使用者沒有自行操作：只要焦點不在目標內容列表裡，
     * 就允許接手（初次進入時焦點還在 tab 列）；若使用者已進入內容列表則不再搶。
     */
    private boolean canTakeFocus() {
        if (!isAdded() || getView() == null || mBinding == null || getActivity() == null) return false;
        View focus = getActivity().getCurrentFocus();
        if (focus == null || focus == mBinding.recycler) return true;
        View parent = focus;
        while (parent != null) {
            if (parent == mBinding.recycler) return false;
            if (!(parent.getParent() instanceof View)) break;
            parent = (View) parent.getParent();
        }
        return true;
    }

    private void focusChild(int token, int rowPosition, int col, int attempt) {
        if (token != mFocusToken) return;
        if (!isAdded() || getView() == null || mBinding == null) return;
        // 重試前再確認一次，避免 250ms 後搶走使用者已經移動的焦點
        if (attempt > 0 && !canTakeFocus()) return;
        RecyclerView.ViewHolder holder = mBinding.recycler.findViewHolderForAdapterPosition(rowPosition);
        if (!(holder instanceof ItemBridgeAdapter.ViewHolder)) {
            if (attempt < 2) App.post(() -> focusChild(token, rowPosition, col, attempt + 1), 250);
            return;
        }
        Presenter.ViewHolder viewHolder = ((ItemBridgeAdapter.ViewHolder) holder).getViewHolder();
        if (!(viewHolder instanceof ListRowPresenter.ViewHolder)) {
            // 列表樣式：整列就是一個資源卡片，直接落焦點
            viewHolder.view.requestFocus();
            return;
        }
        HorizontalGridView grid = ((ListRowPresenter.ViewHolder) viewHolder).getGridView();
        if (grid == null) return;
        grid.setSelectedPosition(col);
        grid.post(() -> {
            if (token != mFocusToken) return;
            if (grid.getLayoutManager() == null) return;
            View child = grid.getLayoutManager().findViewByPosition(col);
            if (child != null) child.requestFocus();
            else if (attempt < 2) App.post(() -> focusChild(token, rowPosition, col, attempt + 1), 250);
            else grid.requestFocus();
        });
    }

    private void pinTarget() {
        Vod pin = mTarget.toVod(Site.get(getKey(), ResUtil.getString(R.string.locate_from_search)));
        ArrayObjectAdapter adapter = new ArrayObjectAdapter(new VodPresenter(this, Style.rect()));
        adapter.add(pin);
        mPinRow = new ListRow(adapter);
        // 有展開篩選時釘頂列插在篩選列之後，行列偏移才一致（正常入口 mOpen=false）
        mAdapter.add(mOpen ? mFilters.size() : 0, mPinRow);
        focusTarget(0, true);
        showActions(R.string.locate_not_found);
    }

    private void showActions(int message) {
        if (getActivity() == null || getActivity().isFinishing()) return;
        new MaterialAlertDialogBuilder(getActivity())
                .setTitle(R.string.locate_in_category)
                .setMessage(message)
                .setPositiveButton(R.string.locate_continue, (dialog, which) -> startScan())
                .setNeutralButton(R.string.locate_open_detail, (dialog, which) -> openDetail())
                .setNegativeButton(R.string.dialog_negative, null)
                .show();
    }

    private void startScan() {
        if (mScanning || mTarget == null) return;
        mScanning = true;
        int token = ++mScanToken;
        mScanRequests = 0;
        mScanSize = 0;
        mScanDeadline = SystemClock.elapsedRealtime() + SCAN_TIMEOUT;
        nextScan(token);
    }

    private void nextScan(int token) {
        if (token != mScanToken) return;
        if (!mScanning || mTarget == null) return;
        if (mScanRequests >= MAX_SCAN_PAGE || mScanSize >= MAX_SCAN_ITEM || SystemClock.elapsedRealtime() > mScanDeadline) {
            finishScan(false);
            return;
        }
        mScanRequests++;
        // 頁碼代表「已接受的頁」，請求在飛時不前移：該頁若被代次令牌丟棄，下一輪仍會重掃這一頁
        mViewModel.locateCategory(getKey(), getTypeId(), String.valueOf(mScanPage + 1), mExtends, (result, failed) -> {
            if (token != mScanToken) return;
            onScan(token, result, failed);
        });
    }

    private void onScan(int token, Result result, boolean failed) {
        if (!mScanning || mTarget == null || !isAdded() || getView() == null || mBinding == null) return;
        // 逾時/網路/解析失敗：立即停止，保留已載入內容
        if (failed) {
            finishScan(true);
            return;
        }
        List<Vod> page = result.getList();
        if (page.isEmpty()) {
            finishScan(false);
            return;
        }
        mScanSize += page.size();
        int exact = TargetMatcher.indexExact(page, mTarget);
        List<Vod> candidates = exact >= 0 ? new ArrayList<>() : TargetMatcher.candidates(page, mTarget);
        addVideo(result);
        // 接受結果才推進頁碼；setPage 同步的是「已載入的最後一頁」，下次 onLoadMore 用 ++page 正好取下一頁
        mScanPage++;
        mScroller.setPage(mScanPage);
        if (exact >= 0) {
            mScanning = false;
            removePin();
            focusItem(page.get(exact));
            return;
        }
        if (candidates.size() == 1) {
            mScanning = false;
            removePin();
            focusItem(candidates.get(0));
            return;
        }
        if (candidates.size() > 1) {
            mScanning = false;
            showCandidates(candidates, mPinRow != null);
            return;
        }
        App.post(() -> nextScan(token), SCAN_INTERVAL);
    }

    private void finishScan(boolean failed) {
        mScanning = false;
        if (failed) Notify.show(R.string.locate_failed);
        else Notify.show(ResUtil.getString(R.string.locate_scan_end, Math.max(1, mScanRequests)));
        showActions(failed ? R.string.locate_failed : R.string.locate_not_found);
    }

    private void removePin() {
        if (mPinRow == null) return;
        int index = mAdapter.indexOf(mPinRow);
        if (index >= 0) mAdapter.removeItems(index, 1);
        mPinRow = null;
    }

    private void degrade(int message) {
        mScanning = false;
        mTargetPending = false;
        if (getActivity() == null || getActivity().isFinishing()) return;
        Notify.show(message);
        new MaterialAlertDialogBuilder(getActivity())
                .setTitle(R.string.locate_in_category)
                .setMessage(message)
                .setPositiveButton(R.string.locate_open_detail, (dialog, which) -> {
                    openDetail();
                    if (getActivity() != null) getActivity().finish();
                })
                .setNegativeButton(R.string.dialog_negative, null)
                .show();
    }

    private void openDetail() {
        if (mTarget == null || getActivity() == null) return;
        VideoActivity.collect(getActivity(), mTarget.getSiteKey(), mTarget.getVodId(), mTarget.getVodName(), mTarget.getPic());
    }

    private void clearTarget() {
        mScanning = false;
        // 舊目標的所有在飛回呼（首屏 / 掃描 / 定時落焦）一併作廢
        mScanToken++;
        mFocusToken++;
        if (mFocusRunnable != null) {
            App.removeCallbacks(mFocusRunnable);
            mFocusRunnable = null;
        }
        removePin();
        mTargetItems.clear();
        mTarget = null;
        mTargetPending = false;
    }
}
