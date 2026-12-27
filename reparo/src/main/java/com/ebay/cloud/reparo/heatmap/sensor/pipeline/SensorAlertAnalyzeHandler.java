package com.ebay.cloud.reparo.heatmap.sensor.pipeline;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.base.Alert;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandler;
import com.ebay.cloud.reparo.heatmap.pipeline.AlertHandlerChain;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FAULTY_TYPE;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert.FaultyAlert;
import com.ebay.cloud.reparo.heatmap.sensor.SENSOR;
import com.ebay.cloud.reparo.heatmap.sensor.SensorAlert;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.util.DateUtil;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

public class SensorAlertAnalyzeHandler implements AlertHandler {
	
	private static final String INFO = "sensor alert handler - check sensor alerted time and treat as a real fault if staying in abnormal for more than 8 hrs";
	
	/**
	 * record the earliest alerted date for sel log check
	 */
	private Date earliestAlertedDate = null;
	/**
	 * record alerted date for each type of faulty alerts
	 */
	private Map<String, Date> alertedDateMap = new HashMap<>();
	

	@Override
	public void invoke(EventAlert eventAlert, AlertHandlerChain chain, boolean update) throws Exception {

		LOG.DEBUG(this, "sensor alert handler - check sensor alerted time and treat as a real fault if staying in abnormal for more than 24 hrs");
		List<Alert> alerts = eventAlert.getAlerts();
		Calendar calendar = Calendar.getInstance();
		int timeDelta = PaasContext.getIntProperty("heatmap.faultyalerts.time.discrepancy", 24);
		calendar.add(Calendar.HOUR_OF_DAY, -timeDelta);
		Map<Alert, JsonArray> faultyAlertsMap = new HashMap<>();
		Map<String, JsonArray> faultyItemsAlertsMap = new HashMap<>();
		for(Alert alert : alerts){
			try {
				/**
				 * the estimate time when the alert happens, use the latest alerted time. compared with that in  sel log to determine faulty alert if any
				 */
				Date estAlertedDate = null;
				if (!(alert instanceof SensorAlert)){
					continue;
				}
				SensorAlert sensorAlert = (SensorAlert)alert;
				JsonArray alertedSensors = sensorAlert.getAlertedSensors();
				
				if(null != alertedSensors && alertedSensors.size() >0 ){
					Iterator<JsonElement> alertedSensorIterator = alertedSensors.iterator();
					while(alertedSensorIterator.hasNext()){
						JsonObject sensor = alertedSensorIterator.next().getAsJsonObject();
						LOG.INFO(this, "faulty alerts found - "+eventAlert.getTarget()+">>>"+sensor.toString());
						
						String alertedTime = sensor.get("alertTime").getAsString();
						Date alertedDate = DateUtil.parse(alertedTime);
						if( null == estAlertedDate){
							estAlertedDate = alertedDate;
						}else if (estAlertedDate.before(alertedDate)){
							estAlertedDate = alertedDate;
						}
						if(null == earliestAlertedDate){
							earliestAlertedDate = alertedDate;
						}else if(earliestAlertedDate.after(alertedDate)){
							earliestAlertedDate = alertedDate;
						}
//						if(!StringUtils.equalsIgnoreCase(sensorAlert.itemName(), SENSOR.BATTERY.getName())){
//							LOG.INFO(this, "removed as only keep alerts ahead of 8 hrs - prod" + eventAlert.getTarget()+">>>"+sensor.toString());
//							if(alertedDate.after(calendar.getTime())){
//								alertedSensorIterator.remove();
//							}
//						}
					}
					if(alertedSensors.size() > 0){
						LOG.DEBUG(this,  String.format("found %s alerts happens %s hrs before", alertedSensors.size(),timeDelta));
						faultyAlertsMap.put(alert, alertedSensors);
						faultyItemsAlertsMap.put(sensorAlert.itemName(), alertedSensors);
						alertedDateMap.put(sensorAlert.itemName(), estAlertedDate);
					}
				}
				
			} catch (Exception e) {
				LOG.ERROR(this,e, "determine faulty alert error");
			}
		}		
		for(Map.Entry<Alert, JsonArray> entry : faultyAlertsMap.entrySet()){
			
			Alert alert = entry.getKey();
			String item = alert.itemName();			
			JsonArray faultSensors = entry.getValue();
			
			
			StringBuffer faultMessageBuffer = new StringBuffer();
			
			faultMessageBuffer.append("Sensor ").append(item).append(" with items [ ");
			for(int i = 0; i < faultSensors.size() ;i ++){
				JsonObject faultSensor = faultSensors.get(i).getAsJsonObject();
				LOG.INFO(this, "faulty alerts found - "+eventAlert.getTarget()+">>>sensor "+item+" "+faultSensor.toString());
				if(i < faultSensors.size() - 1){
					faultMessageBuffer.append(faultSensor.get("name").getAsString()+"="+faultSensor.get("status").getAsString()).append("("+faultSensor.get("value").getAsString()+")").append(" , ");
				}else{
					faultMessageBuffer.append(faultSensor.get("name").getAsString()+"="+faultSensor.get("status").getAsString()).append("("+faultSensor.get("value").getAsString()+")").append(" ] has been abnormal for more than ").append(timeDelta).append(" hrs.");
				}
			}
			
			eventAlert.addFaultAlert(alert, faultMessageBuffer.toString(), FAULTY_TYPE.SENSOR_STATUS_ERROR);
		}
		if(eventAlert.isFault()){
			//only check faulty alerts to make sure real alerts
			if(!PaasContext.isProduction()){
				Calendar cal = Calendar.getInstance();
				cal.set(Calendar.DAY_OF_MONTH, -50);
				earliestAlertedDate = cal.getTime();
			}
			selEventCheck(eventAlert,faultyItemsAlertsMap);
		}
		chain.invoke(eventAlert, update);
	}

