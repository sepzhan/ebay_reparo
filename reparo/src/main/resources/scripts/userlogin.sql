DROP TABLE IF EXISTS reparo_user_login;

CREATE TABLE `reparo_user_login` (
  `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
  `remote_ip` varchar(100) DEFAULT NULL,
  `uri` varchar(500) DEFAULT NULL,
  `method` varchar(100) DEFAULT NULL,
  `host_name` varchar(30) DEFAULT NULL,
  `login_user` varchar(100) DEFAULT NULL,
  `user_role` varchar(100) DEFAULT NULL,
  `date_created` datetime NOT NULL,
   PRIMARY KEY (`id`)
);

Alter table reparo_user_login add column port int DEFAULT NULL;