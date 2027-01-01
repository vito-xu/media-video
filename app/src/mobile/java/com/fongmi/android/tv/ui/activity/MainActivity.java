package com.fongmi.android.tv.ui.activity;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.core.content.pm.ShortcutInfoCompat;
import androidx.core.content.pm.ShortcutManagerCompat;
import androidx.core.graphics.drawable.IconCompat;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewbinding.ViewBinding;

import com.fongmi.android.tv.R;
import com.fongmi.android.tv.Updater;
import com.fongmi.android.tv.utils.FocusUtil;
import com.fongmi.android.tv.api.config.LiveConfig;
import com.fongmi.android.tv.api.config.VodConfig;
import com.fongmi.android.tv.api.config.WallConfig;
import com.fongmi.android.tv.bean.Config;
import com.fongmi.android.tv.databinding.ActivityMainBinding;
import com.fongmi.android.tv.db.AppDatabase;
import com.fongmi.android.tv.event.RefreshEvent;
import com.fongmi.android.tv.event.ServerEvent;
import com.fongmi.android.tv.event.StateEvent;
import com.fongmi.android.tv.impl.Callback;
import com.fongmi.android.tv.player.Source;
import com.fongmi.android.tv.receiver.ShortcutReceiver;
import com.fongmi.android.tv.server.Server;
import com.fongmi.android.tv.ui.base.BaseActivity;
import com.fongmi.android.tv.ui.custom.CustomScroller;
import com.fongmi.android.tv.ui.custom.FragmentStateManager;
import com.fongmi.android.tv.ui.fragment.SettingFragment;
import com.fongmi.android.tv.ui.fragment.SettingPlayerFragment;
import com.fongmi.android.tv.ui.fragment.VodFragment;
import com.fongmi.android.tv.utils.FileChooser;
import com.fongmi.android.tv.utils.Notify;
import com.fongmi.android.tv.utils.UrlUtil;
import com.google.android.material.navigation.NavigationBarView;

import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

public class MainActivity extends BaseActivity implements NavigationBarView.OnItemSelectedListener {

    private ActivityMainBinding mBinding;
    private FragmentStateManager mManager;
    private View mLastContentFocus;

    @Override
    protected ViewBinding getBinding() {
        return mBinding = ActivityMainBinding.inflate(getLayoutInflater());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        checkAction(intent);
    }

    @Override
    protected void initView(Bundle savedInstanceState) {
        Updater.get().release().start(this);
        initFragment(savedInstanceState);
        Server.get().start();
        initConfig();
    }

    @Override
    protected void initEvent() {
        mBinding.navigation.setOnItemSelectedListener(this);
        mBinding.navigation.findViewById(R.id.live).setOnLongClickListener(this::addShortcut);
    }

