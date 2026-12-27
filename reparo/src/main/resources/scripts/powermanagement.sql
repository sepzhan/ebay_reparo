DROP TABLE IF EXISTS reparo_powermanaged_assets;

CREATE TABLE `reparo_powermanaged_assets` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `assetid` varchar(45) NOT NULL,
  `rackid` varchar(100) NOT NULL,
  `lomip` varchar(45) DEFAULT NULL,
  `type` varchar(100) DEFAULT NULL,
  `reserved_resource` varchar(100) DEFAULT NULL,
  `sites` varchar(100) DEFAULT NULL,
  `breakfix` varchar(100) DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `date_modified` datetime DEFAULT NULL,
  `created_by` varchar(100) NOT NULL,
  `dryrun` varchar(10) DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
  `hwdiag_job_id` varchar(255) DEFAULT NULL,
  `notes` varchar(255) DEFAULT NULL,
  `status` varchar(100) DEFAULT NULL,
  `date_powered_off` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_warmcache_powerusage;

CREATE TABLE `reparo_warmcache_powerusage` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `rackid` varchar(100) NOT NULL,
  `sku` varchar(100) DEFAULT NULL,
  `reserved_resource` varchar(100) DEFAULT NULL,
  `asset_count` int(11) DEFAULT NULL,
  `power_watts` int(11) DEFAULT NULL,
  `delta_power` int(11) DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `date_modified` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
);