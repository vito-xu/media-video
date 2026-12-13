package com.fongmi.android.tv.db.dao;

import androidx.room.Dao;
import androidx.room.Query;

import com.fongmi.android.tv.bean.History;

import java.util.List;

@Dao
public abstract class HistoryDao extends BaseDao<History> {

    /**
     * 全量历史，按观看时间倒序。
     * 不再做「最近 14 天」过滤，也不按当前配置 cid 过滤：
     * 历史页需要把切换/重建配置后的旧记录一并展示。
     */
    @Query("SELECT * FROM History ORDER BY createTime DESC")
    public abstract List<History> findAll();

    @Query("SELECT * FROM History WHERE cid = :cid ORDER BY createTime DESC")
    public abstract List<History> findAllByCid(int cid);

    @Query("SELECT * FROM History WHERE `key` = :key")
    public abstract History find(String key);

    @Query("SELECT * FROM History WHERE cid = :cid AND vodName = :vodName")
    public abstract List<History> findByName(int cid, String vodName);

    @Query("DELETE FROM History WHERE cid = :cid AND `key` = :key")
    public abstract void delete(int cid, String key);

    @Query("DELETE FROM History WHERE `key` = :key")
    public abstract void deleteByKey(String key);

    @Query("DELETE FROM History WHERE cid = :cid")
    public abstract void delete(int cid);

    @Query("DELETE FROM History")
    public abstract void delete();
}
