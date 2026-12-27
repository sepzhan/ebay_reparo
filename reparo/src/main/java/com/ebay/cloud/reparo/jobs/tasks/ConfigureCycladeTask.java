package com.ebay.cloud.reparo.jobs.tasks;

import java.util.ArrayList;
import java.util.Date;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.Lock;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.cache.CacheManager;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.switchconfig.ConfigureCyclade;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;

public class ConfigureCycladeTask {

	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.configureCyclades", "Configure cyclades for with current switches");
	public static Entity describe() {
		return DescribeUtils.describeStage("ConfigureCyclade",
				Entity.CYCLADE_SERVICE,
		"Process input to open a ticket for configuring cyclades for current switches");
	}
	
	public boolean execute(JobContext jctx) throws Exception {
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			final JobStateData jobStateData = jctx.getJobStateData();
			final JSONObject jsonResult = jctx.getJsonResult();
			final JSONObject jsonInput = jctx.getJsonInput();
			final String target = jsonInput.getString(JobConstants.TARGETS);
            
            if (StringUtils.isBlank(target)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                jctx.changeJobData(JobStatusEnum.ERROR, "No rack id/asset id found");
                jctx.setResult(jsonResult);
                return false;
            }

            try { 
            	TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            	if (tasks == null || tasks.length == 0) {
            		jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            		jctx.setResult(jsonResult);
            		jctx.changeJobData(JobStatusEnum.ERROR, "No switches to configure");
            		return false;
            	}
            	
        		ArrayList<String> switches = new ArrayList<String>();
        		StringBuilder switchInformation = new StringBuilder();

            	for (TaskStatusData task : tasks) {
            		String device = task.getId();
            		JSONObject taskData = (JSONObject)task.getResult();
            	
            		String consoleServer = taskData.containsKey(JobConstants.CONSOLE_SWITCH) ? 
            				taskData.getString(JobConstants.CONSOLE_SWITCH) : null;
            		String consolePort = taskData.containsKey(JobConstants.CONSOLE_PORT) ? 
                    			taskData.getString(JobConstants.CONSOLE_PORT) : null;
            					
            		if (consoleServer == null || consolePort == null) {
    					task.setEndTime(new Date());
    					task.setAction(FaultReport.FAULT.STRATUSERROR.toString());
    					task.updateStatus(JobStatusEnum.ERROR, "Failure retriving console switch or port from input: "+device);
    					continue;
    				}
            		
            		try {
            			switches.add(device);
        				switchInformation.append("Need to configure cyclade for the device: " + device);
        				switchInformation.append(", Cyclade Server: "+consoleServer);
        				switchInformation.append(", Cyclade port: "+consolePort).append("\n");
        				task.updateStatus(JobStatusEnum.EXECUTING, "Processed console server and console port information needed for cyclade configuration, from the input for device: "+device);
        				task.setEndTime(new Date());
            		} finally {
            			LOG.INFO(this, "Processed console server and console port information needed for cyclade configuration, from the input for device: "+device);
            		}
            	}
            	
            	if (switches != null && switches.size() > 0) {
            		jsonResult.put(JobConstants.CYCLADE_CONFIG_SWITCHES, switchInformation.toString());
            		jctx.setResult(jsonResult);
            	}
            	
            	return true;
            } catch (Exception e) {
            	String message = "Failed to process console server and port information needed for cyclade configuration of switches in " + target;
            	LOG.ERROR(this, e, message);
            	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.CYCLADE.toString());
            	jctx.changeJobData(JobStatusEnum.EXECUTING, e, message);
            	return false;
            }
		} finally {
			rt.stop();
		}
	}
}
