DROP TABLE IF EXISTS reparo_asset_alert_event_handle_records;
CREATE TABLE `reparo_asset_alert_event_handle_records` (
  targetid varchar(50) NOT NULL COMMENT 'target identification',
  event_type varchar(50) NOT NULL COMMENT 'sensor/cronus/system',
  sub_type varchar(50) COMMENT 'psu/temp/fan,etc if any',
  detail varchar(500) COMMENT 'action detail',
  status boolean NOT NULL DEFAULT false COMMENT 'indicate whether has been resolved',
  createTime timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'event action generate time'
  
  
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_unicode_ci;

ALTER TABLE `reparo_asset_alert_event_handle_records` ADD INDEX reparo_asset_alert_event_handle_records (`targetid`);