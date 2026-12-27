DROP TABLE IF EXISTS reparo_gpu_assets_audit;
 
CREATE TABLE "reparo_gpu_assets_audit" (
  "asset_id" varchar(20) NOT NULL,
  "rack_id" varchar(30) NOT NULL,
  "gpu_type" varchar(30) NOT NULL,
  "sku" varchar(30) NOT NULL,
  "compute_type" varchar(20) DEFAULT NULL,
  "gpu_eccerror_count" int DEFAULT NULL,
  "gpu_lowpower_count" int DEFAULT NULL,
  "gpu_lost_count" int DEFAULT NULL,
  "gpu_total_number" int DEFAULT NULL,
  "power_usage" varchar(20) DEFAULT NULL,
  "reserved_resource" varchar(20) DEFAULT NULL,
  "admin_status" varchar(20) DEFAULT NULL,
  "health_status" varchar(20) DEFAULT NULL,
  "fqdn" varchar(50) DEFAULT NULL,
  "ticket_id" varchar(50) DEFAULT NULL,
  "ticket_number" varchar(20) DEFAULT NULL,
  "pending_status" varchar(100) DEFAULT NULL,
  "ticket_status" varchar(20) DEFAULT NULL,
  "resolution" varchar(50) DEFAULT NULL,
  "pending_days" int DEFAULT NULL,
  "error_message" varchar(5000) DEFAULT NULL,
  "create_time" datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  "audit_time" datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY ("asset_id")
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb3;



