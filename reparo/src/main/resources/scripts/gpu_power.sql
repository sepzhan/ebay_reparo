DROP TABLE IF EXISTS reparo_gpu_rack_power;
 
CREATE TABLE "reparo_gpu_rack_power" (
  "rack_id" varchar(30) NOT NULL,
  "avg_24hr_watts" varchar(20) DEFAULT NULL,
  "max_24hr_watts" varchar(20) DEFAULT NULL,
  "avg_weekly_watts" varchar(20) DEFAULT NULL,
  "max_weekly_watts" varchar(20) DEFAULT NULL,
  "update_time" datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY ("rack_id")
);

COMMIT;
