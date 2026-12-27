DROP TABLE IF EXISTS reparo_maf_accesslist;
 
CREATE TABLE `reparo_maf_accesslist` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `reserved_resource` varchar(100) DEFAULT NULL,
  `userlist` varchar(2000) DEFAULT NULL,
   PRIMARY KEY (`id`)
);
 
DROP TABLE IF EXISTS reparo_maf_maintenance_types;
 
CREATE TABLE `reparo_maf_maintenance_types` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `name` varchar(255) NOT NULL,
  `description` varchar(2000) DEFAULT NULL,
  `tasks` varchar(255) DEFAULT NULL,
  `command` varchar(255) DEFAULT NULL,
  `cr_category` varchar(255) DEFAULT NULL,
  `cr_type` varchar(255) DEFAULT NULL,
  `cr_subtype` varchar(255) DEFAULT NULL,
   PRIMARY KEY (`id`)
);
 
DROP TABLE IF EXISTS reparo_maf_jobs;
 
CREATE TABLE `reparo_maf_jobs` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `profile_id` int(11) unsigned NOT NULL,
  `name` varchar(255) DEFAULT NULL,
  `description` mediumtext DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `created_by` varchar(100) NOT NULL,
  `status` varchar(100) DEFAULT NULL,
  `cancel_reason` varchar(255) DEFAULT NULL,
  `max_failures` int(11) unsigned DEFAULT NULL,
  `skip_pools` varchar(3000) DEFAULT NULL,
  `shutdown_option` varchar(100) DEFAULT NULL,
  `decom_type` varchar(100) DEFAULT NULL,
  `ref_cr` varchar(1000) DEFAULT NULL,
  `drain_type` varchar(100) DEFAULT NULL,
  `nudata_markdown_jobid` varchar(100) DEFAULT NULL,
  `nudata_markup_jobid` varchar(100) DEFAULT NULL,
  `nudata_job_status` varchar(100) DEFAULT NULL,
  `nudata_job_created` datetime DEFAULT NULL,
  `rollback_due_date` datetime DEFAULT NULL,
  `healthcheck_option` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_nudata_jobs;

CREATE TABLE `reparo_maf_nudata_jobs` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `njid` int(11) unsigned NOT NULL,
  `vpc` varchar(255) DEFAULT NULL,
  `date_created` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
);
 
DROP TABLE IF EXISTS reparo_maf_profiles;
 
CREATE TABLE `reparo_maf_profiles` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `maintenance_type_id` int(11) unsigned DEFAULT NULL,
  `command` varchar(2000) DEFAULT NULL,
  `name` varchar(255) NOT NULL,
  `description` varchar(255) DEFAULT NULL,
  `input_source` varchar(100) NOT NULL,
  `cms_query` varchar(255) DEFAULT NULL,
  `host_list` mediumtext DEFAULT NULL,
  `asset_type` varchar(100) DEFAULT NULL,
  `reserved_resource` varchar(100) DEFAULT NULL,
  `allowed_users` varchar(255) DEFAULT NULL,
  `access_id` int(11) unsigned DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `created_by` varchar(100) NOT NULL,
  `status` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);
 
DROP TABLE IF EXISTS reparo_maf_schedule;
 
CREATE TABLE `reparo_maf_schedule` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `job_id` int(11) unsigned DEFAULT NULL,
  `cr_transaction_id` varchar(255) DEFAULT NULL,
  `cr` varchar(100) DEFAULT NULL,
  `schedule_start` datetime DEFAULT NULL,
  `schedule_duration_min` int(11) DEFAULT NULL,
  `status` varchar(100) DEFAULT NULL,
  `date_modified` datetime NOT NULL,
  `modified_by` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);
 
DROP TABLE IF EXISTS reparo_maf_nodes;
 
