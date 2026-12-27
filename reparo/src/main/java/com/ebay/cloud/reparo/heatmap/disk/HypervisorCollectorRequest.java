package com.ebay.cloud.reparo.heatmap.disk;

import org.apache.commons.lang3.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

/**
 * disk metrics collector service for different domains
 * currently for c3 HVs, we leverage quark API to load disk metrics.And for Hadoop, we are going to use prometheus.
 * @author lege
 *
 */
public class HypervisorCollectorRequest  implements CollectorRequest{

	private static final String URL = PaasContext.getProperty("heatmap.disk.quark.url", "http://%s:5188/hv_disk_check");
	private static Integer TIME_OUT = PaasContext.getIntProperty("heatmap.disk.quark.timeout", 30000);
	
	private String assetid;
	private String hostname;
	
	//disk check result
	private String checkResult;
	
	public  HypervisorCollectorRequest(String target,String servername) {
		this.assetid = target;
		this.hostname = servername;
	}
	
	
	@Override
	public void performCheck() {
		String url = String.format(URL, hostname);
		try {
			if(StringUtils.startsWithIgnoreCase(hostname, "rna")){
				LOG.DEBUG(this, "rno not enabled with quark,just skip checking...");
			}else{
				checkResult =  NetworkUtil.perform(url, TIME_OUT);
			}
			
		} catch (Exception e) {
			LOG.ERROR(this, e,"disk metric collection failure for asset "+assetid);
		}
	}

	@Override
	public String getCheckResult() {
		return checkResult;
	}


	@Override
	public String getTarget() {
		return assetid;
	}

}
