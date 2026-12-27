DROP TABLE IF EXISTS reparo_fci_statistics;

CREATE TABLE `reparo_fci_statistics` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `category` varchar(2000) NOT NULL,
  `count` int(11) NOT NULL,
  `date_created` datetime NOT NULL,
  PRIMARY KEY (`id`)
);