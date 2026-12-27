DROP TABLE IF EXISTS cloud_native_assets;
DROP TABLE IF EXISTS cloud_native_racks;

CREATE TABLE `cloud_native_racks` (
  `rackId` varchar(32) NOT NULL,
  `cloudNative` varchar(45) NOT NULL,
  `deleted` int(11) DEFAULT '0',
  `createTime` timestamp NULL DEFAULT NULL,
  `updateTime` timestamp NULL DEFAULT NULL,
  PRIMARY KEY (`rackId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE `cloud_native_assets` (
  `assetId` varchar(45) NOT NULL,
  `cloudNative` varchar(45) NOT NULL,
  `rackId` varchar(45) NOT NULL,
  `fqdn` varchar(45) DEFAULT NULL,
  `computeType` varchar(45) DEFAULT NULL,
  `reservedResource` varchar(45) NOT NULL,
  `sku` varchar(45) NOT NULL,
  `serial` varchar(45) NOT NULL,
  `tag` varchar(45) DEFAULT NULL,
  `deleted` int(11) DEFAULT '0',
  `createTime` timestamp NULL DEFAULT NULL,
  `updateTime` timestamp NULL DEFAULT NULL,
  PRIMARY KEY (`assetId`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

commit;
