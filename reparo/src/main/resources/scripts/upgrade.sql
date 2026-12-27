/*
alter table REPARO_QRTZ_JOB_DETAILS change JOB_DATA JOB_DATA LONGBLOB;
alter table REPARO_QRTZ_TRIGGERS change JOB_DATA JOB_DATA LONGBLOB;
alter table REPARO_QRTZ_BLOB_TRIGGERS change BLOB_DATA BLOB_DATA LONGBLOB;

alter table REPARO_QRTZ_JOB_DETAILS ADD COLUMN JOB_CREATED TIMESTAMP DEFAULT CURRENT_TIMESTAMP;
CREATE INDEX created_idx ON REPARO_QRTZ_JOB_DETAILS (JOB_CREATED);
alter table REPARO_OPSVIEW_NODES ADD COLUMN SERVICEURL VARCHAR(250);
*/


alter table REPARO_QRTZ_JOB_DETAILS ADD COLUMN JOB_ID VARCHAR(200);

alter table reparo_techrefresh_vm MODIFY COLUMN ip VARCHAR(2000);
alter table reparo_techrefresh_vm ADD COLUMN dc VARCHAR(3);
alter table reparo_techrefresh_vm ADD COLUMN function VARCHAR(1000);
alter table reparo_techrefresh_vm ADD COLUMN function_nug VARCHAR(200);
alter table reparo_techrefresh_vm ADD COLUMN batch_id VARCHAR(200);
alter table reparo_techrefresh_vm ADD COLUMN function_ManagedBy VARCHAR(200);
alter table reparo_techrefresh_vm ADD COLUMN function_id VARCHAR(500);
alter table reparo_techrefresh_vm ADD COLUMN current_job VARCHAR(500);

alter table reparo_techrefresh_vm ADD COLUMN current_job_count int;
alter table reparo_techrefresh_batch ADD COLUMN user_ack varchar(200) DEFAULT NULL;
alter table reparo_techrefresh_batch ADD COLUMN date_ack datetime DEFAULT NULL;
alter table reparo_techrefresh_vm ADD COLUMN user_update varchar(200) DEFAULT NULL;

alter table reparo_techrefresh_vm ADD COLUMN node_type VARCHAR(10) DEFAULT "VM";
alter table reparo_techrefresh_vm ADD COLUMN function_arch VARCHAR(100) DEFAULT NULL;


