package com.ebay.cloud.reparo.diagnostics;

import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.diagnostics.diskreadonly.DiskReadOnlyCheckUtil;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.util.NetworkUtil;

public class HypervisorAvailabilityUtil {
	public static boolean isHypervisorDown(String fqdn, String ip){
		boolean pingable = NetworkUtil.ping(ip, 3);
    	if(pingable){
    		Boolean writable =  DiskReadOnlyCheckUtil.isRootFSWritable(fqdn);
    		return (writable != null) && (!writable);
    	}
    	else
    		return true;
	}
	
    public static boolean isHypervisorDownByAlert(String type, String fqdn, String ip) {
        switch (type) {
        case "HypervisorDown":
            return !NetworkUtil.ping(ip, 3);
        case "HypervisorReadOnly":
            Boolean writable = DiskReadOnlyCheckUtil.isRootFSWritable(fqdn);
            return (writable != null) && (!writable);
        default:
            return isHypervisorDown(fqdn, ip);
        }
    }
    
    public static boolean isHypervisorDownByAlert(String type, String fqdn) {
        EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(fqdn);
        if (ipResult == null || ipResult.getTotalNum() == 0) {
            return false;
        }
        String ip = ipResult.getFirst().getName();
        
        switch (type) {
        case "HypervisorDown":
            return !NetworkUtil.ping(ip, 3);
        case "HypervisorReadOnly":
            Boolean writable = DiskReadOnlyCheckUtil.isRootFSWritable(fqdn);
            return (writable != null) && (!writable);
        default:
            return isHypervisorDown(fqdn, ip);
        }
    }
	
	public static boolean isHypervisorDown(String fqdn){
		EntityResult ipResult = StateServer.getInstance().getIPFromFQDN(fqdn);
        if (ipResult == null || ipResult.getTotalNum() == 0) {
        	return false;
        }
        String ip = ipResult.getFirst().getName();
        
        return HypervisorAvailabilityUtil.isHypervisorDown(fqdn, ip);
	}
}
