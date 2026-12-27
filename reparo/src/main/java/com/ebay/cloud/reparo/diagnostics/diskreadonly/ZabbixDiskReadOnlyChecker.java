package com.ebay.cloud.reparo.diagnostics.diskreadonly;

import java.util.HashMap;
import java.util.Map;

import com.ebay.cloud.reparo.config.PaasContext;
/***
 * Check Disk Read Only via zabbix agent run remote command.
 * The current strategy is only test "/"
 * @author xiwhuang
 *
 */
public class ZabbixDiskReadOnlyChecker implements IDiskReadOnlyChecker {

	private String scriptName = PaasContext.getProperty("readonlycheck.zabbix.scriptname", "Readonly Check");

	@Override
	public Map<String, Boolean> isDiskWritable(String hostname) {
		Map<String, Boolean> result = new HashMap<String, Boolean>();
		result.put(DiskReadOnlyCheckUtil.RootFSMountPoint, doCheck(hostname));
		return result;
	}



	public boolean doCheck(String hostname) {
	
		return false;
	}

}
