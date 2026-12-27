package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResponse;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.timer.RollingTimer;

import net.sf.json.JSONObject;



public class PowerCycleTask {

	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.powercycle.timeout", 600);
	private static final RollingTimer Task = RollingTimer.getTimer(
			"PowCycleTask", "powcycle should begin once fixnodelom finished");

	public static Entity describe() {
		return DescribeUtils.describeStage("PowerCycleTask",
            Entity.CMS_SERVICE,
            "powercycle should begin once fixnodelom finished,call PowerCycleJob ");
	}
	
	public boolean execute(JobContext ctx) throws Exception{
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			JSONObject jsonInput = ctx.getJsonInput();
			JSONObject jsonResult = ctx.getJsonResult();
			final String assetid = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.PARENT);
			
			jsonResult.put(JobConstants.STAGE, JobConstants.POWER_CYCLE);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.POWER_CYCLE);
            
            
            String mfg = getAttribute(JobConstants.MANUFACTURER,jsonInput,jsonResult);
            String mac = getAttribute(JobConstants.MAC,jsonInput,jsonResult);
            String bmcip = getAttribute(JobConstants.BMC_IP,jsonInput,jsonResult);
            String cos = getAttribute(JobConstants.CLASS_OF_SERVICE, jsonInput, jsonResult);
            String nodeServer = getAttribute(JobConstants.NODE_SERVER, jsonInput, jsonResult);
            String ipaddress = getAttribute(JobConstants.NODE_SERVER_IP, jsonInput, jsonResult);
            String lomIP = getAttribute(StateConstants.NEW_LOM_IP, jsonInput, jsonResult);
            if(null == mfg || null == mac || null == bmcip){
            	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
            	jsonResult.put(JobConstants.TRIGGER_BREAKFIX, true);
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, "stratus error");
            	return false;
            }
            EntityResponse r = new EntityResponse(JobConstants.FIXASSETJOBACTION, null, null, null, null);
            r.setUser(ctx.getJobStateData().getOwner());
            JobsManager.getInstance().powercycleAsset(r, assetid, rackid, mac, mfg, bmcip, cos, nodeServer, ipaddress, lomIP, false, false);
            String jobId = r.getId();
            if(StringUtils.isNotBlank(jobId)){
            	jsonResult.put(JobConstants.JOBID, jobId);
            	jsonResult.put(JobConstants.CHILD_JOB_ID, jobId);
            	ctx.setResult(jsonResult);
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "power cycle job initialized:"+jobId);
            	return true;
            }
            return false;
		} catch (Exception e) {
			String errorMsg = "error happens when initial power cycle job,"+e;
			ctx.changeJobData(JobStatusEnum.ERROR, errorMsg);
			return false;
		}finally {
			rt.stop();
		}
	}
	
	private String getAttribute(String key,JSONObject jsoninput,JSONObject jsonResult){
		if(jsoninput.containsKey(key))
			return StringUtils.isNotBlank(jsoninput.getString(key))?jsoninput.getString(key):null;
		if(jsonResult.containsKey(key))
			return StringUtils.isNotBlank(jsonResult.getString(key))?jsonResult.getString(key):null;
		return null;
		}
}
