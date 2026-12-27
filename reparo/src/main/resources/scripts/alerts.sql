DROP TABLE IF EXISTS REPARO_ALERTS;

CREATE TABLE REPARO_ALERTS (
  Id bigint(20) NOT NULL AUTO_INCREMENT PRIMARY KEY,
  AlertId varchar(45) NOT NULL,
  GroupId varchar(45) NOT NULL,
  Type varchar(45) NOT NULL,
  Source varchar(200) NOT NULL,
  TargetId varchar(200) NOT NULL,
  Level varchar(45) NOT NULL,
  State varchar(45) NOT NULL,
  Extension varchar(200) DEFAULT '{}',
  Payload varchar(512) DEFAULT '{}',
  CreatedAt timestamp NULL DEFAULT NULL,
  UpdatedAt timestamp NULL DEFAULT NULL,
  DeletedAt timestamp NULL DEFAULT NULL
);

commit;