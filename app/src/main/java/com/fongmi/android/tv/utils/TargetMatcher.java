package com.fongmi.android.tv.utils;

import com.fongmi.android.tv.bean.SearchTarget;
import com.fongmi.android.tv.bean.Vod;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 分類頁中的目標比對。
 * 1. 先用 siteKey + vodId 複合鍵精確命中。
 * 2. 沒有 id 命中時才做名稱兜底，名稱相同再用年份/地區排除明顯不同的版本。
 * 3. 名稱兜底命中多個時不自動跳轉，交由呼叫端讓使用者確認。
 */
public class TargetMatcher {

    private static final String PUNCTUATION = "[\\s\\u3000·・:：\\-—_()（）\\[\\]【】,.，。!！?？'\"]";
    private static final Pattern YEAR = Pattern.compile("(19|20)\\d{2}");

    public static String key(Vod item) {
        return item == null ? "" : item.getSiteKey() + "\u0000" + item.getVodId();
    }

    /**
     * 分類頁的 item 沒有 site（Vod.site 只由搜尋路徑回填，分類接口不解釋站點），
     * 而一個分類頁只屬於單一站點，因此 item 站點為空時一律視為同一站點；
     * 只有 item 明確帶了不同 siteKey 才拒絕命中。
     */
    public static boolean same(Vod item, SearchTarget target) {
        if (item == null || target == null) return false;
        if (target.getVodId().isEmpty()) return false;
        if (!target.getVodId().equals(item.getVodId())) return false;
        String siteKey = item.getSiteKey();
        return siteKey.isEmpty() || target.getSiteKey().equals(siteKey);
    }

    /**
     * 複合鍵精確命中索引，未命中回傳 -1。
     */
    public static int indexExact(List<Vod> items, SearchTarget target) {
        if (items == null || target == null) return -1;
        for (int i = 0; i < items.size(); i++) if (same(items.get(i), target)) return i;
        return -1;
    }

    /**
     * 名稱兜底候選，按原列表順序、以複合鍵去重；可能為空、單一或多個。
     * 名稱完全相同的多個版本交由呼叫端讓使用者確認。
     */
    public static List<Vod> candidates(List<Vod> items, SearchTarget target) {
        List<Vod> result = new ArrayList<>();
        if (items == null || target == null) return result;
        for (Vod item : items) {
            if (!nameHit(item, target)) continue;
            String key = key(item);
            boolean exists = false;
            for (Vod exist : result) {
                if (key.equals(key(exist))) {
                    exists = true;
                    break;
                }
            }
            if (!exists) result.add(item);
        }
        // 備註/年份/地區吻合度高的排前面，方便使用者選中較可信的候選
        Collections.sort(result, (a, b) -> Integer.compare(score(b, target), score(a, target)));
        return result;
    }

    private static boolean nameHit(Vod item, SearchTarget target) {
        String name = normalize(item.getVodName());
        if (name.isEmpty() || !name.equals(normalize(target.getVodName()))) return false;
        // 年份：抽出 4 位數字比較，能兼容「2020」與「2020年」
        String year = year(item.getVodYear());
        String targetYear = year(target.getYear());
        if (!year.isEmpty() && !targetYear.isEmpty() && !year.equals(targetYear)) return false;
        // 地區：兩邊都有值且互不包含時，視為不同版本；只有一邊有值則放行
        String area = normalize(item.getVodArea());
        String targetArea = normalize(target.getArea());
        if (!area.isEmpty() && !targetArea.isEmpty() && !area.contains(targetArea) && !targetArea.contains(area)) return false;
        // 備註不再作為否決條件（「更新至12集」與「HD中字」幾乎不可能互相包含），只參與排序
        return true;
    }

    private static int score(Vod item, SearchTarget target) {
        int score = 0;
        String remarks = normalize(item.getVodRemarks());
        String targetRemarks = normalize(target.getRemarks());
        if (!remarks.isEmpty() && !targetRemarks.isEmpty() && (remarks.contains(targetRemarks) || targetRemarks.contains(remarks))) score += 2;
        String year = year(item.getVodYear());
        String targetYear = year(target.getYear());
        if (!year.isEmpty() && year.equals(targetYear)) score += 2;
        String area = normalize(item.getVodArea());
        String targetArea = normalize(target.getArea());
        if (!area.isEmpty() && !targetArea.isEmpty() && (area.contains(targetArea) || targetArea.contains(area))) score += 1;
        return score;
    }

    private static String year(String text) {
        if (text == null) return "";
        Matcher matcher = YEAR.matcher(text);
        return matcher.find() ? matcher.group() : "";
    }

    public static String normalize(String text) {
        if (text == null) return "";
        return text.replaceAll(PUNCTUATION, "").trim().toLowerCase();
    }
}
