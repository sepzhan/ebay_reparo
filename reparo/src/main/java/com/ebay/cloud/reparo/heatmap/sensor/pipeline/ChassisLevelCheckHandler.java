package com.ebay.cloud.reparo.heatmap.sensor.pipeline;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.base.IMetricManager;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandler;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerChain;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;
import com.ebay.cloud.reparo.heatmap.pipeline.IMetricManagerContained;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;


public class ChassisLevelCheckHandler implements AlertHandler,IMetricManagerContained{
	
	private static final String INFO = "sensor alert handler - overall chassis status as well as chassis level sensor status aggregation and treat the alert as real fault issue once more than 60% assets in the same chassis with same sensor issue reported";

	private IMetricManager metricsManager;
	
	private  static Integer faultyThreshold = PaasContext.getIntProperty("heatmap.faultyalerts.threshold", 80);
	
	@Override
	public void invoke(EventAlert eventAlert, AlertHandlerChain chain, boolean update) throws Exception {
		LOG.DEBUG(this, "chassis level status check for asset "+eventAlert.getTarget());
		String assetid = eventAlert.getTarget();
		EntityResult result = StateServer.getInstance().asset(null, assetid, SOURCE.DEFAULT);
		if (null != result && null != result.getResult() && !result.getResult().isEmpty()) {
			Entity assetEntity = result.getSingle();
			String mfg = assetEntity.get(StateConstants.MANUFACTURER);
			String mac = assetEntity.get(StateConstants.MAC);
			String ethmac = assetEntity.get(StateConstants.ETHMAC);
			String rackid = StateServer.getInstance().getRack(assetid, SOURCE.DEFAULT);
			String bmcip = assetEntity.get(StateConstants.BMC_IPADDRESS);
			String parentTag = assetEntity.get(StateConstants.PARENTTAG);
			BMC bmc = new BMC(rackid, assetid, mfg, mac, ethmac, null, bmcip, null);
			// set attach object to be BMC for further usage
			eventAlert.setAttachObject(bmc);
			chassisBoxAlertCheck(parentTag,rackid,eventAlert);
			if(!eventAlert.isFault()){
				// an optional overall Chassis health status check as this is not related with current alerts
				chassisStatusCheck(eventAlert, bmc);
			}
			chain.invoke(eventAlert, update);
		}
	}

	@Override
	public String getInfo() {
		return INFO;
	}
	
	
	/**
	 * check whether there are same alerts for other assets on the same chassis box
	 * @param assetid
	 * @return
	 */
	private void chassisBoxAlertCheck(String parentTag,String rackid,EventAlert eventAlert){
		try {
			LOG.DEBUG(this, "alert chassis level  check start");
			String currentTarget = eventAlert.getTarget();
			Map<String, List<Alert>> alertedMap = new HashMap<>();
			for(Alert alert: eventAlert.getAlerts()){
				ArrayList<Alert> alerts = new ArrayList<>();
				alerts.add(alert);
				alertedMap.put(alert.itemName(), alerts);
			}
			List<Entity> assetEntities = StateServer.getInstance().getAllAssetsWithinSameChassis(parentTag,rackid);
			if(null != assetEntities){
				LOG.DEBUG(this, String.format(" %s assests reside on the same chassis %s", assetEntities.size(),parentTag));
				for(Entity assetEntity : assetEntities){
					String assetName = assetEntity.get("resourceId");
					if(StringUtils.equalsIgnoreCase(currentTarget, assetName)) continue;
					List<Alert> alarmAlerts = metricsManager.getAssetAlarmAlerts(assetName);
					if(null != alarmAlerts && !alarmAlerts.isEmpty()){
						LOG.DEBUG(this, "loaded company asset alerts size "+ alarmAlerts.size()+" for asset "+alarmAlerts.get(0).getTarget());
						for(Alert alert : alarmAlerts){
							String alertItem = alert.itemName();
							if(alertedMap.containsKey(alertItem)){
								LOG.DEBUG(this, "already contained item "+alertItem +" asset is "+alert.getTarget());
								alertedMap.get(alertItem).add(alert);
							}
						}
					}
				}
			}
			int size = 1;
			if(null != assetEntities){
				size = assetEntities.size();
			}
			for(Map.Entry<String, List<Alert>> entry : alertedMap.entrySet()){
				List<Alert> faultyAlerts = entry.getValue();
				String alertItem = entry.getKey();
				List<String> fAssets = new ArrayList<>();
				for(Alert fAlert:faultyAlerts){
					fAssets.add(fAlert.getTarget());
				}
				if(faultyAlerts.size() * 100 / size >= faultyThreshold){
					LOG.DEBUG(this, String.format(" %s percent assets in the same chassis %s with %s  alerted, treat it as a real Faulty, involved assets %s", faultyAlerts.size() * 100/size  , parentTag, alertItem,StringUtils.join(fAssets,",")));
					String faultyMessage = String.format("Detect  %s  percent assets (%s / %s) residing in chassis %s with %s  issue. issued assets %s ", faultyAlerts.size() * 100 / size,faultyAlerts.size(),size,parentTag,alertItem,StringUtils.join(fAssets,","));
					eventAlert.addFaultAlert(faultyAlerts.get(0), faultyMessage,FAULTY_TYPE.CHASSIS_ERROR);
				}
			}
		} catch (Exception e) {
			LOG.ERROR(this,e, "alert chassis level check error");
		}
		
	}
	
