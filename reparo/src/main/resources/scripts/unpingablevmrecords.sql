DROP TABLE IF EXISTS UNPINGABLE_C3_VM_RECORDS;

CREATE TABLE UNPINGABLE_C3_VM_RECORDS
(
fqdn varchar(255) not null,
uuid varchar(255) not null,
ip varchar(255) not null,
hypervisor varchar(255) not null,
assetid varchar(255) not null,
state varchar(255) not null, /*Could be ACTIVE/INACTIVE*/
reason varchar(255) not null,
lastAction varchar(255) not null,
num_of_days INT NOT NULL,
createdDate TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
updatedDate TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
lastFailureDate TIMESTAMP,
notificationState varchar(255) not null,
az varchar(255) not null,
deleted INT(4) default 0;
constraint  primary key (uuid)
); 

commit;