CREATE TABLE `reparo_maf_nodes` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `schedule_id` int(11) unsigned DEFAULT NULL,
  `maintenance_type_id` int(11) unsigned DEFAULT NULL,
  `fqdn` varchar(100) DEFAULT NULL,
  `assetid` varchar(100) DEFAULT NULL,
  `az` varchar(100) DEFAULT NULL,
  `vpc` varchar(100) DEFAULT NULL,
  `type` varchar(100) DEFAULT NULL,
  `reserved_resource` varchar(100) DEFAULT NULL,
  `status` varchar(100) DEFAULT NULL,
  `start_time` datetime DEFAULT NULL,
  `end_time` datetime DEFAULT NULL,
  `date_notified` datetime DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `date_modified` datetime DEFAULT NULL,
  `reparo_job_id` varchar(255) DEFAULT NULL,
  `modified_by` varchar(100) DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
  `reschedule_reason` varchar(255) DEFAULT NULL,
  `nova_disable_status` varchar(100) DEFAULT NULL,
  `breakfix` varchar(100) DEFAULT NULL,
  `breakfix_status` varchar(255) DEFAULT NULL,
  `recom_status` varchar(100) DEFAULT NULL,
  `tess_jira` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_hwdiag_failures;
 
CREATE TABLE `reparo_hwdiag_failures` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `asset_id` varchar(100) NOT NULL,
  `job_id` varchar(255) DEFAULT NULL,
  `failure_msg` varchar(2000) DEFAULT NULL,
  `date_created` datetime NOT NULL,
   PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_vm_details;

CREATE TABLE `reparo_maf_vm_details` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `vm_fqdn` varchar(255) NOT NULL,
  `vm_ip` varchar(255) NOT NULL,
  `uuid` varchar(255) DEFAULT NULL,
  `az` varchar(64) NOT NULL,
  `hv_fqdn` varchar(255) DEFAULT NULL,
  `admin_status` varchar(255) DEFAULT NULL,
  `nova_status` varchar(255) DEFAULT NULL,
  `ping_status` varchar(255) NOT NULL,
  `app_service` varchar(255) DEFAULT NULL,
  `lock_status` varchar(255) DEFAULT NULL,
  `lock_id` varchar(255) DEFAULT NULL,
  `lb` varchar(255) DEFAULT NULL,
  `pool_member_status` varchar(2000) DEFAULT NULL,
  `nugget` varchar(255) DEFAULT NULL,
  `status` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_failures;

CREATE TABLE `reparo_maf_failures` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `node_id` int(11) unsigned NOT NULL,
  `hostname` varchar(255) NOT NULL,
  `type` varchar(100) DEFAULT NULL,
  `message` varchar(255) NOT NULL,
  `date_created` datetime NOT NULL,
  `date_modified` datetime NOT NULL,
  `fixed_by` varchar(100) DEFAULT NULL,
  `status` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_project2users;

CREATE TABLE `reparo_maf_project2users` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `project_name` varchar(255) DEFAULT NULL,
  `members` mediumtext DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_rules;

CREATE TABLE `reparo_maf_rules` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `namespace` varchar(255) DEFAULT NULL,
  `annotation_attribute` varchar(255) DEFAULT NULL,
  `annotation_value` varchar(255) DEFAULT NULL,
  `max_down_pods` varchar(25) DEFAULT NULL,
  `wait_time` int(11) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_tess_blacklist;

CREATE TABLE `reparo_maf_tess_blacklist` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `type` varchar(100) NOT NULL,
  `value` varchar(255) NOT NULL,
  `date_created` datetime NOT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_mf_shark_monitor;

CREATE TABLE `reparo_mf_shark_monitor` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `shark_name` varchar(255) NOT NULL,
  `start_time` datetime NOT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_proactive_health_scan;

