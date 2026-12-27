package com.ebay.cloud.reparo.jobs.vm.down;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.apache.commons.lang.StringUtils;
import com.ebay.cloud.reparo.db.alerts.Alert;
import com.ebay.cloud.reparo.db.alerts.AlertAccess;
import com.ebay.cloud.reparo.util.LOG;

import net.sf.json.JSONObject;

public class VmRemedationHepler {
	
	public static List<Alert> getActivityTodayOfType(String type){
		return AlertAccess.getActivityToday(type,null,null,null);
		
	}
	
	public static boolean downvmFlapping(String targetid,int threshold){
		 return AlertAccess.getActivityToday("DownVm",targetid,"Kafka",null).size() > threshold;
	}
	public static boolean reachedDownvmTodayThreshold(String type, int threshold){
		List<Alert> alerts = getActivityTodayOfType(type);
		if(null == alerts) return false;
		Set<String> alertTargets = new HashSet<>();
		int acceptedAlerts = 0;
		for (Alert a : alerts) {
			if (a.getState().equalsIgnoreCase(Alert.STATES.ACCEPTED.toString())) {
				try {
					String extension = a.getExtension();
					if(StringUtils.isNotBlank(extension)){
						JSONObject extensionjson = JSONObject.fromObject(extension);
						if(extensionjson.containsKey("jobId")){
							if(!alertTargets.contains(a.getTargetId())) {
								alertTargets.add(a.getTargetId());
								acceptedAlerts++;
							}
							if (acceptedAlerts >= threshold) {
								return true;
							}
						}
					}
				} catch (Exception e) {
					LOG.DEBUG(AlertAccess.class, e, "ignore error when calculating alert numbers");
				}
				
				
			}
		}
		return false;
	}

}
