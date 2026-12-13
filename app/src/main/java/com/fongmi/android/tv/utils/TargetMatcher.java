package com.fongmi.android.tv.utils;

import com.fongmi.android.tv.bean.SearchTarget;
import com.fongmi.android.tv.bean.Vod;

import java.util.List;

/**
 * 分類頁中的目標比對。
 * 1. 先用 siteKey + vodId 複合鍵精確命中。
 * 2. 沒有 id 命中時才做名稱兜底，且必須年份/備註/地區相容。
 * 3. 多個候選一律視為未命中（不自動跳到疑似項），由使用者自行判斷。
 */
public class TargetMatcher {

    private static final String PUNCTUATION = "[\\s\\u3000·・:：\\-—_()（）\\[\\]【】,.，。!！?？'\"]";

    public static boolean same(Vod item, SearchTarget target) {
        if (item == null || target == null) return false;
        if (target.getVodId().isEmpty()) return false;
        return target.getVodId().equals(item.getVodId()) && target.getSiteKey().equals(item.getSiteKey());
    }

    /**
     * @return 命中索引；未命中或候選不明確時回傳 -1
     */
    public static int indexOf(List<Vod> items, SearchTarget target) {
        if (items == null || target == null) return -1;
        for (int i = 0; i < items.size(); i++) if (same(items.get(i), target)) return i;
        int found = -1;
        for (int i = 0; i < items.size(); i++) {
            if (!nameHit(items.get(i), target)) continue;
            if (found >= 0) return -1;
            found = i;
        }
        return found;
    }

    private static boolean nameHit(Vod item, SearchTarget target) {
        String name = normalize(item.getVodName());
        if (name.isEmpty() || !name.equals(normalize(target.getVodName()))) return false;
        // 年份：兩邊都有 4 位年份時必須一致
        String year = item.getVodYear();
        String targetYear = target.getYear();
        if (!year.isEmpty() && !targetYear.isEmpty() && !year.equals(targetYear)) return false;
        // 地區：兩邊都有值時必須一致
        String area = item.getVodArea();
        String targetArea = target.getArea();
        if (!area.isEmpty() && !targetArea.isEmpty() && !area.equals(targetArea)) return false;
        // 備註：年份缺失時用備註輔助，兩邊都有備註且互相不包含則視為不同版本
        String remarks = normalize(item.getVodRemarks());
        String targetRemarks = normalize(target.getRemarks());
        if (year.isEmpty() && !remarks.isEmpty() && !targetRemarks.isEmpty()) {
            return remarks.contains(targetRemarks) || targetRemarks.contains(remarks);
        }
        return true;
    }

    public static String normalize(String text) {
        if (text == null) return "";
        return text.replaceAll(PUNCTUATION, "").trim().toLowerCase();
    }
}
