DROP TABLE IF EXISTS reparo_restricted_data_assets;

CREATE TABLE reparo_restricted_data_assets (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `assetid` varchar(100) NOT NULL,
  `vpc` varchar(100) DEFAULT NULL,
  `reserved_resource` varchar(100) DEFAULT NULL,
  `date_created` datetime NOT NULL,
   PRIMARY KEY (`id`)
);

commit;