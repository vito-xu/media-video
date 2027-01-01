package com.fongmi.android.tv.utils;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.recyclerview.widget.RecyclerView;
import androidx.viewpager.widget.ViewPager;

import com.fongmi.android.tv.Product;
import com.fongmi.android.tv.R;

/**
 * mobile 形态的遥控器焦点高亮工具。
 *
 * <p>mobile 资源大多只针对触摸设计：clickable 控件虽然默认可获得焦点，但背景/前景都没有
 * state_focused 样式，电视上用实体遥控器移动焦点时看不到当前位置。
 *
 * <p>样式参考 Android TV 官方 Focus system 指南与本仓库 leanback 资源：仅用细白描边 +
 * 轻微放大/抬升，不再叠加高饱和色块；白描边外侧加 1.5dp 暗色细边，保证在浅色弹窗上同样可见。
 * - 未聚焦透明，不改变原背景、ripple 与触摸交互；
 * - 小控件/卡片聚焦时 1.04x 放大并抬升 4dp 阴影；整行 match_parent/weight 控件只描边不变形；
 * - 已选中状态仍由各页面原有 activated/selected 样式（如黄色文字）表达，焦点与选中分离。
 * leanback 形态已有自己的 selector，不启用。</p>
 */
public final class FocusUtil {

    private static final int FOCUS_OUTER = 0xCC000000;
    private static final float FOCUS_SCALE = 1.04f;

    private FocusUtil() {
    }

    /** 仅 mobile 形态启用（leanback 已有原生焦点 selector）。 */
    public static boolean isMobile() {
        return Product.getDeviceType() == 1;
    }

    /**
     * 判断一个视图是否需要叠加焦点框（纯逻辑，便于单测）。
     */
    public static boolean shouldDecorate(boolean focusable, boolean clickable, boolean hasForeground, boolean managed) {
        return (focusable || clickable) && !managed && !hasForeground;
    }

    /**
     * 判断布局尺寸是否适合做聚焦缩放（整行/带权重布局只做描边，避免撑出屏幕或被裁剪）。
     */
    public static boolean canScaleLayout(int width, float weight) {
        if (weight > 0) return false;
        return width != ViewGroup.LayoutParams.MATCH_PARENT && width != 0;
    }

    /**
     * 递归为视图树中的可聚焦/可点击控件安装焦点高亮，并为 RecyclerView 挂上后续 item 监听。
     */
    public static void install(@Nullable View root) {
        if (root == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isMobile()) return;
        installFocusObserver(root);
        explore(root);
    }

    /**
     * 全局焦点监听：任一控件获得焦点后，把它所在的所有滚动容器逐级滚动到完整可见。
     * 遥控器走 focusSearch/requestChildFocus 时 RecyclerView/NestedScrollView 只保证焦点“部分可见”，
     * 卡片缩放后底部会被裁切；这里统一按完整 bounds + 安全边距校正。
     */
    private static void installFocusObserver(View root) {
        if (Boolean.TRUE.equals(root.getTag(R.id.tag_focus_observer))) return;
        if (!root.isAttachedToWindow()) {
            // ViewTreeObserver 在未 attach 时注册的监听可能不会合并到窗口根，等 attach 后再安装
            root.post(() -> installFocusObserver(root));
            return;
        }
        root.setTag(R.id.tag_focus_observer, Boolean.TRUE);
        root.getViewTreeObserver().addOnGlobalFocusChangeListener(new ViewTreeObserver.OnGlobalFocusChangeListener() {
            @Override
            public void onGlobalFocusChanged(View oldFocus, View newFocus) {
                if (newFocus == null) return;
                newFocus.post(() -> ensureVisible(newFocus));
            }
        });
    }

    /**
     * 纯逻辑：计算让 [start,end] 完整落入 [viewportStart,viewportEnd]（各留 margin）所需的滚动增量。
     * 返回值 >0 表示内容向上滚（显示更靠后的内容），<0 表示内容向下滚。
     */
    public static int scrollDelta(int start, int end, int viewportStart, int viewportEnd, int margin) {
        int min = viewportStart + margin;
        int max = viewportEnd - margin;
        if (max <= min) {
            min = viewportStart;
            max = viewportEnd;
        }
        if (end - start > max - min) return start - min;
        if (start < min) return start - min;
        if (end > max) return end - max;
        return 0;
    }