    private void checkAction(Intent intent) {
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            VideoActivity.push(this, intent.getStringExtra(Intent.EXTRA_TEXT));
        } else if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData() != null) {
            if ("text/plain".equals(intent.getType()) || UrlUtil.path(intent.getData()).endsWith(".m3u")) {
                loadLive("file:/" + FileChooser.getPathFromUri(this, intent.getData()));
            } else {
                VideoActivity.push(this, intent.getData().toString());
            }
        }
    }

    private void initFragment(Bundle savedInstanceState) {
        mManager = new FragmentStateManager(mBinding.container, getSupportFragmentManager()) {
            @Override
            public Fragment getItem(int position) {
                if (position == 0) return VodFragment.newInstance();
                if (position == 1) return SettingFragment.newInstance();
                if (position == 2) return SettingPlayerFragment.newInstance();
                return null;
            }
        };
        if (savedInstanceState == null) mManager.change(0);
    }

    private void initConfig() {
        WallConfig.get().init();
        LiveConfig.get().init().load();
        VodConfig.get().init().load(getCallback());
    }

    private Callback getCallback() {
        return new Callback() {
            @Override
            public void success(String result) {
                Notify.show(result);
            }

            @Override
            public void success() {
                checkAction(getIntent());
                RefreshEvent.config();
                RefreshEvent.video();
            }

            @Override
            public void error(String msg) {
                RefreshEvent.config();
                StateEvent.empty();
                Notify.show(msg);
            }
        };
    }

    private void loadLive(String url) {
        LiveConfig.load(Config.find(url, 1), new Callback() {
            @Override
            public void success() {
                openLive();
            }
        });
    }

    private void setNavigation() {
        mBinding.navigation.getMenu().findItem(R.id.vod).setVisible(true);
        mBinding.navigation.getMenu().findItem(R.id.setting).setVisible(true);
        mBinding.navigation.getMenu().findItem(R.id.live).setVisible(LiveConfig.hasUrl());
    }

    private boolean openLive() {
        LiveActivity.start(this);
        return false;
    }

    private boolean addShortcut(View view) {
        ShortcutInfoCompat info = new ShortcutInfoCompat.Builder(this, getString(R.string.nav_live)).setIcon(IconCompat.createWithResource(this, R.mipmap.ic_launcher)).setIntent(new Intent(Intent.ACTION_VIEW, null, this, LiveActivity.class)).setShortLabel(getString(R.string.nav_live)).build();
        PendingIntent pendingIntent = PendingIntent.getBroadcast(this, 0, new Intent(this, ShortcutReceiver.class).setAction(ShortcutReceiver.ACTION), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        ShortcutManagerCompat.requestPinShortcut(this, info, pendingIntent.getIntentSender());
        return true;
    }

    /**
     * 遥控器在 mobile 首页访问底部导航：
     * - 内容区最上方（顶部栏/分类条）继续按上，或按菜单键 → 聚焦当前底部导航项；
     * - 底部导航内按上 → 回到之前的内容焦点（或内容区第一个可聚焦项）。
     * 不改变触摸点击逻辑，仅补充方向键可达性。
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN && handleNavFocusKey(event.getKeyCode())) return true;
        return super.dispatchKeyEvent(event);
    }

    private boolean handleNavFocusKey(int keyCode) {
        View focus = getCurrentFocus();
        if (focus == null) focus = mBinding.navigation.findFocus();
        if (isInside(mBinding.container, focus)) mLastContentFocus = focus;
        if (handleCategoryFocus(focus, keyCode)) return true;
        boolean inNav = isInside(mBinding.navigation, focus);
        if (inNav) {
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                restoreContentFocus();
                return true;
            }
            return false;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SETTINGS) {
            return focusNavigation(focus);
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && handleListDown(focus)) return true;
        if (keyCode == KeyEvent.KEYCODE_DPAD_UP && isInside(mBinding.container, focus)) {
            View up = focus.focusSearch(View.FOCUS_UP);
            if (up == null || up == focus || !isInside(mBinding.container, up)) return focusNavigation(focus);
        }
        return false;
    }

    /**
     * 内容网格/列表按 DOWN：只在同一个竖向列表内移动。
     * 到达已加载的末排时不再把焦点交给底栏或悬浮按钮，而是消费按键并尝试预取下一页；
     * 若下一页到达，后续 DOWN 会继续进入新加载的条目。真实最后一页则停在最后一项。
     */
    private boolean handleListDown(View focus) {
        if (focus == null || !isInside(mBinding.container, focus)) return false;
        RecyclerView list = findVerticalRecycler(focus);
        if (list == null) return false;
        View next = focus.focusSearch(View.FOCUS_DOWN);
        if (next != null && next != focus && isInside(list, next)) return false;
        CustomScroller.requestLoadMore(list);
        return true;
    }

    private RecyclerView findVerticalRecycler(View view) {
        ViewParent p = view.getParent();
        while (p instanceof View) {
            if (p instanceof RecyclerView) {
                RecyclerView rv = (RecyclerView) p;
                RecyclerView.LayoutManager lm = rv.getLayoutManager();
                if (lm instanceof LinearLayoutManager && ((LinearLayoutManager) lm).getOrientation() == RecyclerView.VERTICAL) return rv;
            }
            p = ((View) p).getParent();
        }
        return null;
    }

    /**
     * 首页顶部分类条是横向 RecyclerView，默认焦点搜索在分类项上向下/向上无法离开分类条；
     * 这里明确：向下聚焦内容列表第一项，向上聚焦顶部搜索栏。
     */
    private boolean handleCategoryFocus(View focus, int keyCode) {
        if (focus == null || mBinding.container == null) return false;
        View type = mBinding.container.findViewById(R.id.type);
        if (type == null || !isInside(type, focus)) return false;
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
            RecyclerView list = findVerticalList(mBinding.container);
            View target = firstFocusableDescendant(list);
            if (target != null && target.requestFocus()) return true;
        } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
            View hot = mBinding.container.findViewById(R.id.hot);
            if (hot != null && hot.isShown() && hot.requestFocus()) return true;
        }
        return false;
    }

    private RecyclerView findVerticalList(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof RecyclerView && view.getId() != R.id.type) {
            RecyclerView rv = (RecyclerView) view;
            RecyclerView.LayoutManager lm = rv.getLayoutManager();
            if ((lm instanceof LinearLayoutManager || lm instanceof GridLayoutManager) && ((LinearLayoutManager) lm).getOrientation() == RecyclerView.VERTICAL && rv.getChildCount() > 0) {
                return rv;
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                RecyclerView found = findVerticalList(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }

    private View firstFocusableDescendant(ViewGroup group) {
        if (group == null) return null;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            View found = FocusUtil.findFirstFocusable(child);
            if (found != null) return found;
        }
        return null;
    }

    private boolean focusNavigation(View from) {
        if (from != null && !isInside(mBinding.navigation, from)) mLastContentFocus = from;
        View target = mBinding.navigation.findViewById(mBinding.navigation.getSelectedItemId());
        if (target == null) target = mBinding.navigation.findViewById(R.id.vod);
        if (target == null) target = findFirstFocusable(mBinding.navigation);
        if (target != null && target.requestFocus()) return true;
        return false;
    }

    private boolean restoreContentFocus() {
        View target = mLastContentFocus;
        if (!isUsableContentTarget(target)) target = findListChildFocus();
        if (!isUsableContentTarget(target)) target = findFirstFocusable(mBinding.container);
        if (target == null) return false;
        final View request = target;
        mLastContentFocus = request;
        // 先同步请求一次，再 post 到下一帧兜底（BottomNavigationItemView 可能仍在焦点分发中）
        request.requestFocus();
        request.post(() -> {
            if (request.isAttachedToWindow() && request.isShown() && !request.isFocused()) request.requestFocus();
            if (!request.isFocused()) {
                View fallback = findListChildFocus();
                if (fallback == null) fallback = findFirstFocusable(mBinding.container);
                if (fallback != null) fallback.requestFocus();
            }
        });
        return true;
    }

    private boolean isUsableContentTarget(View view) {
        return view != null && view.isAttachedToWindow() && view.isShown() && view.isEnabled() && isInside(mBinding.container, view);
    }

    private View findListChildFocus() {
        RecyclerView list = findVerticalList(mBinding.container);
        if (list == null) return null;
        View first = FocusUtil.findFirstFocusable(list);
        return first;
    }

    private boolean isInside(View parent, View child) {
        if (parent == null || child == null) return false;
        ViewParent p = child.getParent();
        while (p instanceof View) {
            if (p == parent) return true;
            p = p.getParent();
        }
        return child == parent;
    }

    private View findFirstFocusable(View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) return null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = findFirstFocusable(group.getChildAt(i));
                if (child != null) return child;
            }
        }
        return view.isFocusable() && view.isEnabled() ? view : null;
    }

    public void change(int position) {
        mManager.change(position);
    }

    @Override
    public void onRefreshEvent(RefreshEvent event) {
        super.onRefreshEvent(event);
        if (event.getType().equals(RefreshEvent.Type.CONFIG)) setNavigation();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onServerEvent(ServerEvent event) {
        if (event.getType() != ServerEvent.Type.PUSH) return;
        VideoActivity.push(this, event.getText());
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        if (mBinding.navigation.getSelectedItemId() == item.getItemId()) return false;
        if (item.getItemId() == R.id.vod) return mManager.change(0);
        if (item.getItemId() == R.id.setting) return mManager.change(1);
        if (item.getItemId() == R.id.live) return openLive();
        return false;
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        RefreshEvent.video();
    }

    protected boolean handleBack() {
        return true;
    }

    @Override
    protected void onBackPress() {
        if (!mBinding.navigation.getMenu().findItem(R.id.vod).isVisible()) {
            setNavigation();
        } else if (mManager.isVisible(2)) {
            change(1);
        } else if (mManager.isVisible(1)) {
            mBinding.navigation.setSelectedItemId(R.id.vod);
        } else if (mManager.canBack(0)) {
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        WallConfig.get().clear();
        LiveConfig.get().clear();
        VodConfig.get().clear();
        AppDatabase.backup();
        Source.get().exit();
        Server.get().stop();
    }
}
