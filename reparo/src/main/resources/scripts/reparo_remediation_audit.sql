DROP TABLE IF EXISTS reparo_remediation_audit;

CREATE TABLE `reparo_remediation_audit` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `asset_id` varchar(20) NOT NULL,
  `old_status` varchar(20) NOT NULL,
  `new_status` varchar(20) NOT NULL,
  `user_id` varchar(300) NOT NULL,
  `comment` varchar(500) DEFAULT NULL,
  `change_time` datetime NOT NULL,
  `audit_time` datetime NOT NULL,
  PRIMARY KEY (`id`)
) ;

commit;