	@Override
	public String getInfo() {
		return INFO;
	}
	
	/**
	 * check SEL log to see if error happens when sensor alerted detected
	 * @param assetid
	 * @return
	 */
	private void selEventCheck(EventAlert eventAlert,Map<String, JsonArray> faultyAlertsMap){
		try {
			LOG.INFO(this, "sel log check start and earliest alerted time "+DateUtil.formatLocal(earliestAlertedDate));
			BMC bmc = (BMC)eventAlert.getAttachObject();
			String selCheckResult = bmc.bmcSelCheck();
			/** 
			 *    sample sel check result
				  25 | 03/24/2017 | 15:53:16 | Fan FAN_6 | Lower Critical going low  | Asserted | Reading 0 < Threshold 0 RPM
				  26 | 03/24/2017 | 15:53:17 | Fan FAN_8 | Lower Critical going low  | Asserted | Reading 0 < Threshold 0 RPM
				  27 | 03/24/2017 | 15:53:18 | Fan FAN_2 | Lower Critical going low  | Asserted | Reading 0 < Threshold 0 RPM
			 */
			if("dev".equalsIgnoreCase(PaasContext.getEnvironment())){
				selCheckResult = "25 | 05/16/2018 | 20:53:16 | Fan FAN_6 | Lower Critical going low  | Asserted"
						+ "26 | 05/16/2018 | 12:12:33 | PSU | AC lost | Asserted";
			}
			List<String> errorLogs = new ArrayList<>();
			
			Map<String, List<String>> alertErrorLogsMap = new HashMap<>();
			for(Alert alert : eventAlert.getAlerts()){
				alertErrorLogsMap.put(alert.itemName(), new ArrayList<String>());
			}
			// exclude PSU Alerts if detected to have restoration logs.
			int last_psu_error_log_index = -1;
			int last_psu_restored_index = -1;
			
			String lastSelLog  = "";
			if(StringUtils.isNotBlank(selCheckResult)){
				String selLogs[] = selCheckResult.split("\n");
				lastSelLog = selLogs[selLogs.length -1];
				for(int i = 0 ; i < selLogs.length ; i++){
					String sg = selLogs[i];
					try {
						LOG.DEBUG(this, "current sel log :"+sg);
						String logStrs [] = sg.split("\\|");
						if(logStrs.length <5) continue;
						String logTime = logStrs[1].trim()+" "+logStrs[2].trim();
						String message = logStrs[4].trim();
						String sensorName = logStrs[3].trim();
						Date logDate =  DateUtil.parse(logTime);
						if(null == logDate) continue;
						if(logDate.before(earliestAlertedDate)){
							LOG.DEBUG(this, String.format("asset %s  - log date %s is earlier than alerted date %s", eventAlert.getTarget(),DateUtil.formatLocal(logDate),DateUtil.formatLocal(earliestAlertedDate)));
							continue;
						}
						
						if (StringUtils.containsIgnoreCase(sensorName, "Power Supply") || StringUtils.containsIgnoreCase(sensorName, "PSU")){
							if(StringUtils.containsIgnoreCase(message, "restore") || StringUtils.containsIgnoreCase(message, "restored")){
								last_psu_restored_index = i;
							}
						}
						if(!PaasContext.isProduction()){
							LOG.DEBUG(this, "sel message is "+message+" and change to 'Failure' for testing");
							message = "Failure";
						}
						if(StringUtils.containsIgnoreCase(message, "Failure") || StringUtils.containsIgnoreCase(message, "Error") 
								 || StringUtils.containsIgnoreCase(message, "Critical") || StringUtils.containsIgnoreCase(message, "Uncorrectable")
								||StringUtils.containsIgnoreCase(message, "Fault")||StringUtils.containsIgnoreCase(message, "IERR")||StringUtils.containsIgnoreCase(message, "Non-recoverable")){
							String item = null;
							
							if(StringUtils.containsIgnoreCase(sensorName, "CPU") || StringUtils.containsIgnoreCase(sensorName, "Processor")){
								item = "CPU";
							}else if(StringUtils.containsIgnoreCase(sensorName, "HDD") || StringUtils.containsIgnoreCase(sensorName, "Drive") || StringUtils.containsIgnoreCase(sensorName, "slot")){
								item = "HDD";
							}else if(StringUtils.containsIgnoreCase(sensorName, "Temp")){
								item = "Temp";
							}else if(StringUtils.containsIgnoreCase(sensorName, "Power Supply")|| StringUtils.containsIgnoreCase(sensorName, "PSU")){
								item = "PSU";
							}else if(StringUtils.containsIgnoreCase(sensorName, "Volt")){
								item = "Volt";
							}else if(StringUtils.containsIgnoreCase(sensorName, "Memory")){
								item = "Memory";
							}else if(StringUtils.containsIgnoreCase(sensorName, "FAN")){
								item = "FAN";
							}else{
								errorLogs.add(sg);
							}
							if(StringUtils.isNotBlank(item) && alertedDateMap.containsKey(item) && faultyAlertsMap.containsKey(item)){
								Calendar calendar = Calendar.getInstance();
								calendar.setTime(alertedDateMap.get(item));
								calendar.add(Calendar.HOUR_OF_DAY, PaasContext.getIntProperty("heatmap.faultyalerts.seltime.discrepancy", 4));
								if (PaasContext.isProduction()) {
									if (logDate.before(calendar.getTime())) {
										continue;
									}
								}
								JsonArray faultyArray = faultyAlertsMap.get(item);
								for(JsonElement faultyElement : faultyArray){
									JsonObject faultyJsonObject = faultyElement.getAsJsonObject();
									String faultyItemName = faultyJsonObject.get("name").getAsString();
									if(StringUtils.containsIgnoreCase(sensorName, faultyItemName)){
										if(StringUtils.equalsIgnoreCase(item, "PSU")){
											last_psu_error_log_index = i;
										}
										LOG.INFO(this, String.format("asset %s  sel log error found for sensor item %s : %s,  alerted time is %s, log time is %s", eventAlert.getTarget(),item,sg,DateUtil.formatLocal(alertedDateMap.get(item)),DateUtil.formatLocal(logDate)));
										if(alertErrorLogsMap.containsKey(item)){
											alertErrorLogsMap.get(item).add(sg);
										}
										break;
									}
								}
								
							}
							
						}
					} catch (Exception e) {
						LOG.ERROR(this, e,"parase sel log error "+sg);
					}
				}
			}
		    if(last_psu_error_log_index >=0 && last_psu_restored_index > last_psu_error_log_index){
		    	LOG.INFO(this, String.format("power resorted in the last 8 hrs,exclude from alerts for asset %s", eventAlert.getTarget()));
		    	alertErrorLogsMap.remove("PSU");
		    }
			//only check faulty alerts
			for(FaultyAlert falert : eventAlert.getFaultyAlerts()){
				String itemName = falert.getAlert().itemName();
				if(!alertErrorLogsMap.get(itemName).isEmpty()){
					LOG.INFO(this, "sel log check found error message for faulty sensor item '"+itemName+"'");
					eventAlert.addFaultAlert(falert.getAlert(), "SEL  log: "+ StringUtils.join(alertErrorLogsMap.get(itemName), ", "), FAULTY_TYPE.SEL_ERROR);
				}
			}
			
			
			if (StringUtils.containsIgnoreCase(lastSelLog, "Log full")){
				LOG.INFO(this, "SEL Log is full, need to cleanup");
				bmc.bmcSelCleanup();
			}
			/*for(Alert alert : eventAlert.getAlerts()){
				String itemName = alert.itemName();
				if(!alertErrorLogsMap.get(itemName).isEmpty()){
					LOG.DEBUG(this, "faulty alerts found - sel log check");
					
					eventAlert.addFaultAlert(alert, "SEL  log: "+ StringUtils.join(alertErrorLogsMap.get(itemName), ", "), FAULTY_TYPE.SENSOR_ERROR);
				}
			}
			if(!errorLogs.isEmpty()){
				eventAlert.setFault(true);
				eventAlert.setFaultyMessage(StringUtils.join(errorLogs, ","));
			}*/
		} catch (Exception e) {
			LOG.ERROR(this, e,"error occur when sel check");
		}
	}
}
