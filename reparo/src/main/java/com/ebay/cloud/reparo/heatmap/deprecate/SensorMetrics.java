package com.ebay.cloud.reparo.heatmap.deprecate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.base.MetricConstants;
import com.ebay.cloud.reparo.heatmap.util.PoolManager;
import com.ebay.cloud.reparo.heatmap.util.PrivateKeyBasedSSHPoolManager;
import com.ebay.cloud.reparo.ipmi.BMC.BMCFade;
import com.ebay.cloud.reparo.ipmi.BMC.LOMRESPONSE;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;
import com.ebay.cloud.reparo.util.SSHManager;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;


/**
 * sensor data
 * 
 * @author lege
 *
 */
@Deprecated
public class SensorMetrics extends HeatMapComponentMetrics {
	
	private PoolManager<SSHManager> sshPoolManager;
	
	private List<BMCFade> assets;
	
	private static Integer PER_INSTANCES = 3;
	
	private boolean batch = true;
	
	public enum sensor{
		PSU("PSU"),FAN("FAN"),VOLTAGE("Volt"),TEMP("Temp"),HDD("HDD"),CPU("CPU"),MEMORY("Memory");
		
		private String name;
		private sensor(String name){
			this.name = name;
		}
		public String getName(){
			return this.name;
		}
		
		public static List<String> getItems(){
			List<String> items = new ArrayList<>();
			for(sensor s: sensor.values()){
				items.add(s.getName());
			}
			return items;
		}
	}
	
	
	

	public SensorMetrics(List<BMCFade> assets,PoolManager<SSHManager> poolManager,boolean batch) {
		super(HeatMapComponentCheck.SENSOR);
		this.assets = assets;
		this.sshPoolManager = poolManager;
		this.batch = batch;

	}
	
	@Override
	public void loadComponentMetrics() {
		if(null == assets || assets.isEmpty()) 
			return;
		LOG.INFO(this, "proceed heatmap "+getComponetType()+" check");
		for(BMCFade bfFade: assets){
			if(!"prod".equalsIgnoreCase(PaasContext.getEnvironment())){
				if(StringUtils.containsIgnoreCase(bfFade.getDHCPServer(), "eaz") || StringUtils.containsIgnoreCase(bfFade.getDHCPServer(), "qa")){
					LOG.INFO(this, "ignore eaz/qa zones in none prod env");
					continue;
				}
			}
			String retrivedFlag = this.getComponetType()+MetricConstants.RETRIEVED_FLAG;
			if (StringUtils.isNotBlank(bfFade.getLomIp())) {
				boolean pingable = NetworkUtil.ping(bfFade.getLomIp(), 2);
				if (pingable) {
					LOG.INFO(this, "load sensor through ipmi for asset :"+bfFade.getAssetId());
					SSHManager sshManager = null;
					String key = bfFade.getDHCPServer();
					try {
						if(batch){
							sshManager = sshPoolManager.borrowInstance(key);
						}
						String sensors = bfFade.bmcSensorCheck(sshManager,batch);
						
						if (isValidateResult(sensors)) {
							bfFade.getMetricEntity().set(retrivedFlag, "true");
							parseSensorData(sensors, bfFade);
						} else {
							bfFade.getMetricEntity().set(retrivedFlag, "false");
						}
					} catch (Exception e) {
						bfFade.getMetricEntity().set(retrivedFlag, "false");
						LOG.ERROR(this, "exception happens when sensor check for asset " + bfFade.getAssetId() + ","
								+ e.getMessage());
					} finally {
						if (null != sshManager) {
							sshPoolManager.returnInstance(key, sshManager);
						}
					}

				} else {
					bfFade.getMetricEntity().set(retrivedFlag, "false");
				}

			} else {
				bfFade.getMetricEntity().set(retrivedFlag, "false");
			}

		}
		
	}
	
	private boolean isValidateResult(String sensors){
		if (StringUtils.isNotBlank(sensors)) {
			if (!StringUtils.equalsIgnoreCase(sensors, LOMRESPONSE.CONNERROR.toString())
					&& !StringUtils.equalsIgnoreCase(sensors, LOMRESPONSE.UNRESPONSIVE.toString())
					&& !StringUtils.equalsIgnoreCase(sensors, LOMRESPONSE.RESPONSE_WITHOUT_CONTENT.toString())) {
				return true;

			}
		}
		return false;
	}
	
