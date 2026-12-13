package com.fongmi.android.tv.ui.fragment;

import android.os.Bundle;
import android.os.SystemClock;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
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
    private int mScanRequests;
    private int mScanPage;
    private int mScanSize;
    private long mScanDeadline;
    private Vod mPin;
    private Page mPage;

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
        setRecyclerView();
        setViewModel();
    }

    @Override
    protected void initEvent() {
        mBinding.swipeLayout.setOnRefreshListener(this);
        mBinding.recycler.addOnScrollListener(mScroller = new CustomScroller(this));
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
        if ("1".equals(page)) mAdapter.clear();
        if ("1".equals(page) && !mBinding.swipeLayout.isRefreshing()) mBinding.progressLayout.showProgress();
        if (isHome() && "1".equals(page)) setAdapter(getParent().getResult());
        else mViewModel.categoryContent(getKey(), typeId, page, true, mExtends);
    }

    private void setAdapter(Result result) {
        boolean first = mScroller.first();
        int size = result.getList().size();
        mBinding.progressLayout.showContent(first, size);
        mBinding.swipeLayout.setRefreshing(false);
        if (size > 0) addVideo(result);
        mScroller.endLoading(result);
        checkPosition(first);
        checkMore(size);
        handleTarget(result, first, size);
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

    private void checkMore(int count) {
        // 定位模式下不自動翻頁，避免與串行掃描互相干擾
        if (mTarget != null) return;
        if (mScroller.isDisable() || count == 0 || mBinding.recycler.canScrollVertically(1) || mBinding.recycler.getScrollState() > 0 || isHome()) return;
        getVideo(getTypeId(), String.valueOf(mScroller.addPage()));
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
    public void onLoadMore(String page) {
        if (isHome()) return;
        // 定位模式下改由「繼續查找」串行掃描
        if (mTarget != null) return;
        mScroller.setLoading(true);
        getVideo(getTypeId(), page);
    }

    @Override
    public void onItemClick(Vod item) {
        if (item.isAction()) {
            mViewModel.action(getKey(), item.getAction());
        } else if (item.isFolder()) {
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
        // 離開分類頁即停止掃描，回到頁面時不再搶焦點
        mScanning = false;
    }

    /**
     * 返回鍵優先取消掃描；取消成功時回傳 true，呼叫端不退出頁面。
     */
    public boolean cancelLocate() {
        if (!mScanning) return false;
        mScanning = false;
        Notify.show(R.string.locate_cancelled);
        return true;
    }

    // ===== 在分類中定位 =====

    private void handleTarget(Result result, boolean first, int size) {
        if (mTarget == null || !mTargetPending || !first) return;
        mTargetPending = false;
        if (result.hasMsg()) {
            degrade(R.string.locate_failed);
            return;
        }
        if (size == 0) {
            degrade(R.string.locate_no_data);
            return;
        }
        int index = TargetMatcher.indexOf(result.getList(), mTarget);
        if (index >= 0) focusTarget(index);
        else pinTarget();
    }

    private void focusTarget(int index) {
        mAdapter.setTargetKey(mTarget.key());
        int position = index;
        mBinding.recycler.post(() -> scrollToPosition(position));
        Notify.show(R.string.locate_found);
        // 高亮與「來自搜索」標記 3 秒後淡出
        App.post(() -> {
            if (mAdapter != null && mTarget != null) mAdapter.setTargetKey(null);
        }, 3 * 1000);
    }

    private void pinTarget() {
        Site pinSite = Site.get(getKey(), ResUtil.getString(R.string.locate_from_search));
        mPin = mTarget.toVod(pinSite);
        mAdapter.addFirst(mPin);
        mAdapter.setTargetKey(mTarget.key());
        mBinding.recycler.post(() -> scrollToPosition(0));
        Notify.show(R.string.locate_not_found);
        showActions(R.string.locate_not_found);
    }

    private void showActions(int message) {
        if (!isAdded()) return;
        new MaterialAlertDialogBuilder(requireContext())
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
        mScanRequests = 0;
        mScanPage = 1;
        mScanSize = mAdapter.getItemCount();
        mScanDeadline = SystemClock.elapsedRealtime() + SCAN_TIMEOUT;
        nextScan();
    }

    private void nextScan() {
        if (!mScanning || mTarget == null) return;
        if (mScanRequests >= MAX_SCAN_PAGE || mScanSize >= MAX_SCAN_ITEM || SystemClock.elapsedRealtime() > mScanDeadline) {
            finishScan(false);
            return;
        }
        mScanRequests++;
        mViewModel.locateCategory(getKey(), getTypeId(), String.valueOf(++mScanPage), mExtends, this::onScan);
    }

    private void onScan(Result result) {
        if (!mScanning || mTarget == null || mBinding == null) return;
        // 接口失敗或空結果：立即停止，不重試風暴
        if (result.hasMsg() || result.getList().isEmpty()) {
            finishScan(true);
            return;
        }
        mScanSize += result.getList().size();
        int local = TargetMatcher.indexOf(result.getList(), mTarget);
        Vod hit = local < 0 ? null : result.getList().get(local);
        mAdapter.addAll(result.getList());
        if (hit != null) {
            mScanning = false;
            removePin();
            int index = mAdapter.indexOf(hit);
            if (index >= 0) focusTarget(index);
            return;
        }
        App.post(this::nextScan, SCAN_INTERVAL);
    }

    private void finishScan(boolean failed) {
        mScanning = false;
        if (!isAdded()) return;
        if (failed) Notify.show(R.string.locate_failed);
        else Notify.show(ResUtil.getString(R.string.locate_scan_end, mScanRequests));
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
        if (mAdapter != null) mAdapter.setTargetKey(null);
        Notify.show(message);
        if (!isAdded()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.locate_failed)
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
        mTarget = null;
        mPin = null;
        mTargetPending = false;
        if (mAdapter != null) mAdapter.setTargetKey(null);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mScanning = false;
    }
}
