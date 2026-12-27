DROP TABLE IF EXISTS REPARO_HVDOWN_ALERTS;

CREATE TABLE REPARO_HVDOWN_ALERTS
(
hypervisor varchar(255) not null,
assetid varchar(255) not null,	
state varchar(255) not null,
alertDate TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
updatedDate TIMESTAMP not null,
constraint  primary key (hypervisor, assetid, alertDate)
); 

commit;