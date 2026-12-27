DROP TABLE IF EXISTS reparo_maintenance_runs;

CREATE TABLE `reparo_maintenance_runs` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `profile_id` int(11) unsigned NOT NULL,
  `name` varchar(255) DEFAULT NULL,
  `description` varchar(255) DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `created_by` varchar(100) NOT NULL,
  `status` varchar(100) DEFAULT NULL,
  `type` varchar(100) DEFAULT NULL,
  `max_failures` int(11) unsigned DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maintenance_profiles;

CREATE TABLE `reparo_maintenance_profiles` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `name` varchar(255) NOT NULL,
  `description` varchar(255) DEFAULT NULL,
  `type` varchar(100) NOT NULL,
  `cms_query` varchar(255) DEFAULT NULL,
  `host_list` mediumtext DEFAULT NULL,
  `allowed_users` varchar(255) DEFAULT NULL,
  `allowed_users_list` mediumtext DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `aul_updated_at` datetime DEFAULT NULL,
  `created_by` varchar(100) NOT NULL,
  `status` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);
 
DROP TABLE IF EXISTS reparo_maintenance_allowed_hosts;

CREATE TABLE `reparo_maintenance_allowed_hosts` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `run_id` int(11) unsigned NOT NULL,
  `type` varchar(100) NOT NULL,
  `cms_query` varchar(255) DEFAULT NULL,
  `host_list` mediumtext DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `created_by` varchar(100) NOT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maintenance_schedule;

CREATE TABLE `reparo_maintenance_schedule` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `group_id` int(11) unsigned DEFAULT NULL,
  `run_id` int(11) unsigned DEFAULT NULL,
  `cr_transaction_id` varchar(255) DEFAULT NULL,
  `cr` varchar(100) DEFAULT NULL,
  `schedule_start` datetime DEFAULT NULL,
  `schedule_duration_min` int(11) DEFAULT NULL,
  `status` varchar(100) DEFAULT NULL,
  `date_modified` datetime NOT NULL,
  `modified_by` varchar(100) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maintenance_nodes;

CREATE TABLE `reparo_maintenance_nodes` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `schedule_id` int(11) unsigned NOT NULL,
  `fqdn` varchar(100) NOT NULL,
  `az` varchar(100) DEFAULT NULL,
  `vpc` varchar(100) DEFAULT NULL,
  `type` varchar(100) DEFAULT NULL,
  `status` varchar(100) DEFAULT NULL,
  `start_time` datetime DEFAULT NULL,
  `end_time` datetime DEFAULT NULL,
  `date_notified` datetime DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `date_modified` datetime NOT NULL,
  `job_id` varchar(255) DEFAULT NULL,
  `modified_by` varchar(100) DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
  `reschedule_reason` varchar(255) DEFAULT NULL,
  `nova_disable_status` varchar(100) DEFAULT NULL,
  `breakfix` varchar(100) DEFAULT NULL,
  `reboot_required` tinyint(1) DEFAULT NULL,
  `patch_options` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);
 

DROP TABLE IF EXISTS reparo_maintenance_rules;

CREATE TABLE `reparo_maintenance_rules` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `name` varchar(255) DEFAULT NULL,
  `type` varchar(64) DEFAULT NULL,
  `attribute` varchar(255) DEFAULT NULL,
  `value` varchar(255) DEFAULT NULL,
  `max_vms` varchar(25) DEFAULT NULL,
  `wait_time` int(11) DEFAULT NULL,
  `status_url` varchar(255) DEFAULT NULL,
  `status_response` varchar(255) DEFAULT NULL,
  `reschedule_order` varchar(64) DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maintenance_failures;

CREATE TABLE `reparo_maintenance_failures` (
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

DROP TABLE IF EXISTS reparo_maintenance_vm_details;

CREATE TABLE `reparo_maintenance_vm_details` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `vm_fqfn` varchar(255) NOT NULL,
  `vm_ip` varchar(255) NOT NULL,
  `uuid` varchar(255) DEFAULT NULL,
  `az` varchar(64) NOT NULL,
  `hv_fqfn` varchar(255) DEFAULT NULL,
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

DROP TABLE IF EXISTS reparo_maintenance_host_details;

CREATE TABLE `reparo_maintenance_host_details` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `node_id` int(11) unsigned NOT NULL,
  `fqdn` varchar(255) NOT NULL,
  `ip` varchar(255) NOT NULL,
  `type` varchar(255) DEFAULT NULL,
  `date_created` datetime NOT NULL,
  `admin_status` varchar(255) DEFAULT NULL,
  `ping_status` varchar(255) NOT NULL,
  `app_service` varchar(255) DEFAULT NULL,
  `lock_status` varchar(255) DEFAULT NULL,
  `lock_id` varchar(255) DEFAULT NULL,
  `lb` varchar(255) DEFAULT NULL,
  `pool_member_status` varchar(2000) DEFAULT NULL,
  `status` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maintenance_<az>_instances;

CREATE TABLE `reparo_maintenance_<az>_instances` (
  `uuid` varchar(36) DEFAULT NULL,
  `hostname` varchar(255) DEFAULT NULL,
  `ip` varchar(36) DEFAULT NULL,
  `host` varchar(255) DEFAULT NULL,
  `project_name` varchar(255) DEFAULT NULL,
  `vpc` varchar(255) DEFAULT NULL,
  `vm_state` varchar(25) DEFAULT NULL,
  `rule_type` varchar(25) DEFAULT NULL,
  `rule_attribute` varchar(255) DEFAULT NULL,
  `rule_value` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`uuid`)
);

DROP TABLE IF EXISTS reparo_blacklisted_hosts;

CREATE TABLE `reparo_blacklisted_hosts` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `fqdn` varchar(100) NOT NULL,
  `reason` varchar(255) DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maintenance_eboss_details;

CREATE TABLE `reparo_maintenance_eboss_details` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `os` varchar(255) NOT NULL,
  `cur_kernel` varchar(255) NOT NULL,
  `prev_kernel` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_maintenance_eboss_release_versions;

CREATE TABLE `reparo_maintenance_eboss_release_versions` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `os` varchar(255) NOT NULL,
  `version` varchar(255) DEFAULT NULL,
  `date_modified` datetime NOT NULL,
  PRIMARY KEY (`id`)
);
