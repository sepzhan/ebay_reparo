package com.ebay.cloud.reparo.heatmap.action;

import java.io.FileReader;
import java.util.Arrays;
import java.util.Map;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.heatmap.pipeline.EventAlert;
import com.ebay.cloud.reparo.payload.DBStorageManager.FAULTY_ALERTS_QUERY_TYPE;
import com.ebay.cloud.reparo.payload.StorageFactory;
import com.ebay.cloud.reparo.payload.StorageManager;
import com.ebay.cloud.reparo.util.LOG;
import com.google.gson.Gson;

/***
 * class to deal with faulty alerts
 * @author lege
 *
 */
public class ActionContext {

	private ActionRule[] rules;
	private StorageManager storageManager = StorageFactory.createStorageManager();
	
	private ActionContext(){
		initialContext();
	}
	
	private static class InstanceHolder{
		private static ActionContext actionContext = new ActionContext();;
		
	}
	
	public static ActionContext getInstance(){
		return InstanceHolder.actionContext;
	}
	
	private void initialContext(){
		String configFilePath = PaasContext.getHome() + "/WEB-INF/classes/config/heatmap_alerts_handling_rules.json";
		FileReader fileReader = null;
		try {
			fileReader = new FileReader(configFilePath);
			Gson gson = new Gson();
			rules = gson.fromJson(fileReader, ActionRule[].class);
			
		} catch (Exception e) {
			LOG.ERROR(this, e, "failure to parse alerts action rules .");
		}
	}
	
	public void doAction(){
		if(null != rules && rules.length > 0){
			for(final ActionRule rule : rules){
				if(StringUtils.equalsIgnoreCase(rule.enabled, "false")) continue;
				new Thread(new Runnable() {
					@Override
					public void run() {
						String className = rule.actionClass;
						Map<String, EventAlert> eMap = storageManager.getFaultEvents(null, Arrays.asList(rule.type), Arrays.asList(StringUtils.split(rule.sub_types, ",")), Arrays.asList(StringUtils.split(rule.failure_types, ",")), null, null,FAULTY_ALERTS_QUERY_TYPE.LATEST);
						if(null != eMap && !eMap.isEmpty()){
							ActionHook actionHook = null;
							try {
								Class<?> actionClass = getClass().getClassLoader().loadClass(className);
								actionHook = (ActionHook)actionClass.getConstructor(String.class,String.class).newInstance(rule.type,rule.sub_types);
							} catch (Exception e) {
								LOG.ERROR(this, e,"failure to initial action class "+className);
							} 
							if(null != actionHook){
								actionHook.processEvent(eMap, true, false);
							}
						}
						
					}
				}).start();
			}
		}
	}
	
	
}