    /** 获取焦点控件时让其完整可见（遍历所有祖先滚动容器，支持嵌套）。 */
    public static void ensureVisible(@Nullable View view) {
        if (view == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isMobile()) return;
        if (!view.isAttachedToWindow() || !view.isShown()) return;
        int margin = Math.max(8, Math.round(16f * view.getResources().getDisplayMetrics().density));
        View current = view;
        ViewParent parent = view.getParent();
        while (parent instanceof View) {
            View p = (View) parent;
            if (p instanceof RecyclerView) {
                scrollRecyclerToShow((RecyclerView) p, view, margin);
            } else if (p instanceof NestedScrollView || p instanceof ScrollView) {
                scrollViewToShow((ViewGroup) p, view, margin, true);
            } else if (p instanceof HorizontalScrollView) {
                scrollViewToShow((ViewGroup) p, view, margin, false);
            }
            parent = p.getParent();
        }
    }

    private static View currentChild(ViewGroup ancestor, View descendant) {
        View child = descendant;
        ViewParent parent = child.getParent();
        while (parent instanceof View && parent != ancestor) {
            child = (View) parent;
            parent = child.getParent();
        }
        return parent == ancestor ? child : null;
    }

    private static void scrollRecyclerToShow(RecyclerView rv, View descendant, int margin) {
        RecyclerView.LayoutManager lm = rv.getLayoutManager();
        if (lm == null || rv.getWidth() == 0 || rv.getHeight() == 0) return;
        View child = currentChild(rv, descendant);
        if (child == null) return;
        Rect rect = new Rect(0, 0, child.getWidth(), child.getHeight());
        rv.offsetDescendantRectToMyCoords(child, rect);
        if (lm.canScrollHorizontally()) {
            int dx = scrollDelta(rect.left, rect.right, rv.getPaddingLeft(), rv.getWidth() - rv.getPaddingRight(), margin);
            if (dx != 0) rv.scrollBy(dx, 0);
        } else if (lm.canScrollVertically()) {
            int dy = scrollDelta(rect.top, rect.bottom, rv.getPaddingTop(), rv.getHeight() - rv.getPaddingBottom(), margin);
            if (dy != 0) rv.scrollBy(0, dy);
        }
    }

    private static void scrollViewToShow(ViewGroup scroll, View descendant, int margin, boolean vertical) {
        if (scroll.getWidth() == 0 || scroll.getHeight() == 0) return;
        Rect rect = new Rect(0, 0, descendant.getWidth(), descendant.getHeight());
        scroll.offsetDescendantRectToMyCoords(descendant, rect);
        if (vertical) {
            int dy = scrollDelta(rect.top, rect.bottom, scroll.getPaddingTop(), scroll.getHeight() - scroll.getPaddingBottom(), margin);
            if (dy != 0) scroll.scrollBy(0, dy);
        } else {
            int dx = scrollDelta(rect.left, rect.right, scroll.getPaddingLeft(), scroll.getWidth() - scroll.getPaddingRight(), margin);
            if (dx != 0) scroll.scrollBy(dx, 0);
        }
    }

    /** 查找视图树中第一个可见且可聚焦的子视图（用于遥控器键盘导航落点）。 */
    public static View findFirstFocusable(View view) {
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

    /** 为 Dialog 窗口（AlertDialog / BottomSheet / SideSheet 等）安装焦点高亮。 */
    public static void install(@Nullable Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        View decor = dialog.getWindow().getDecorView();
        install(decor);
        // AlertDialog 的 setItems/setSingleChoiceItems 列表在 show 后才完成布局，
        // post 一次把 ListView 行改为可聚焦行（逐行显示焦点框），避免焦点停在整块列表上。
        decor.post(() -> {
            install(decor);
            setupDialogLists(decor);
        });
    }

    /** 显示 AlertDialog 并在窗口挂载后安装焦点高亮（用于 MaterialAlertDialogBuilder 一次性弹窗）。 */
    public static void show(@Nullable Dialog dialog) {
        if (dialog == null) return;
        dialog.setOnShowListener(d -> install(dialog));
        dialog.show();
    }

    /** 由调用方自行管理焦点框的视图（例如播放页视频容器）不参与通用安装。 */
    public static void markManaged(@Nullable View view) {
        if (view == null) return;
        view.setTag(R.id.tag_focus_managed, Boolean.TRUE);
    }

    public static boolean isManaged(@Nullable View view) {
        return view != null && Boolean.TRUE.equals(view.getTag(R.id.tag_focus_managed));
    }

    /**
     * 开启/关闭已安装的通用焦点框（只在 cares 的 View 上操作，不覆盖已有 selector）。
     */
    public static void setRingEnabled(@Nullable View view, boolean enabled) {
        if (view == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !isMobile()) return;
        if (enabled) {
            ensureRing(view);
        } else if (Boolean.TRUE.equals(view.getTag(R.id.tag_focus_ring))) {
            Drawable foreground = view.getForeground();
            if (foreground instanceof LayerDrawable && ((LayerDrawable) foreground).getNumberOfLayers() == 2) {
                Drawable existing = ((LayerDrawable) foreground).getDrawable(0);
                view.setForeground(existing);
            } else {
                view.setForeground(null);
            }
            view.setTag(R.id.tag_focus_ring, null);
        }
    }

    private static void setupDialogLists(View view) {
        if (view == null || !isMobile()) return;
        if (view instanceof ListView) {
            enhanceListView((ListView) view);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) setupDialogLists(group.getChildAt(i));
        }
    }

