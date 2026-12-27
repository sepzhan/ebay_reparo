package com.ebay.cloud.reparo.lifemanagement;

import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.util.LOG;

public class GpuAssetsAuditAccess {

	public static boolean updateBreakfixTicketAudit(AssetBreakfixTicketAudit audit) {
		if (audit == null) {
			return false;
		}
		try {
			return DBAccess.update(audit.toUpdateSql()) > 0;
		} catch (Exception exception) {
			LOG.ERROR(GpuAssetsAuditAccess.class, exception, "update GPU assets audit breakfix ticket audit error");
			return false;
		}
	}
}