CREATE TABLE `reparo_maf_proactive_health_scan` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `rackid` varchar(100) NOT NULL,
  `reserved_resource` varchar(255) DEFAULT NULL,
  `previous_run` datetime DEFAULT NULL,
  `previous_status` varchar(100) DEFAULT NULL,
  `previous_failed_pools` mediumtext DEFAULT NULL,
  `latest_job` varchar(100) DEFAULT NULL,
  `latest_start_time` datetime DEFAULT NULL,
  `latest_end_time` datetime DEFAULT NULL,
  `latest_status` varchar(100) DEFAULT NULL,
  `latest_failed_pools` mediumtext DEFAULT NULL,
  `failed_health_monitors` mediumtext DEFAULT NULL,
  `latest_triggered_by` varchar(100) DEFAULT NULL,
  `overall_status` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_unhealthy_pools;

CREATE TABLE `reparo_maf_unhealthy_pools` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `pool` varchar(255) NOT NULL,
  `domain` varchar(100) DEFAULT NULL,
  `namespace` varchar(100) DEFAULT NULL,
  `type` varchar(100) DEFAULT NULL,
  `targeted` varchar(25) DEFAULT NULL,
  `threshold` varchar(25) DEFAULT NULL,
  `last_identified` datetime DEFAULT NULL,
  `users` mediumtext DEFAULT NULL,
  `jira_project` varchar(100) DEFAULT NULL,
  `action` varchar(100) DEFAULT NULL,
  `last_notified` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_scan_tess_failures;

CREATE TABLE `reparo_maf_scan_tess_failures` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `assetid` varchar(255) NOT NULL,
  `tess_call_type` varchar(100) NOT NULL,
  `error_msg` varchar(2000) NOT NULL,
  `last_identified` datetime DEFAULT NULL,
  `added_by` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_emails;

CREATE TABLE `reparo_maf_emails` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `job_id` int(11) unsigned DEFAULT NULL,
  `subject` varchar(255) NOT NULL,
  `maint_type` varchar(255) NOT NULL,
  `date_created` datetime NOT NULL,
  `target` varchar(2000) NOT NULL,
  `assets` varchar(2000) DEFAULT NULL,
  `vms_pods` varchar(3000) DEFAULT NULL,
  `pools_namespaces` varchar(3000) DEFAULT NULL,
  `start` varchar(255) NOT NULL,
  `end` varchar(255) NOT NULL,
  `email_to` mediumtext NOT NULL,
  `contact` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_breakfix;

CREATE TABLE `reparo_maf_breakfix` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `assetid` varchar(100) NOT NULL,
  `breakfix` varchar(100) NOT NULL,
  `breakfix_status` varchar(100) NOT NULL,
  `date_created` datetime NOT NULL,
  `date_modified` datetime NOT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_healthmonitor;

CREATE TABLE `reparo_maf_healthmonitor` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `maf_job_id` int(11) unsigned DEFAULT NULL,
  `name` varchar(100) DEFAULT NULL,
  `namespace` varchar(100) DEFAULT NULL,
  `cluster` int(11) unsigned DEFAULT NULL,
  `additionalInfo` varchar(100) DEFAULT NULL,
  `pointOfContact` varchar(100) DEFAULT NULL,
  `host` varchar(100) DEFAULT NULL,
  `path` varchar(100) DEFAULT NULL,
  `scheme` varchar(36) DEFAULT NULL,
  `expectedPath` varchar(100) DEFAULT NULL,
  `expectedValue` varchar(100) DEFAULT NULL,
  `priority` int(11) unsigned DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maf_adb_switchover;

CREATE TABLE `reparo_maf_adb_switchover` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `maf_job_id` int(11) unsigned DEFAULT NULL,
  `podname` varchar(100) DEFAULT NULL,
  `namespace` varchar(100) DEFAULT NULL,
  `adbname` varchar(100) DEFAULT NULL,
  `budgetname` varchar(100) DEFAULT NULL,
  `db_switchover_count` int(11) unsigned DEFAULT NULL,
  `last_switched` datetime DEFAULT NULL,
  PRIMARY KEY (`id`)
);

