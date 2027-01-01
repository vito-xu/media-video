package com.fongmi.android.tv.ui.fragment;

import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.App;
import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.bean.Page;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.SearchTarget;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.bean.Style;
import com.fongmi.android.tv.bean.Value;
import com.fongmi.android.tv.bean.Vod;
import com.fongmi.android.tv.databinding.FragmentTypeBinding;
import com.fongmi.android.tv.model.SiteViewModel;
import com.fongmi.android.tv.ui.activity.CollectActivity;
import com.fongmi.android.tv.ui.activity.VideoActivity;
import com.fongmi.android.tv.ui.adapter.VodAdapter;
import com.fongmi.android.tv.ui.base.BaseFragment;
import com.fongmi.android.tv.ui.custom.CustomScroller;
import com.fongmi.android.tv.utils.FocusUtil;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.ResUtil;
import com.fongmi.android.tv.utils.TargetMatcher;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class TypeFragment extends BaseFragment implements CustomScroller.Callback, VodAdapter.OnClickListener, SwipeRefreshLayout.OnRefreshListener {

    // 繼續查找的硬性上限：5 頁 / 300 條 / 8 秒，串行請求不併發
    private static final int MAX_SCAN_PAGE = 5;
    private static final int MAX_SCAN_ITEM = 300;
    private static final long SCAN_TIMEOUT = 8 * 1000;
    private static final long SCAN_INTERVAL = 300;

    private HashMap<String, String> mExtends;
    private FragmentTypeBinding mBinding;
    private CustomScroller mScroller;
    private SiteViewModel mViewModel;
    private VodAdapter mAdapter;
    private List<Page> mPages;
    private SearchTarget mTarget;
    private boolean mTargetPending;
    private boolean mScanning;
    // 掃描代次：取消 / 清除目標 / 切後台時自增，過期回呼直接丟棄，避免舊回呼被新一輪掃描認領
    private int mScanToken;
    private int mScanRequests;
    private int mScanPage;
    private int mScanSize;
    private long mScanDeadline;
    private Vod mPin;
    private Page mPage;
    private ViewTreeObserver.OnGlobalLayoutListener mLocateLayoutListener;
    private int mFocusToken;

    public static TypeFragment newInstance(String key, String typeId, Style style, HashMap<String, String> extend, boolean folder) {
        return newInstance(key, typeId, style, extend, folder, null);
    }

    public static TypeFragment newInstance(String key, String typeId, Style style, HashMap<String, String> extend, boolean folder, SearchTarget target) {
        Bundle args = new Bundle();
        args.putString("key", key);
        args.putString("typeId", typeId);
        args.putBoolean("folder", folder);
        args.putParcelable("style", style);
        args.putSerializable("extend", extend);
        args.putParcelable("target", target);
        TypeFragment fragment = new TypeFragment();
        fragment.setArguments(args);
        return fragment;
    }

    private String getKey() {
        return getArguments().getString("key");
    }

    private String getTypeId() {
        return mPages.isEmpty() ? getArguments().getString("typeId") : getLastPage().getVodId();
    }

    private Style getStyle() {
        return isFolder() ? Style.list() : getSite().getStyle(mPages.isEmpty() ? getArguments().getParcelable("style") : getLastPage().getStyle());
    }

    private HashMap<String, String> getExtend() {
        Serializable extend = getArguments().getSerializable("extend");
        return extend == null ? new HashMap<>() : (HashMap<String, String>) extend;
    }

    private SearchTarget getTarget() {
        return getArguments() == null ? null : getArguments().getParcelable("target");
    }

    private boolean isFolder() {
        return getArguments().getBoolean("folder");
    }

    private boolean isHome() {
        return "home".equals(getTypeId());
    }

    private Site getSite() {
        return VodConfig.get().getSite(getKey());
    }

    private VodFragment getParent() {
        return (VodFragment) getParentFragment();
    }

    private Page getLastPage() {
        return mPages.get(mPages.size() - 1);
    }

    @Override
    protected ViewBinding getBinding(@NonNull LayoutInflater inflater, @Nullable ViewGroup container) {
        return mBinding = FragmentTypeBinding.inflate(inflater, container, false);
    }

    @Override
    protected void initView() {
        mScroller = new CustomScroller(this);
        mPages = new ArrayList<>();
        mExtends = getExtend();
        mTarget = getTarget();
        mTargetPending = mTarget != null;
        // 首屏固定是第 1 頁，之後「繼續查找」從上次掃到的頁碼往後接
        mScanPage = 1;
        setRecyclerView();
        setViewModel();
    }

    @Override
    protected void initEvent() {
        mBinding.swipeLayout.setOnRefreshListener(this);
        mScroller.attach(mBinding.recycler);
        mBinding.recycler.addOnScrollListener(mScroller);
    }

    @Override
    protected void initData() {
        mBinding.progressLayout.showProgress();
        getVideo();
    }

    private void setRecyclerView() {
        mBinding.recycler.setHasFixedSize(true);
        setStyle(getStyle());
    }

    private void setStyle(Style style) {
        mBinding.recycler.setAdapter(mAdapter = new VodAdapter(this, style, Product.getSpec(getActivity(), style)));
        mBinding.recycler.setLayoutManager(style.isList() ? new LinearLayoutManager(getActivity()) : new GridLayoutManager(getContext(), Product.getColumn(getActivity(), style)));
    }

    private void setViewModel() {
        mViewModel = new ViewModelProvider(this).get(SiteViewModel.class);
        mViewModel.result.observe(getViewLifecycleOwner(), this::setAdapter);
        mViewModel.action.observe(getViewLifecycleOwner(), result -> Notify.show(result.getMsg()));
    }

    private void getHome() {
        mViewModel.homeContent();
        mAdapter.clear();
    }

    private void getVideo() {
        mScroller.reset();
        getVideo(getTypeId(), "1");
    }

    private void getVideo(String typeId, String page) {
        boolean first = "1".equals(page);
        if (first) mAdapter.clear();
        if (first && !mBinding.swipeLayout.isRefreshing()) mBinding.progressLayout.showProgress();
        if (isHome() && first) {
            setAdapter(getParent().getResult());
            return;
        }
        // 定位首屏也走 locateCategory（strict + failed）：普通 categoryContent 會把網路/解析失敗
        // 壓成空列表，被誤報成「該分類沒有資料」
        if (first && mTarget != null) {
            // 記下發起時的目標：首屏在飛時刷新會 clearTarget 並發普通請求，舊結果不能再寫回列表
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
        if (!isAdded() || getView() == null || mBinding == null) return;
        if (!failed) {
            setAdapter(result);
            return;
        }
        mBinding.swipeLayout.setRefreshing(false);
        // 失敗不能停在全空的內容態：走 EMPTY 讓使用者看到「沒有資料」而不是空白頁
        mBinding.progressLayout.showEmpty();
        mScroller.setLoading(false);
        degrade(R.string.locate_failed);
    }

    private void setAdapter(Result result) {
        boolean first = mScroller.first();
        int size = result.getList().size();
        mBinding.progressLayout.showContent(first, size);
        mBinding.swipeLayout.setRefreshing(false);
        if (size > 0) addVideo(result);
        mScroller.endLoading(result);
        checkPosition(first);
        // 先處理定位（可能釘頂），再決定是否自動補一頁
        handleTarget(result, first, size);
        checkMore();
        // notifyItemRangeInserted 后布局尚未完成，下一帧再按真实可见位置检查一次是否需要预取下一页
        mBinding.recycler.post(this::checkMore);
    }

    private void addVideo(Result result) {
        Style style = result.getList().get(0).getStyle(getStyle());
        if (!style.equals(mAdapter.getStyle())) setStyle(style);
        mAdapter.addAll(result.getList());
    }

    private void checkPosition(boolean first) {
        if (mPage != null) scrollToPosition(mPage.getPosition());
        else if (first) mBinding.recycler.scrollToPosition(0);
        mPage = null;
    }

    private void checkMore() {
        // 只有「正在掃描 / 首屏定位待命」時暫停翻頁；釘頂只是展示，命中或掃描結束後照常翻頁
        if (isPagingBlocked() || mScroller.isDisable() || mBinding == null || isHome()) return;
        if (mAdapter.getItemCount() == 0 || mBinding.recycler.getScrollState() > 0) return;
        // 首屏内容不足一屏或最后一排已可见时自动补下一页；否则交给 CustomScroller 在焦点/触摸滚动到末排时预取
        mScroller.loadMoreIfNeeded(mBinding.recycler);
    }

    /**
     * 翻頁閘門：只有掃描中（含首屏定位待命）才擋，避免掃描請求與翻頁請求互相插隊。
     * 釘頂卡片不參與：取消掃描 / 達到上限 / 切後台停掃後 mPin 仍在，
     * 若把釘頂算進閘門，列表滾到底會永久不再載入，使用者會誤以為只有這幾頁。
     */
    private boolean isPagingBlocked() {
        return mScanning || mTargetPending;
    }

    private int findPosition() {
        if (mBinding.recycler.getLayoutManager() instanceof LinearLayoutManager) {
            return ((LinearLayoutManager) mBinding.recycler.getLayoutManager()).findFirstVisibleItemPosition();
        } else if (mBinding.recycler.getLayoutManager() instanceof GridLayoutManager) {
            return ((GridLayoutManager) mBinding.recycler.getLayoutManager()).findFirstVisibleItemPosition();
        } else {
            return 0;
        }
    }

    private void scrollToPosition(int position) {
        if (mBinding.recycler.getLayoutManager() instanceof LinearLayoutManager) {
            ((LinearLayoutManager) mBinding.recycler.getLayoutManager()).scrollToPositionWithOffset(position, 0);
        } else if (mBinding.recycler.getLayoutManager() instanceof GridLayoutManager) {
            ((GridLayoutManager) mBinding.recycler.getLayoutManager()).scrollToPositionWithOffset(position, 0);
        }
    }

    public void scrollToTop() {
        mBinding.recycler.smoothScrollToPosition(0);
    }

    public void setFilter(String key, Value value) {
        if (value.isActivated()) mExtends.put(key, value.getV());
        else mExtends.remove(key);
        onRefresh();
    }

    @Override
    public void onRefresh() {
        // 刷新或切換篩選一律清除定位狀態，避免重新搶焦點或重複釘頂
        clearTarget();
        if (isHome()) getHome();
        else getVideo();
    }

    @Override
    public boolean onLoadMore(String page) {
        if (isHome()) return false;
        // 只有掃描中才擋翻頁；釘頂不擋，取消/結束掃描後可繼續下拉翻頁
        if (isPagingBlocked()) return false;
        mScroller.setLoading(true);
        getVideo(getTypeId(), page);
        return true;
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) {
            mViewModel.action(getKey(), item.getAction());
        } else if (item.isFolder()) {
            clearTarget();
            mPages.add(Page.get(item, findPosition()));
            getVideo(item.getVodId(), "1");
        } else {
            if (getSite().isIndex()) CollectActivity.start(getActivity(), item.getVodName());
            else VideoActivity.start(getActivity(), getKey(), item.getVodId(), item.getVodName(), item.getVodPic(), isFolder() ? item.getVodName() : null, false);
        }
    }

    @Override
    public boolean onLongClick(Vod item) {
        CollectActivity.start(getActivity(), item.getVodName());
        return true;
    }

    @Override
    public boolean canBack() {
        if (mPages.isEmpty()) return true;
        mPages.remove(mPage = getLastPage());
        onRefresh();
        return false;
    }

    @Override
    public void onPause() {
        super.onPause();
        // 離開分類頁即停止掃描，回到頁面時不再搶焦點；代次自增讓在飛回呼失效
        mScanning = false;
        mScanToken++;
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
            focusTarget(exact);
            return;
        }
        List<Vod> candidates = TargetMatcher.candidates(result.getList(), mTarget);
        if (candidates.size() == 1) {
            focusCandidate(candidates.get(0));
        } else if (candidates.size() > 1) {
            // 名稱兜底多候選：讓使用者確認，不自動跳疑似項
            showCandidates(candidates, false);
        } else {
            pinTarget();
        }
    }

    private void focusCandidate(Vod item) {
        int index = mAdapter.indexOf(item);
        if (index < 0) {
            pinTarget();
            return;
        }
        focusTarget(index);
    }

    private void showCandidates(List<Vod> candidates, boolean pinned) {
        if (!isAdded()) return;
        List<Vod> items = candidates.size() > 10 ? candidates.subList(0, 10) : candidates;
        String[] labels = new String[items.size()];
        for (int i = 0; i < items.size(); i++) labels[i] = candidateLabel(items.get(i));
        FocusUtil.show(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.locate_choose_candidate)
                .setItems(labels, (dialog, which) -> {
                    if (mTarget == null) return;
                    removePin();
                    focusCandidate(items.get(which));
                })
                .setNegativeButton(R.string.dialog_negative, (dialog, which) -> {
                    if (mTarget == null) return;
                    // 取消候選：回到「未命中 / 直接打開詳情」狀態
                    if (pinned) showActions(R.string.locate_not_found);
                    else pinTarget();
                })
                .create());
    }

    private String candidateLabel(Vod item) {
        StringBuilder builder = new StringBuilder(item.getVodName());
        if (!item.getVodYear().isEmpty()) builder.append(" · ").append(item.getVodYear());
        String extra = item.getVodRemarks().isEmpty() ? item.getVodArea() : item.getVodRemarks();
        if (!extra.isEmpty()) builder.append(" · ").append(extra);
        return builder.toString();
    }

    private void focusTarget(int index) {
        final SearchTarget owner = mTarget;
        final int token = ++mFocusToken;
        mAdapter.setTargetId(owner.getVodId());
        int position = index;
        android.util.Log.d("ScrollTrace", "focusTarget index=" + index + " adapterCount=" + mAdapter.getItemCount() + " target=" + owner.getVodId() + " pin=" + (mPin != null));
        mBinding.recycler.post(() -> {
            if (token != mFocusToken) return;
            if (!isAdded() || getView() == null || mBinding == null || mTarget != owner) return;
            scrollToFocus(position);
        });
        Notify.show(R.string.locate_found);
        // 高亮與「來自搜索」標記 3 秒後淡出；代次 + owner 雙重校驗，避免舊定時器清掉新目標
        App.post(() -> {
            if (mFocusToken == token && mTarget == owner && mAdapter != null) mAdapter.setTargetId(null);
        }, 3 * 1000);
    }

    /**
     * 定位命中時把目標滾到可視區約 1/3 處；只有目標不可見或可見比例過低才校正。
     * 不能用 scrollToPositionWithOffset(position, 0) / 頂端對齊：在可視區上方留下一整行完全越界的
     * 隱藏行後，Glide 圖片異步加載觸發的多次 layout 會拿該行重新錨定，逐行把列表拉回頂部。
     */
    private void scrollToFocus(int position) {
        RecyclerView.LayoutManager manager = mBinding.recycler.getLayoutManager();
        if (manager == null) return;
        boolean visibleEnough = isFocusVisibleEnough(position);
        int offset = mBinding.recycler.getHeight() / 3;
        if (!visibleEnough) {
            if (offset > 0 && manager instanceof LinearLayoutManager) {
                ((LinearLayoutManager) manager).scrollToPositionWithOffset(position, offset);
            } else {
                manager.scrollToPosition(position);
            }
        }
        android.util.Log.d("ScrollTrace", "focusScroll pos=" + position + " alreadyVisible=" + visibleEnough + " offset=" + (visibleEnough ? 0 : offset));
        logFocusVisibleAfterLayout(position);
    }

    /**
     * 目标是否已完整落在 RecyclerView 可视区内，且可见高度比例足够高。
     */
    private boolean isFocusVisibleEnough(int position) {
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
     * 下一次布局完成后记录目标 ViewHolder 的真实可见区域、activated 描边状态与角标文案，
     * 便于真机验收直接对照日志，不依赖 toast 或内部状态推测。
     */
    private void logFocusVisibleAfterLayout(int position) {
        if (mBinding == null) return;
        removeLocateLayoutListener();
        mLocateLayoutListener = new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                removeLocateLayoutListener();
                if (!isAdded() || getView() == null || mBinding == null) return;
                RecyclerView.ViewHolder holder = mBinding.recycler.findViewHolderForAdapterPosition(position);
                if (holder == null) {
                    android.util.Log.d("ScrollTrace", "focusVisible pos=" + position + " holder=false");
                    return;
                }
                Rect targetRect = new Rect();
                boolean targetRectOk = holder.itemView.getGlobalVisibleRect(targetRect);
                Rect recyclerRect = new Rect();
                mBinding.recycler.getGlobalVisibleRect(recyclerRect);
                int itemHeight = holder.itemView.getHeight();
                float ratio = itemHeight > 0 ? targetRect.height() / (float) itemHeight : 0f;
                boolean visible = targetRectOk && recyclerRect.contains(targetRect) && ratio >= 0.99f;
                android.widget.TextView site = holder.itemView.findViewById(R.id.site);
                String badge = site != null && site.getVisibility() == View.VISIBLE ? site.getText().toString() : "";
                android.util.Log.d("ScrollTrace", "focusVisible pos=" + position + " holder=true activated=" + holder.itemView.isActivated() + " badge=" + badge + " ratio=" + ratio + " bounds=" + targetRect.toShortString() + " recycler=" + recyclerRect.toShortString() + " visible=" + visible);
            }
        };
        mBinding.recycler.getViewTreeObserver().addOnGlobalLayoutListener(mLocateLayoutListener);
    }

    private void removeLocateLayoutListener() {
        if (mBinding == null || mLocateLayoutListener == null) return;
        mBinding.recycler.getViewTreeObserver().removeOnGlobalLayoutListener(mLocateLayoutListener);
        mLocateLayoutListener = null;
    }

    private void pinTarget() {
        Site pinSite = Site.get(getKey(), ResUtil.getString(R.string.locate_from_search));
        mPin = mTarget.toVod(pinSite);
        mAdapter.addFirst(mPin);
        mAdapter.setTargetId(mTarget.getVodId());
        mBinding.recycler.post(() -> {
            if (!isAdded() || getView() == null || mBinding == null) return;
            scrollToPosition(0);
        });
        Notify.show(R.string.locate_not_found);
        showActions(R.string.locate_not_found);
    }

    private void showActions(int message) {
        if (!isAdded()) return;
        FocusUtil.show(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.locate_in_category)
                .setMessage(message)
                .setPositiveButton(R.string.locate_continue, (dialog, which) -> startScan())
                .setNeutralButton(R.string.locate_open_detail, (dialog, which) -> openDetail())
                .setNegativeButton(R.string.dialog_negative, null)
                .create());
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
        mScanSize += result.getList().size();
        int exact = TargetMatcher.indexExact(page, mTarget);
        List<Vod> candidates = exact >= 0 ? new ArrayList<>() : TargetMatcher.candidates(page, mTarget);
        appendDedup(page);
        // 接受結果才推進頁碼；setPage 同步的是「已載入的最後一頁」，下次 onLoadMore 用 ++page 正好取下一頁
        mScanPage++;
        mScroller.setPage(mScanPage);
        if (exact >= 0) {
            mScanning = false;
            removePin();
            focusCandidate(page.get(exact));
            return;
        }
        if (candidates.size() == 1) {
            mScanning = false;
            removePin();
            focusCandidate(candidates.get(0));
            return;
        }
        if (candidates.size() > 1) {
            mScanning = false;
            showCandidates(candidates, mPin != null);
            return;
        }
        App.post(() -> nextScan(token), SCAN_INTERVAL);
    }

    /**
     * 掃描追加時以 siteKey + vodId 去重，避免同一條跨頁重複展示（釘頂卡片不參與）。
     */
    private void appendDedup(List<Vod> items) {
        List<Vod> add = new ArrayList<>();
        for (Vod item : items) if (!exists(item) && !exists(add, item)) add.add(item);
        if (!add.isEmpty()) mAdapter.addAll(add);
    }

    private boolean exists(Vod item) {
        for (Vod exist : mAdapter.getItems()) {
            if (exist == mPin) continue;
            if (sameKey(exist, item)) return true;
        }
        return false;
    }

    private boolean exists(List<Vod> items, Vod item) {
        for (Vod exist : items) if (sameKey(exist, item)) return true;
        return false;
    }

    private boolean sameKey(Vod a, Vod b) {
        return a.getSiteKey().equals(b.getSiteKey()) && a.getVodId().equals(b.getVodId());
    }

    private void finishScan(boolean failed) {
        mScanning = false;
        if (!isAdded()) return;
        if (failed) Notify.show(R.string.locate_failed);
        else Notify.show(ResUtil.getString(R.string.locate_scan_end, Math.max(1, mScanRequests)));
        showActions(failed ? R.string.locate_failed : R.string.locate_not_found);
    }

    private void removePin() {
        if (mPin == null) return;
        int index = mAdapter.indexOf(mPin);
        if (index >= 0) mAdapter.removeAt(index);
        mPin = null;
    }

    private void degrade(int message) {
        mScanning = false;
        mTargetPending = false;
        if (mAdapter != null) mAdapter.setTargetId(null);
        Notify.show(message);
        if (!isAdded()) return;
        FocusUtil.show(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.locate_in_category)
                .setMessage(message)
                .setPositiveButton(R.string.locate_open_detail, (dialog, which) -> {
                    openDetail();
                    if (getActivity() != null) getActivity().finish();
                })
                .setNegativeButton(R.string.dialog_negative, null)
                .create());
    }

    private void openDetail() {
        if (mTarget == null || getActivity() == null) return;
        VideoActivity.collect(getActivity(), mTarget.getSiteKey(), mTarget.getVodId(), mTarget.getVodName(), mTarget.getPic());
    }

    private void clearTarget() {
        mScanning = false;
        // 舊目標的所有在飛回呼（首屏 / 掃描 / 高亮定時器）一併作廢
        mScanToken++;
        mFocusToken++;
        removeLocateLayoutListener();
        mTarget = null;
        mPin = null;
        mTargetPending = false;
        if (mAdapter != null) mAdapter.setTargetId(null);
    }

    @Override
    public void onDestroyView() {
        mFocusToken++;
        removeLocateLayoutListener();
        super.onDestroyView();
        mScanning = false;
        // 與電視端對稱：視圖銷毀後不再接收任何在飛回呼（正常生命週期 onPause 已先行覆蓋）
        mScanToken++;
    }
}
