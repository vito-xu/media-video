package com.fongmi.android.tv.gson;

import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;

/**
 * 分類 id 的寬鬆解析器。
 * 部分採集站的 type_id 是數字、部分是字串、部分缺失或結構異常，
 * 這裡統一轉成字串，遇到無法識別的結構直接跳過，避免整頁搜尋解析失敗。
 */
public class TypeIdAdapter extends TypeAdapter<String> {

    @Override
    public void write(JsonWriter out, String value) throws IOException {
        if (value == null) out.nullValue();
        else out.value(value);
    }

    @Override
    public String read(JsonReader in) throws IOException {
        JsonToken token = in.peek();
        switch (token) {
            case NULL:
                in.nextNull();
                return "";
            case NUMBER:
                // 數字 id 直接當字串回傳
                return in.nextString();
            case STRING:
                return in.nextString().trim();
            case BOOLEAN:
                return String.valueOf(in.nextBoolean());
            default:
                // 物件/陣列等非預期結構，跳過但不讓整份資料解析失敗
                in.skipValue();
                return "";
        }
    }
}
