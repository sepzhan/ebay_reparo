DROP TABLE IF EXISTS REPARO_CONFIG_ITEMS;

CREATE TABLE REPARO_CONFIG_ITEMS (
  Id bigint(20) NOT NULL AUTO_INCREMENT PRIMARY KEY,
  ConfigKey varchar(100) NOT NULL,
  DomainName varchar(100) NOT NULL,
  ConfigValue varchar(200) NOT NULL
);

INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.script', 'Hadoop', 'bonnie_test.sh');
INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.duration', 'Hadoop', '28800');
INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.coverage', 'Hadoop', '80');

INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.enabled.registerasset', 'Hadoop', 'true');
INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.registerasset.percentage', 'Hadoop', '10');
INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.registerasset.coverage', 'Hadoop', '80');
INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.registerasset.duration', 'Hadoop', '3600');

INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.enabled.healthyasset', 'Hadoop', 'true');
INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.healthyasset.coverage', 'Hadoop', '80');
INSERT INTO REPARO_CONFIG_ITEMS(ConfigKey, DomainName, ConfigValue) VALUES ('burnin.disk.healthyasset.duration', 'Hadoop', '28800');

commit;
