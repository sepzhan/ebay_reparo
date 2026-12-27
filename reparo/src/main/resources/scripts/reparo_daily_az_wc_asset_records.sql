CREATE TABLE reparo_daily_az_wc_asset_records
(
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    stat_date      DATE         NOT NULL,
    az             VARCHAR(100) NOT NULL,
    wc_asset_count INT          NOT NULL DEFAULT 0,
    created_at     DATETIME              DEFAULT CURRENT_TIMESTAMP
);