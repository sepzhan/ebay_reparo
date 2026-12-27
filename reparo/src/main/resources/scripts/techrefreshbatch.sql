DROP TABLE IF EXISTS reparo_techrefresh_batch;
CREATE TABLE `reparo_techrefresh_batch` (
  `batch_id` varchar(100) COLLATE utf8_unicode_ci NOT NULL,
  `tenants` varchar(200) COLLATE utf8_unicode_ci DEFAULT NULL,
  `migration_path` varchar(200) COLLATE utf8_unicode_ci DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `date_modified` datetime NOT NULL,
  `date_notified` datetime DEFAULT NULL,
  `cur_step` varchar(100) COLLATE utf8_unicode_ci NOT NULL DEFAULT 'Scheduled',
  `next_step` varchar(100) COLLATE utf8_unicode_ci DEFAULT NULL,
  `cur_step_date_started` datetime DEFAULT NULL,
  `next_step_date_scheduled` datetime DEFAULT NULL,
  `cur_step_num_of_notification` int(11) DEFAULT '0',
  `total_num_of_notification` int(11) DEFAULT '0',
  `date_ack` datetime DEFAULT NULL,
  `user_ack` varchar(200) COLLATE utf8_unicode_ci DEFAULT NULL,
  PRIMARY KEY (`batch_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_unicode_ci;


CREATE TABLE `reparo_techrefresh_batch` (`batch_id` varchar(100) COLLATE utf8_unicode_ci NOT NULL,`tenants` varchar(200) COLLATE utf8_unicode_ci DEFAULT NULL, `migration_path` varchar(200) COLLATE utf8_unicode_ci DEFAULT NULL,`date_created` datetime NOT NULL,`date_modified` datetime NOT NULL,`date_notified` datetime DEFAULT NULL,`cur_step` varchar(100) COLLATE utf8_unicode_ci NOT NULL DEFAULT 'Scheduled',`next_step` varchar(100) COLLATE utf8_unicode_ci DEFAULT NULL,`cur_step_date_started` datetime DEFAULT NULL,`next_step_date_scheduled` datetime DEFAULT NULL,`cur_step_num_of_notification` int(11) DEFAULT '0',`total_num_of_notification` int(11) DEFAULT '0',PRIMARY KEY (`batch_id`)) ENGINE=InnoDB DEFAULT CHARSET=utf8 COLLATE=utf8_unicode_ci;