    private static void enhanceListView(ListView listView) {
        if (listView.getAdapter() == null) return;
        listView.setFocusable(false);
        if (!Boolean.TRUE.equals(listView.getTag(R.id.tag_focus_list))) {
            listView.setTag(R.id.tag_focus_list, Boolean.TRUE);
            listView.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                @Override
                public void onChildViewAdded(View parent, View child) {
                    decorateListChild(listView, child);
                }

                @Override
                public void onChildViewRemoved(View parent, View child) {
                }
            });
        }
        for (int i = 0; i < listView.getChildCount(); i++) decorateListChild(listView, listView.getChildAt(i));
        if (listView.getChildCount() == 0) return;
        int checked = listView.getCheckedItemPosition();
        int childIndex = checked == AdapterView.INVALID_POSITION ? 0 : checked - listView.getFirstVisiblePosition();
        if (childIndex < 0 || childIndex >= listView.getChildCount()) childIndex = 0;
        final View target = listView.getChildAt(childIndex);
        if (target != null) target.post(target::requestFocus);
    }

    private static void decorateListChild(ListView listView, View child) {
        if (child == null) return;
        child.setFocusable(true);
        if (!Boolean.TRUE.equals(child.getTag(R.id.tag_focus_list_child))) {
            child.setTag(R.id.tag_focus_list_child, Boolean.TRUE);
            child.setOnClickListener(v -> {
                int position = listView.getPositionForView(v);
                if (position != AdapterView.INVALID_POSITION) listView.performItemClick(v, position, listView.getItemIdAtPosition(position));
            });
        }
        enhance(child);
    }

    private static void explore(View view) {
        if (view == null) return;
        enhance(view);
        if (view instanceof RecyclerView && !Boolean.TRUE.equals(view.getTag(R.id.tag_focus_recycler))) {
            view.setTag(R.id.tag_focus_recycler, Boolean.TRUE);
            ((RecyclerView) view).addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                @Override
                public void onChildViewAttachedToWindow(@NonNull View child) {
                    explore(child);
                    // bind/点击监听可能在 attach 同帧稍后才设置，下一帧补扫一次确保控件有焦点框
                    child.post(() -> explore(child));
                }

                @Override
                public void onChildViewDetachedFromWindow(@NonNull View child) {
                }
            });
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) explore(group.getChildAt(i));
        }
    }

    private static void enhance(View view) {
        if (isManaged(view)) return;
        // 滚动容器本身不叠加焦点框，也不允许抢占 item 焦点（焦点应落在具体条目/控件上）
        if (view instanceof RecyclerView || view instanceof ViewPager || view instanceof NestedScrollView
                || view instanceof ScrollView || view instanceof HorizontalScrollView) {
            if (view.isFocusable() || view.isFocusableInTouchMode()) {
                if (view.isFocusableInTouchMode()) view.setFocusableInTouchMode(false);
                view.setFocusable(false);
            }
            return;
        }
        // 部分 mobile 控件只设了 clickable，明确补上 focusable，保证遥控器能选中
        if (view.isClickable() && !view.isFocusable()) view.setFocusable(true);
        boolean interactive = view.isFocusable() || view.isClickable();
        if (!interactive) return;
        // shape_item / shape_accent / selector_item_round 等背景本身已带 focused 态，
        // 不再叠前景焦点框，避免出现双层边框。
        if (!(view.getBackground() instanceof StateListDrawable)) ensureRing(view);
        if (!Boolean.TRUE.equals(view.getTag(R.id.tag_focus_motion))) {
            view.setTag(R.id.tag_focus_motion, Boolean.TRUE);
            applyMotion(view);
        }
    }

    /**
     * 保证视图聚焦时有一致的焦点框：
     * - 无前景：直接设置焦点 StateListDrawable；
     * - 已有前景（Selector / Ripple / MaterialButton）：把原前景与焦点框叠成 LayerDrawable，
     *   既保留原有 pressed/activated 效果，又能显示聚焦边框。
     */
    private static void ensureRing(View view) {
        if (Boolean.TRUE.equals(view.getTag(R.id.tag_focus_ring))) return;
        Drawable overlay = createOverlay(view.getContext());
        Drawable existing = view.getForeground();
        if (existing == null) {
            view.setForeground(overlay);
        } else {
            view.setForeground(new LayerDrawable(new Drawable[]{existing, overlay}));
        }
        view.setTag(R.id.tag_focus_ring, Boolean.TRUE);
    }

    private static void applyMotion(View view) {
        if (!canScale(view)) return;
        if (view.getStateListAnimator() != null) return;
        float density = view.getResources().getDisplayMetrics().density;
        ObjectAnimator scaleX = ObjectAnimator.ofFloat(view, View.SCALE_X, FOCUS_SCALE);
        ObjectAnimator scaleY = ObjectAnimator.ofFloat(view, View.SCALE_Y, FOCUS_SCALE);
        ObjectAnimator lift = ObjectAnimator.ofFloat(view, View.TRANSLATION_Z, 4f * density);
        AnimatorSet focused = new AnimatorSet();
        focused.playTogether(scaleX, scaleY, lift);
        focused.setDuration(100);

        ObjectAnimator restoreX = ObjectAnimator.ofFloat(view, View.SCALE_X, 1f);
        ObjectAnimator restoreY = ObjectAnimator.ofFloat(view, View.SCALE_Y, 1f);
        ObjectAnimator drop = ObjectAnimator.ofFloat(view, View.TRANSLATION_Z, 0f);
        AnimatorSet normal = new AnimatorSet();
        normal.playTogether(restoreX, restoreY, drop);
        normal.setDuration(80);

        StateListAnimator animator = new StateListAnimator();
        animator.addState(new int[]{android.R.attr.state_focused}, focused);
        animator.addState(new int[]{}, normal);
        view.setStateListAnimator(animator);
    }

    private static boolean canScale(View view) {
        if (view instanceof RecyclerView || view instanceof ScrollView || view instanceof NestedScrollView
                || view instanceof HorizontalScrollView || view instanceof ViewPager
                || view instanceof EditText || view instanceof SeekBar) {
            return false;
        }
        if (view.getClass().getName().contains("Slider")) return false;
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp == null) return false;
        float weight = lp instanceof LinearLayout.LayoutParams ? ((LinearLayout.LayoutParams) lp).weight : 0f;
        return canScaleLayout(lp.width, weight);
    }

    private static Drawable createOverlay(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        int radius = Math.round(8 * density);
        int edge = Math.max(1, Math.round(1.5f * density));
        int stroke = Math.max(2, Math.round(2 * density));

        // 外侧 1.5dp 暗色细边：深色壁纸上被白边覆盖，浅色弹窗上提供清晰轮廓
        GradientDrawable outer = new GradientDrawable();
        outer.setShape(GradientDrawable.RECTANGLE);
        outer.setCornerRadius(radius + edge);
        outer.setColor(Color.TRANSPARENT);
        outer.setStroke(edge, FOCUS_OUTER);

        // 内侧 2dp 纯白细框，不加色块填充，避免和 activated/selected 的黄色语义混淆
        GradientDrawable inner = new GradientDrawable();
        inner.setShape(GradientDrawable.RECTANGLE);
        inner.setCornerRadius(radius);
        inner.setColor(Color.TRANSPARENT);
        inner.setStroke(stroke, Color.WHITE);

        LayerDrawable layers = new LayerDrawable(new Drawable[]{outer, inner});
        layers.setLayerInset(1, edge, edge, edge, edge);

        StateListDrawable selector = new StateListDrawable();
        selector.addState(new int[]{android.R.attr.state_focused}, layers);
        selector.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
        return selector;
    }
}
