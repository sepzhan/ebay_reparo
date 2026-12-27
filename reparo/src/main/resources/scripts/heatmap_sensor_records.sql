DROP TABLE IF EXISTS reparo_heatmap_sensor_records;
CREATE TABLE `reparo_heatmap_sensor_records` (
  assetid varchar(50) NOT NULL COMMENT 'asset identification',
  payload longblob NOT NULL COMMENT 'metrics detail',
  hasAlert boolean NOT NULL COMMENT 'indicate whether has alert',
  record_time timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'when the record added'
  
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_unicode_ci;

ALTER TABLE `reparo_heatmap_sensor_records` ADD INDEX reparo_heatmap_sensor_records (`assetid`);