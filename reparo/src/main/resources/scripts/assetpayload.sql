DROP TABLE IF EXISTS reparo_asset_payload;
CREATE TABLE `reparo_asset_payload` (
  id bigint(20) NOT NULL AUTO_INCREMENT PRIMARY KEY,
  rack varchar(50) NOT NULL COMMENT 'rack identification',
  assetid varchar(50) NOT NULL COMMENT 'asset identification',
  payload longblob NOT NULL COMMENT 'payload',
  createTime timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'operation execute time',
  last_report timestamp NOT NULL COMMENT 'indicate when payload was sent to foreman'
  
  
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_unicode_ci;

ALTER TABLE `reparo_asset_payload` ADD INDEX reparo_asset_payload_index (`assetid`);
