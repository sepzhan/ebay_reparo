DROP TABLE IF EXISTS reparo_cmscleanup_dtusermapping;

CREATE TABLE `reparo_cmscleanup_dtusermapping` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `dedicated_team` varchar(255) NOT NULL,
  `users` varchar(1000) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_cmscleanup_viewobjects;

CREATE TABLE `reparo_cmscleanup_viewobjects` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `type` varchar(255) NOT NULL,
  `display_fields` varchar(1000) DEFAULT NULL,
  `filters` varchar(1000) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_cmscleanup_recordjob;

CREATE TABLE `reparo_cmscleanup_recordjob` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `ip` varchar(100) NOT NULL,
  `asset` varchar(255) DEFAULT NULL,
  `latest_job_id` varchar(100) DEFAULT NULL,
  `cr` varchar(100) DEFAULT NULL,
  `latest_status` varchar(255) DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `user` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_cmscleanup_acl;

CREATE TABLE `reparo_cmscleanup_acl` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `user` varchar(50) NOT NULL,
  `downtime_threshold` int DEFAULT 7,
  `enabled` tinyint(1) DEFAULT NULL,
  PRIMARY KEY (`id`)
);
