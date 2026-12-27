DROP TABLE IF EXISTS reparo_asset_alert_event_history;
CREATE TABLE `reparo_asset_alert_event_history` (
  assetid varchar(50) NOT NULL COMMENT 'asset identification',
  event_type varchar(50) NOT NULL COMMENT 'sensor/cronus/system',
  sub_type varchar(50) COMMENT 'psu/temp/fan,etc if any',
  faulty_type varchar(50) COMMENT 'faulty type',
  faulty_message varchar(500) COMMENT 'faulty message',
  status varchar(50) COMMENT 'queued/accept/declined',
  createTime timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'event generate time',
  processTime timestamp COMMENT 'when the faulty alert is proceeded',
  batch_num INT NOT NULL COMMENT 'alert aggregation num'
  
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_unicode_ci;

ALTER TABLE `reparo_asset_alert_event_history` ADD INDEX reparo_asset_alert_event_history (`assetid`);