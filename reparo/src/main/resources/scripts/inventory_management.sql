DROP TABLE IF EXISTS reparo_inventory_mgmt_parts;
 
CREATE TABLE `reparo_inventory_mgmt_parts` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `part_number` varchar(64) NOT NULL,
  `serial_number` varchar(64) DEFAULT NULL,
  `lot_number` varchar(64) DEFAULT NULL,
  `category` varchar(64) DEFAULT NULL,
  `component_units` varchar(64) DEFAULT NULL,
  `manufacturer` varchar(64) DEFAULT NULL,
  `description` varchar(255) DEFAULT NULL,
  `status` varchar(64) DEFAULT NULL,
  `location` varchar(255) DEFAULT NULL,
  `date_added` datetime NOT NULL,
  `added_by` varchar(64) DEFAULT NULL,
  `purpose` varchar(64) DEFAULT NULL,
  `comment` varchar(255) DEFAULT NULL,
  `order_number` varchar(64) DEFAULT NULL,
  `dc_site` varchar(64) DEFAULT NULL,
  `locker_cage` varchar(64) DEFAULT NULL,
  `rack_shelf` varchar(64) DEFAULT NULL,
  `ship_date` datetime DEFAULT NULL,
  `tracking_number` varchar(64) DEFAULT NULL,
  `inventory_type` varchar(64) DEFAULT NULL,
  `inventory_subtype` varchar(255) DEFAULT NULL,
   PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_inventory_mgmt_parts_installed;
 
CREATE TABLE `reparo_inventory_mgmt_parts_installed` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `part_serial_number` varchar(64) NOT NULL,
  `date_installed` datetime NOT NULL,
  `installed_by` varchar(64) DEFAULT NULL,
  `modified_by` varchar(64) DEFAULT NULL,
  `asset_installed` varchar(36) DEFAULT NULL,
  `asset_serial_number` varchar(64) DEFAULT NULL,
  `asset_model` varchar(64) DEFAULT NULL,
  `asset_manufacturer` varchar(64) DEFAULT NULL,
  `asset_rack_location` varchar(64) DEFAULT NULL,
  `sku_installed` varchar(64) DEFAULT NULL,
  `snow_ticket` varchar(64) DEFAULT NULL,
  `enabled` tinyint(1) DEFAULT NULL,
   PRIMARY KEY (`id`)
);
 
DROP TABLE IF EXISTS reparo_inventory_mgmt_vendor_manufacturer_mapping;
 
CREATE TABLE `reparo_inventory_mgmt_vendor_manufacturer_mapping` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `vendor` varchar(64) DEFAULT NULL,
  `vendor_part_number` varchar(64) DEFAULT NULL,
  `vendor_alternate_part_number` varchar(64) DEFAULT NULL,
  `manufacturer` varchar(64) DEFAULT NULL,
  `manufacturer_part_number` varchar(64) DEFAULT NULL,
  `date_modified` datetime NOT NULL,
  `modified_by` varchar(64) DEFAULT NULL,
  `partFRU` varchar(64) DEFAULT NULL,
  `partSKU` varchar(64) DEFAULT NULL,
   PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_inventory_mgmt_sku_part_mapping;
 
CREATE TABLE `reparo_inventory_mgmt_sku_part_mapping` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `sku` varchar(64) NOT NULL,
  `part_number` varchar(64) NOT NULL,
  `date_modified` datetime NOT NULL,
  `modified_by` varchar(64) DEFAULT NULL,
   PRIMARY KEY (`id`)
);

DROP TABLE IF EXISTS reparo_inventory_mgmt_part_stock;
 
CREATE TABLE `reparo_inventory_mgmt_part_stock` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `manufacturer_part_number` varchar(64) NOT NULL,
  `manufacturer` varchar(64) DEFAULT NULL,
  `description` varchar(255) DEFAULT NULL,
  `region` varchar(64) NOT NULL,
  `wiri` varchar(64) DEFAULT NULL,
  `wisb` varchar(64) DEFAULT NULL,
  `threshold` varchar(64) DEFAULT NULL,
  `alerting_status` varchar(100) DEFAULT NULL,
  `reason` varchar(255) DEFAULT NULL,
  `date_modified` datetime NOT NULL,
  `modified_by` varchar(64) DEFAULT NULL,
  `date_notified` datetime DEFAULT NULL,
   PRIMARY KEY (`id`)
);
