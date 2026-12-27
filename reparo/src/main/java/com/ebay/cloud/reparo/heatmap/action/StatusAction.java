package com.ebay.cloud.reparo.heatmap.action;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.db.DBAccess;
import com.ebay.cloud.reparo.diagnostics.DiagnosticsUtil;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList;
import com.ebay.cloud.reparo.index.IndexManager;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;

public class StatusAction implements ActionHook {

	
	private final String type;
	private final String item;
	
	public  StatusAction(String type,String item) {
		this.type = type;
		this.item = item;
	}
	
	@Override
	public void processEvent(Map<String, EventAlert> eMap, boolean checkExisting, boolean manual) {
		if (true || null == eMap || eMap.isEmpty()) {
			return;
		}
		
		Set<String> assets = eMap.keySet();
		String authuser = PaasContext.getProperty("diagnostics.autorun.username");
		StorageManager faultyStorage = StorageFactory.createStorageManager();
		Calendar calendar = Calendar.getInstance();
		//only handle lom always with  issue in the latest  3 days 
    	int days = 3;
    	calendar.add(Calendar.DAY_OF_MONTH, -days);
    	String startDate = DateUtil.formatLocal(calendar.getTime());
    	String endDate = DateUtil.formatLocal(new Date());
    	Map<String, EventAlert> alertHistoryMap = faultyStorage.getFaultEvents(new ArrayList<>(assets), Arrays.asList("lom"), Arrays.asList("Exist","Ping"), Arrays.asList("LOM_ERROR"), startDate, endDate, FAULTY_ALERTS_QUERY_TYPE.HISTORY);
		LOG.DEBUG(this, String.format("unhealthy lom alerts %s , history lom alerts %s", assets.size(), alertHistoryMap.size()));
		int markedCount = 0;
    	for(String assetid : assets) {
			try {
				if(!alertHistoryMap.containsKey(assetid)) continue;
				int alertCount = alertHistoryMap.get(assetid).getFaultyAlerts().size();
				LOG.DEBUG(this, "unhealthy alters count for asset " + assetid + "  is " + alertCount);
				// lom check perform every 12 hrs, so suppose to have at least 5 alerts in the last 3 days,here we try to exclude those who have already recovered.
				if(alertCount  < 5) continue;
			    EntityResult result = IndexManager.getInstance().find(IndexManager.getInstance().getMaster(), "asset:"+ assetid.toLowerCase(), 1, false);
			    if(null != result && result.getTotalNum() == 1) {
			    	Entity assetEntity = result.getSingle();
			    	String rackId = StateServer.getInstance().rackOnAsset(assetid);
	                EntityResult rackResult = StateServer.getInstance().rack(rackId, false, SOURCE.DEFAULT);
	                Entity rack = rackResult.getSingle();
	                boolean isRackMaintenance = false;
	                if ("Maintenance".equalsIgnoreCase(rack.get(StateConstants.HEALTH_STATE))
	                        || "Maintenance".equalsIgnoreCase(rack.get(StateConstants.ADMINSTATUS))
	                        || "seedetail".equalsIgnoreCase(rack.get(StateConstants.HEALTH_STATE))
	                        || "seedetail".equalsIgnoreCase(rack.get(StateConstants.ADMINSTATUS))) {
	                	isRackMaintenance = true;
	                }
			    	String faultDomain = assetEntity.contains(StateConstants.FAULTDOMAIN)?assetEntity.get(StateConstants.FAULTDOMAIN):null;
			    	String healthStatus = assetEntity.get(StateConstants.HEALTHSTATUS);
			    	boolean isHealthy  = StringUtils.equalsIgnoreCase(healthStatus, "Healthy");
			    	EntityResult nodeServerEntityResult = StateServer.getInstance().nodeServerLogicalOnAsset(assetid, true,SOURCE.DEFAULT);
			    	boolean isWarmCache = true;
			    	if(null != nodeServerEntityResult && nodeServerEntityResult.getTotalNum() > 0) {
			    		isWarmCache = false;
			    	}
			    	//String pendingTechrefreshRacks = null;
			    	/*
			    	String pendingTechrefreshRacks = PaasContext.getProperty("job.Techrefresh.pending.racks", null);
			    	try {
						String sql = "select value as targets from reparo_properties where name = 'job.Techrefresh.pending.racks'";
						List<PSUBlackList> list = DBAccess.queryNewDB(PSUBlackList.class, sql);
						if(list!=null && list.size()>0){
							for(PSUBlackList ls: list){
								String v = ls.getTargets();
								if(StringUtils.isNotBlank(v)) {
									pendingTechrefreshRacks = v;
									LOG.INFO(this, "reparo_properties value get for job.Techrefresh.pending.racks>>>"+v);
									break;
								}
							}
						}
					} catch (Exception ignore) {}*/
			    	boolean seedetail = StringUtils.equalsIgnoreCase("seedetail", assetEntity.get(StateConstants.HEALTHSTATUS)) || StringUtils.equalsIgnoreCase("techrefresh", assetEntity.get(StateConstants.CAPACITY_SUBSTATE));
			    	
			    	        
			    	boolean RROutScope = assetEntity.contains(StateConstants.RESERVED_RESOURCE)
			    	                ? ("RR-Eval".equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE))
			    	                        || "RR-Eval-QA".equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE))
			    	                        || "RR-Global-MP-Non-Stratus"
			    	                        .equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE))
			    	                        || "RR-IT".equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE))
			    	                        || "RR-Enterprise"
			    	                        .equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE))
			    	                        || "RR-Trinity".equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE))
			    	                        || "RR-Non-Compute"
			    	                        .equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE))
			    	                        || "RR-QATE".equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE))
			    	                        || "GPIReclaim".equalsIgnoreCase(assetEntity.get(StateConstants.RESERVED_RESOURCE)))
			    	                        : true;      
              
			    	if(isHealthy && isWarmCache && !StringUtils.isBlank(faultDomain) && !isRackMaintenance && !seedetail && !RROutScope) {
			    		StateUpdate.setHealthstatus(assetid, "Maintenance", 
								authuser, "Maintenance manual change for warm cache unhealthy lom assets.");
			    		markedCount++;
						LOG.INFO(this, "lom auto remediation - mark maintenance for warm cache unhealthy lom asset " + assetid);
			    	}
		    }
			   
			} catch (Exception e) {
				LOG.ERROR(this, e,e.getMessage());
				// ignore
			}
		}
    	LOG.INFO(this, "marked " + markedCount +" assets with unhealthy lom");
	}

}
