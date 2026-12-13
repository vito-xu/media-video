package com.fongmi.android.tv.utils;

import com.fongmi.android.tv.bean.Class;
import com.fongmi.android.tv.bean.Result;
import com.fongmi.android.tv.bean.SearchTarget;
import com.fongmi.android.tv.bean.Site;
import com.fongmi.android.tv.model.SiteViewModel;

import java.util.List;

/**
 * 從搜尋結果解析目標所屬分類。
 * 不依賴首頁分類 tab 的白名單，解析成功後直接用單分類打開分類頁。
 */
public class LocateUtil {

    public interface Callback {

        /**
         * 拿到可用的分類（type 1 由 type_id 直出，JS 源由首頁分類名稱匹配）。
         */
        void onFound(Class type);

        /**
         * 站點完全沒有分類線索（多數 JS 源）。
         */
        void onUnknown();

        /**
         * 分類接口失敗或逾時。
         */
        void onError();
    }

    public static void resolve(SiteViewModel viewModel, Site site, SearchTarget target, Callback callback) {
        if (site == null || site.getKey().isEmpty() || target == null || target.isEmpty()) {
            callback.onUnknown();
            return;
        }
        // type 1 採集站：搜尋結果原始 JSON 已帶 type_id，直接使用，最精確
        if (!target.getTypeId().isEmpty()) {
            callback.onFound(type(target.getTypeId(), target.getTypeName()));
            return;
        }
        // 只有 JS/spider 類站點能列出分類；type 1 沒有分類清單，typeName 無法換成 id
        if (site.getType() != 3 && site.getType() != 4) {
            callback.onUnknown();
            return;
        }
        if (target.getTypeName().isEmpty()) {
            callback.onUnknown();
            return;
        }
        viewModel.locateHome(site, (result, failed) -> {
            if (failed) {
                callback.onError();
                return;
            }
            List<Class> types = result.getTypes();
            Class hit = null;
            for (Class item : types) {
                if (TargetMatcher.normalize(item.getTypeName()).equals(TargetMatcher.normalize(target.getTypeName()))) {
                    hit = item;
                    break;
                }
            }
            // 只有一個分類時可安全使用
            if (hit == null && types.size() == 1) hit = types.get(0);
            if (hit == null) callback.onUnknown();
            else callback.onFound(hit);
        });
    }

    private static Class type(String typeId, String typeName) {
        Class type = new Class();
        type.setTypeId(typeId);
        type.setTypeName(typeName);
        return type;
    }
}
