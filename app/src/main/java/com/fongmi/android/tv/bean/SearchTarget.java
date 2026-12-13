package com.fongmi.android.tv.bean;

import android.os.Parcel;
import android.os.Parcelable;
import android.text.TextUtils;

/**
 * 「在分類中定位」的目標上下文。
 * 手機與電視共用，透過 Intent extra 傳給單分類頁。
 * 注意：不能用 {@link Vod#equals(Object)} 判斷目標，Vod.equals 只比較 vodId，
 * 跨站點相同 id 會誤判，必須使用 {@link #key()}（siteKey + vodId 複合鍵）。
 */
public class SearchTarget implements Parcelable {

    private String siteKey;
    private String siteName;
    private String vodId;
    private String vodName;
    private String typeId;
    private String typeName;
    private String year;
    private String remarks;
    private String area;
    private String pic;

    public SearchTarget() {
    }

    public static SearchTarget from(Vod item) {
        SearchTarget target = new SearchTarget();
        if (item == null) return target;
        target.siteKey = item.getSiteKey();
        target.siteName = item.getSiteName();
        target.vodId = item.getVodId();
        target.vodName = item.getVodName();
        target.typeId = item.getTypeId();
        target.typeName = item.getTypeName();
        target.year = item.getVodYear();
        target.remarks = item.getVodRemarks();
        target.area = item.getVodArea();
        target.pic = item.getVodPic();
        return target;
    }

    public String key() {
        return getSiteKey() + "\u0000" + getVodId();
    }

    /**
     * 產生釘在列表頂端的「來自搜尋」卡片，仍保留真實站點與 id，點擊可正常進詳情。
     */
    public Vod toVod(Site site) {
        Vod item = new Vod();
        item.setVodId(getVodId());
        item.setVodName(getVodName());
        item.setTypeName(getTypeName());
        item.setTypeId(getTypeId());
        item.setVodPic(getPic());
        item.setVodRemarks(getRemarks());
        item.setVodYear(getYear());
        item.setVodArea(getArea());
        item.setSite(site);
        return item;
    }

    public boolean isEmpty() {
        return getSiteKey().isEmpty() || getVodId().isEmpty();
    }

    public String getSiteKey() {
        return TextUtils.isEmpty(siteKey) ? "" : siteKey;
    }

    public void setSiteKey(String siteKey) {
        this.siteKey = siteKey;
    }

    public String getSiteName() {
        return TextUtils.isEmpty(siteName) ? "" : siteName;
    }

    public void setSiteName(String siteName) {
        this.siteName = siteName;
    }

    public String getVodId() {
        return TextUtils.isEmpty(vodId) ? "" : vodId;
    }

    public void setVodId(String vodId) {
        this.vodId = vodId;
    }

    public String getVodName() {
        return TextUtils.isEmpty(vodName) ? "" : vodName;
    }

    public void setVodName(String vodName) {
        this.vodName = vodName;
    }

    public String getTypeId() {
        return TextUtils.isEmpty(typeId) ? "" : typeId;
    }

    public void setTypeId(String typeId) {
        this.typeId = typeId;
    }

    public String getTypeName() {
        return TextUtils.isEmpty(typeName) ? "" : typeName;
    }

    public void setTypeName(String typeName) {
        this.typeName = typeName;
    }

    public String getYear() {
        return TextUtils.isEmpty(year) ? "" : year;
    }

    public void setYear(String year) {
        this.year = year;
    }

    public String getRemarks() {
        return TextUtils.isEmpty(remarks) ? "" : remarks;
    }

    public void setRemarks(String remarks) {
        this.remarks = remarks;
    }

    public String getArea() {
        return TextUtils.isEmpty(area) ? "" : area;
    }

    public void setArea(String area) {
        this.area = area;
    }

    public String getPic() {
        return TextUtils.isEmpty(pic) ? "" : pic;
    }

    public void setPic(String pic) {
        this.pic = pic;
    }

    @Override
    public int describeContents() {
        return 0;
    }

    @Override
    public void writeToParcel(Parcel dest, int flags) {
        dest.writeString(this.siteKey);
        dest.writeString(this.siteName);
        dest.writeString(this.vodId);
        dest.writeString(this.vodName);
        dest.writeString(this.typeId);
        dest.writeString(this.typeName);
        dest.writeString(this.year);
        dest.writeString(this.remarks);
        dest.writeString(this.area);
        dest.writeString(this.pic);
    }

    protected SearchTarget(Parcel in) {
        this.siteKey = in.readString();
        this.siteName = in.readString();
        this.vodId = in.readString();
        this.vodName = in.readString();
        this.typeId = in.readString();
        this.typeName = in.readString();
        this.year = in.readString();
        this.remarks = in.readString();
        this.area = in.readString();
        this.pic = in.readString();
    }

    public static final Creator<SearchTarget> CREATOR = new Creator<>() {
        @Override
        public SearchTarget createFromParcel(Parcel source) {
            return new SearchTarget(source);
        }

        @Override
        public SearchTarget[] newArray(int size) {
            return new SearchTarget[size];
        }
    };
}
