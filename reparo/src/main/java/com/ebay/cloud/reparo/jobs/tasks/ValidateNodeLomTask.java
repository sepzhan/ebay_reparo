package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import net.sf.json.JSONObject;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.scheduler.TaskStatusData;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.stateserver.StateServerUtil;
import com.ebay.cloud.reparo.stateserver.StateUpdate;
import com.ebay.cloud.reparo.stateserver.StateServer.SOURCE;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.ConverterUtils;
import com.ebay.cloud.reparo.util.LOG;

public class ValidateNodeLomTask {
	private static final RollingTimer Task = RollingTimer.getTimer(
			"JobsManager.fixFaultyLom", "Fix faulty node lom on asset");

	public static Entity describe() {
		return DescribeUtils.describeStage("ValidateNodeLom",
            Entity.CMS_SERVICE,
		    "Validate the node created and its relationships with the asset, interface and fqdn.");
	}

	public boolean execute(JobContext ctx) throws Exception {
		RollingTimer rt = Task.copy();
		final JobStateData jobStateData = ctx.getJobStateData();
        final JSONObject jsonResult = ctx.getJsonResult();
        final JSONObject jsonInput = ctx.getJsonInput();
        
		try {
			rt.start();
			final String rack = jsonInput.containsKey(JobConstants.PARENT)? jsonInput.getString(JobConstants.PARENT):null;
			
			TaskStatusData[] tasks = jobStateData.getAllTaskStatuses();
            if (tasks == null || tasks.length == 0) {
                jsonResult.put(JobConstants.REASON, 
                    FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "No assets for creating node lom's");
                return false;
            } 
            for (TaskStatusData task : tasks) {
                if (task.getExecutionStatus() == JobStatusEnum.SUBMITTED ||
                    task.getExecutionStatus() ==  JobStatusEnum.EXECUTING) {
                    String assetid = task.getId();
                    JSONObject result = (JSONObject) task.getResult();
                    final String mac = getAttribute(JobConstants.MAC, jsonInput, result);
                    final String ethMac = getAttribute(JobConstants.ETHMAC, jsonInput, result);
                    final String mfg = getAttribute(JobConstants.MANUFACTURER, jsonInput, result);
                    
                    BMC lom = new BMC(rack,assetid,mfg,mac,ethMac,null,null,null);
                    String altLomIp = lom.getAltLOMIP();
                    String lomip = lom.getOSPIP();
                    if(!(StringUtils.containsIgnoreCase(altLomIp ,lomip))){
                        jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSMODEL.toString());
                        String errorMsg = "DHCP IP: "+lomip+" and LOM IP: "+altLomIp+" are different";
                        LOG.ERROR(null, errorMsg);
                        task.setEndTime(new Date());
                        task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
                        task.setResult(jsonResult);
                        task.updateStatus(JobStatusEnum.ERROR, 
                                errorMsg);
                        ctx.changeJobData(JobStatusEnum.ERROR, 
                                "Validation of Node Lom task failed");
                        return false;                        
                    } else {
                        task.updateStatus(JobStatusEnum.EXECUTING, 
                                "Lom IPs are in sync");
                       EntityResult assetResult =  StateServer.getInstance().asset(rack, assetid, SOURCE.DEFAULT);
                       if (assetResult != null && assetResult.getTotalNum() > 1) {
                    	   task.setEndTime(new Date());
                           task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
                           task.setResult(jsonResult);
                           ctx.changeJobData(JobStatusEnum.ERROR, 
                           "More than one asset found for id: "+assetid);
                       } else if (assetResult != null && assetResult.getTotalNum() == 1) {
                    	   Entity asset = assetResult.getSingle();
                    	   String health = asset.get(StateConstants.HEALTH);
                    	   String code = PaasContext.getProperty("iaas.ilom.error.code");
                    	   if (health != null && health.contains("\"errorCode\":"+code)) {
                    		   StateUpdate.setHealthstatus(assetid, "Healthy", 
                                       ctx.getJobStateData().getOwner(), "Clearing health after fixing node lom");
                               StateUpdate.setHealth(assetid, null,
                                       ctx.getJobStateData().getOwner(), "Clearing health after fixing node lom");
                    	   }
                    		   
                       } else {
                    	   task.setEndTime(new Date());
                           task.setAction(FaultReport.FAULT.STRATUSMODEL.toString());
                           task.setResult(jsonResult);
                           ctx.changeJobData(JobStatusEnum.ERROR, 
                           assetid+": Asset not found");
                       }
                    }                   
                } else if (task.getExecutionStatus() == JobStatusEnum.ERROR) {
                    ctx.changeJobData(JobStatusEnum.ERROR, 
                            "Validation of Node Lom task failed");
                    return false;
                }
            }
            ctx.setResult(jsonResult);
            ctx.changeJobData(JobStatusEnum.EXECUTING, 
                    "Validation of Node Lom task completed");
                    ctx.setResult(jsonResult);
			return true;
		}finally{
			rt.stop();
		}

	}

    private String getAttribute(final String key, final JSONObject jsonInput,
        final JSONObject taskResult) {
        if (jsonInput.containsKey(key)) {
            return jsonInput.getString(key);
        }
        if (taskResult.containsKey(key)) {
            return taskResult.getString(key);
        }
        return null;
    }
}