	private void chassisStatusCheck(EventAlert eventAlert,BMC bmc){
		JsonObject detail  = new JsonObject();
		String chassisStatus = bmc.bmcChassisStatus();
		if(PaasContext.isDev()){
			chassisStatus = "System Power         : on\n"+
				"Power Overload       : true\n"+
				"Main Power Fault     : false\n"+
				"Power Control Fault  : false\n"+
				"Drive Fault          : true\n"+
				"Cooling/Fan Fault    : false\n";
		}
		LOG.DEBUG(this, "chassis status response \n" + chassisStatus);
		if (StringUtils.isNotBlank(chassisStatus) && !StringUtils.containsIgnoreCase(chassisStatus, "CONNERROR")
				&& !StringUtils.containsIgnoreCase(chassisStatus, "no lom response")) {
			/**
			 	System Power         : on
				Power Overload       : false
				Power Interlock      : inactive
				Main Power Fault     : false
				Power Control Fault  : false
				Power Restore Policy : previous
				Last Power Event     :
				Chassis Intrusion    : inactive
				Front-Panel Lockout  : inactive
				Drive Fault          : false
				Cooling/Fan Fault    : false
				Sleep Button Disable : allowed
				Diag Button Disable  : allowed
				Reset Button Disable : allowed
				Power Button Disable : allowed
				Sleep Button Disabled: false
				Diag Button Disabled : false
				Reset Button Disabled: false
				Power Button Disabled: false
			 */
			String statusLines[] = chassisStatus.split("\n");
			if (null != statusLines && statusLines.length > 0) {
				for (String status : statusLines) {
					if(StringUtils.isBlank(status))continue;
					String statusDetail[] = status.split(":");
					if (statusDetail.length > 1) {
						String statusType = statusDetail[0].trim();
						String statusValue = statusDetail[1].trim();
						if (StringUtils.equalsIgnoreCase(statusType, "Power Overload")
								|| StringUtils.equalsIgnoreCase(statusType, "Main Power Fault")
								|| StringUtils.equalsIgnoreCase(statusType, "Power Control Fault")
								|| StringUtils.equalsIgnoreCase(statusType, "Cooling/Fan Fault")
								|| StringUtils.equalsIgnoreCase(statusType, "Drive Fault")) {
							if (StringUtils.equalsIgnoreCase(statusValue, "true")) {
								detail.addProperty(statusType, statusValue);
							}
						}
					}
				}
			}
		}
		if(!detail.entrySet().isEmpty()){
			LOG.DEBUG(this, "chassis is not healthy");
			eventAlert.setFault(true);
			eventAlert.setFaultyMessage(detail.toString());
		}
	}

	@Override
	public IMetricManager getMetricManager() {
		return metricsManager;
	}

	@Override
	public void setMetricManager(IMetricManager metricsManager) {
		this.metricsManager = metricsManager;
	}

}
