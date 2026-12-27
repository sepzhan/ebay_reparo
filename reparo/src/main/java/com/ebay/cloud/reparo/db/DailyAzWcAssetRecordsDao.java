package com.ebay.cloud.reparo.db;

import com.ebay.cloud.reparo.util.LOG;

public class DailyAzWcAssetRecordsDao {
    private static final DailyAzWcAssetRecordsDao INSTANCE = new DailyAzWcAssetRecordsDao();
    public static DailyAzWcAssetRecordsDao getInstance() { return INSTANCE; }

    public void insertRecord(String statDate, String az, int count) {
        String sql = "INSERT INTO reparo_daily_az_wc_asset_records (stat_date, az, wc_asset_count) VALUES (?, ?, ?)";
        try {
            DBAccess.updateNewDB(sql, statDate, az, count);
        } catch (Exception e) {
            LOG.INFO(this, "Failed to insert record: statDate=" + statDate + ", az=" + az + ", count=" + count+e);
        }
    }
}