	private void parseSensorData(String sensorRes,BMCFade asset){
		String lines[] = sensorRes.split("\\n");
		if(null != lines && lines.length >0){
			
			Map<String, List<SensorData>> filterComponentsMap = new HashMap<>();
			for(String line : lines){
				try {
					String items[] = line.split("\\|");
					if(null != items && items.length > 0){
						String sensorName = items[0].trim();
						String sensorValue = items[1].trim();
						String currentStatus = items[2].trim();
						String key = null;
						SensorData sData = new SensorData(sensorName, sensorValue, currentStatus);
						if(StringUtils.startsWith(sensorName, sensor.PSU.getName())){
							key = sensor.PSU.getName();
						}else if(StringUtils.startsWithIgnoreCase(sensorName, sensor.FAN.getName())){
							key = sensor.FAN.getName();
						}else if(StringUtils.containsIgnoreCase(sensorName, sensor.VOLTAGE.getName())){
							key = sensor.VOLTAGE.getName();
						}else if(StringUtils.containsIgnoreCase(sensorName, sensor.TEMP.getName())){
							key = sensor.TEMP.getName();
						}else if(StringUtils.startsWith(sensorName, sensor.CPU.getName())){
							key = sensor.CPU.getName();
						}else if(StringUtils.startsWith(sensorName, sensor.HDD.getName())){
							key = sensor.HDD.getName();
						}else if(StringUtils.startsWith(sensorName, sensor.MEMORY.getName())){
							key = sensor.MEMORY.getName();
						}
						collectSensors(key,sData,filterComponentsMap);
					}
					
				} catch (Exception ignore) {}
			}
			JsonObject sensors = new JsonObject();
			JsonObject totalSensorMetrics = new JsonObject();
			for(Map.Entry<String, List<SensorData>> entry : filterComponentsMap.entrySet()){
				String item = entry.getKey();
				JsonObject itemSensors = new JsonObject();
				List<SensorData> sDatas = entry.getValue();
				if(null != sDatas && !sDatas.isEmpty()){
					JsonArray sensorDetails = new JsonArray();
					//just load raw sensor data
					for(SensorData  sData : sDatas){
						JsonObject detail = new JsonObject();
						detail.addProperty("status", sData.getStatus());
						detail.addProperty("value", sData.getValue());
						detail.addProperty("name", sData.getSensor());
						sensorDetails.add(detail);
						itemSensors.add(sData.getSensor(), detail);
					}
					sensors.add(item, sensorDetails);
					totalSensorMetrics.add(item, itemSensors);
				}
				sensors.add(getComponetType()+MetricConstants.COMPONENT_TOTAL_METRICS, totalSensorMetrics);
				
			}
			asset.getMetricEntity().set(getComponetType(), sensors.toString());

			if (asset.getAssetId().equals("ASSET00572438")) {
				LOG.INFO(this, "asset id: ASSET00572438, SDR sensor data: " + sensors.toString());
			} else if (asset.getAssetId().equals("ASSET00680490")) {
				LOG.INFO(this, "asset id: ASSET00680490, SDR sensor data: " + sensors.toString());
			}
		}
	}
	
	private void collectSensors(String key,SensorData sensorData,Map<String, List<SensorData>> filterComponentsMap){
		if(StringUtils.isBlank(key)) return;
		List<SensorData> sensorDatas = null;
		if(filterComponentsMap.containsKey(key)){
			sensorDatas = filterComponentsMap.get(key);
		}else{
			sensorDatas = new ArrayList<>();
		}
		sensorDatas.add(sensorData);
		filterComponentsMap.put(key, sensorDatas);
	}
	
	
	class SensorData{
		private String sensor;
		private String value;
		private String status;
		
		public SensorData(String sensorName,String sensorValue,String currentStatus){
			sensor = sensorName;
			value = sensorValue;
			status = currentStatus;
		}
		
		public String getSensor() {
			return sensor;
		}

		public String getValue() {
			return value;
		}


		public String getStatus() {
			return status;
		}

		
		public boolean isOk(){
			return StringUtils.isNotBlank(status)?status.equalsIgnoreCase("ok"):false;
		}
	}


	@Override
	public List<String> getItems() {
		return sensor.getItems();
	}

	@Override
	public void setModel(boolean scanAll) {
		// TODO Auto-generated method stub
		
	}

	@Override
	public void setTargets(List<String> assetid) {
		// TODO Auto-generated method stub
		
	}
}
