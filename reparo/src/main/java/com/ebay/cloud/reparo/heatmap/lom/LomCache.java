package com.ebay.cloud.reparo.heatmap.lom;

import java.util.List;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.heatmap.MetricType;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.base.BaseOperationalCache;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonObject;

public class LomCache extends BaseOperationalCache {
	

	private static final String INFO = "lom cache used to generate lom alerts";
	
	public LomCache() {
		super(MetricType.LOM_METRIC);
	}

	@Override
	public Entity internalCache(Entity metric) {
		generateAlerts(metric);
		return metric;
	}

	@Override
	public List<Entity> internalBatchCache(List<Entity> metricsList) {
		for(Entity metric : metricsList){
			generateAlerts(metric);
		}
		return metricsList;
	}
	
	/***
	 * metric tree :
	 *      name:ASSETxxxxxx
	 * 		lom.Exist.needalert:false
	 * 		lom.Ping.needalert:false
	 * 		lom.Login.needalert:false
	 * 		lom.Match.needalert:false
	 *     children:
	 *     			current:
	 *                    lom :
	 *                          name:Exist
	 *                          status:true
	 * @param metric
	 */
	private void generateAlerts(Entity metric){	
		try {
			String assetid  = metric.getName();
			Entity currentMetricEntity = new Entity("lom_metric", "lom_metric", assetid);
			JsonObject metricJsonObject = new JsonObject();
			for(LOM lom : LOM.values()){
				String item = lom.getStatusName();
				if(metric.contains(item)){
					Alert lomAlert = new LOMAlert(assetid, item);
					lomAlert.setAlertStatus("false");
					String status = metric.get(item);
					JsonObject itemJsonObject = new JsonObject();
					itemJsonObject.addProperty("name", lom.getDesc());
					if(lom.equals(LOM.LOM_EXIST)){
						itemJsonObject.addProperty("result", lom.getErrorMessage());
					}else{
						itemJsonObject.addProperty("result", status);
					}
					if(StringUtils.equalsIgnoreCase(metric.get(item), "false")){
						LOG.DEBUG(this, String.format("asset %s lom health item %s has alert", assetid,item));
						lomAlert.setAlertStatus("true");
					}else {
						if(lom.equals(LOM.LOM_EXIST)){
							itemJsonObject.addProperty("result", metric.get(StateConstants.LOMIP));
						}
					}
					metricJsonObject.add(item, itemJsonObject);
					//remove LOM item from metricEntity and use metricJsonObject instead 
					metric.remove(item);
					metric.set(lomAlert.alertName(), lomAlert.alertStatus());
				}
			}
			
			currentMetricEntity.set(getType(), metricJsonObject.toString());
			metric.addChild(MetricConstants.METRICS_CURRENT, currentMetricEntity);
		}catch(Exception e) {
			LOG.ERROR(this, "generateAlerts>>>error from asset " +metric.getName() + " is " +e.getMessage());
		}
	}

	@Override
	public String getInfo() {
		return INFO;
	}
	
	@Override
	public boolean enabled(){
		return true;
	}

	

}
