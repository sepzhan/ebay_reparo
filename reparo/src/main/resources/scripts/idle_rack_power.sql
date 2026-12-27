DROP TABLE IF EXISTS reparo_idle_rack_power;
 
CREATE TABLE "reparo_idle_rack_power" (
  "rack_id" varchar(30) NOT NULL,
  "platform" varchar(100) DEFAULT NULL,
  "sku" varchar(100) DEFAULT NULL,
  "rack_onboarded_days" varchar(20) DEFAULT NULL,
  "avg_24hr_watts" varchar(20) DEFAULT NULL,
  "max_24hr_watts" varchar(20) DEFAULT NULL,
  "avg_weekly_watts" varchar(20) DEFAULT NULL,
  "max_weekly_watts" varchar(20) DEFAULT NULL,
  "assets_total" varchar(20) DEFAULT NULL,
  "assets_used" varchar(20) DEFAULT NULL,
  "assets_free" varchar(20) DEFAULT NULL,
  "assets_provisioned" varchar(20) DEFAULT NULL,
  "assets_allocated" varchar(20) DEFAULT NULL,
  "assets_warmcache" varchar(20) DEFAULT NULL,
  "assets_coldcache" varchar(20) DEFAULT NULL,
  "update_time" datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY ("rack_id")
);

COMMIT;
