package com.ebay.cloud.reparo.heatmap.disk;

import com.ebay.cloud.reparo.db.mongo.data.DiskMetric;
import com.ebay.cloud.reparo.db.mongo.data.DiskMetricDAO;

/**
 * disk metrics collector requests for hadoop servers
 * @author lege
 *
 */
public class HadoopCollectorRequest implements CollectorRequest {

	private String assetid;

	//disk check result
	private DiskMetric checkResult;
	
	public  HadoopCollectorRequest(String assetid) {
		this.assetid = assetid;
		
	}
	@Override
	public String getTarget() {
		return assetid;
	}

	@Override
	public void performCheck() {
		checkResult = DiskMetricDAO.instance().queryLatestAssetDiskMetric(assetid);
		
	}

	@Override
	public String getCheckResult() {
		return null != checkResult ? checkResult.getPayload():null;
	}

}
