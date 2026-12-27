package com.ebay.cloud.reparo.jobs.tasks;

import java.util.Date;

import org.apache.commons.lang.StringUtils;

import com.ebay.cloud.reparo.api.data.Entity;
import com.ebay.cloud.reparo.api.data.EntityResult;
import com.ebay.cloud.reparo.api.data.PaasResponse;
import com.ebay.cloud.reparo.api.data.PaasStatus;
import com.ebay.cloud.reparo.config.PaasContext;
import com.ebay.cloud.reparo.diagnostics.FaultReport;
import com.ebay.cloud.reparo.ipmi.BMC;
import com.ebay.cloud.reparo.jobs.JobConstants;
import com.ebay.cloud.reparo.jobs.JobContext;
import com.ebay.cloud.reparo.jobs.JobUtil;
import com.ebay.cloud.reparo.jobs.JobsManager;
import com.ebay.cloud.reparo.scheduler.DescribeUtils;
import com.ebay.cloud.reparo.scheduler.JobStateData;
import com.ebay.cloud.reparo.scheduler.JobStatusEnum;
import com.ebay.cloud.reparo.stateserver.StateConstants;
import com.ebay.cloud.reparo.stateserver.StateServer;
import com.ebay.cloud.reparo.timer.RollingTimer;
import com.ebay.cloud.reparo.util.LOG;
import com.ebay.cloud.reparo.util.NetworkUtil;

import net.sf.json.JSONObject;

public class FixNodeLomTask {

	public static final int TIMEOUT = PaasContext.getIntProperty("iaas.fixnodelom.timeout", 600);
	private static final RollingTimer Task = RollingTimer.getTimer(
			"FixNodeLomTask", "FixLom should come first whenever asset comes into DownGrade,Down,Error etc,LcmStatus");

	public static Entity describe() {
		return DescribeUtils.describeStage("FixNodeLomTask",
            Entity.CMS_SERVICE,
            "FixLom should come first whenever asset comes into DownGrade,Down,Error etc,LcmStatus, call FixNodeLomJob to do this tasks");
	}
	
	
	public boolean execute(JobContext ctx) throws Exception{
		
		RollingTimer rt = Task.copy();
		try {
			rt.start();
			JSONObject jsonInput = ctx.getJsonInput();
			JSONObject jsonResult = ctx.getJsonResult();
			
			final String assetid = jsonInput.getString(JobConstants.TARGETS);
			final String rackid = jsonInput.getString(JobConstants.PARENT);
			
			jsonResult.put(JobConstants.STAGE, JobConstants.FIX_LOM);
            jsonResult.put(JobConstants.ACTIVATE_TIME, (new Date()).getTime() / 1000);
            jsonResult.put(JobConstants.VALIDATE_IAAS_JOB_TIME, TIMEOUT);
            jsonResult.put(JobConstants.JOB_TYPE, JobConstants.FIX_LOM);
            int retry = 0;
            if(jsonResult.containsKey(JobConstants.FIX_LOM_RETRY)){
            	retry = jsonResult.getInt(JobConstants.FIX_LOM_RETRY);
            }
            jsonResult.put(JobConstants.FIX_LOM_RETRY, retry + 1);
            ctx.setResult(jsonResult);
            JSONObject jobdetails = jsonResult.getJSONObject(JobConstants.FIXASSET_OPERATION_DETAILS);
            if (StringUtils.isBlank(assetid) || StringUtils.isBlank(rackid)) {
                jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.ERROR, "Asset not found");
                return false;
            }
            String mfg = getAttribute(StateConstants.MANUFACTURER,jsonInput,jsonResult);
            String mac = getAttribute(StateConstants.MAC,jsonInput,jsonResult);
            if(jsonResult.containsKey(StateConstants.NEW_LOM_MAC) && StringUtils.isNotBlank(jsonResult.getString(StateConstants.NEW_LOM_MAC))){
            	mac = jsonResult.getString(StateConstants.NEW_LOM_MAC);
            }
            String ethmac = getAttribute(StateConstants.ETHMAC,jsonInput,jsonResult);
            String cos = getAttribute(StateConstants.CLASS_OF_SERVICE, jsonInput, jsonResult);
            if(null == mfg || null == mac || null == ethmac){
            	jsonResult.put(JobConstants.REASON, FaultReport.FAULT.STRATUSERROR.toString());            	
                ctx.setResult(jsonResult);
                ctx.changeJobData(JobStatusEnum.EXECUTING, "stratus error,no mfg/mac/ethmac found in CMS");
            	return false;
            }
            PaasResponse r = new PaasResponse(JobConstants.FIXASSETJOBACTION, null, null, null, null);
            //paas down the user from parent
            r.setUser(ctx.getJobStateData().getOwner());
            EntityResult result = StateServer.getInstance().asset(rackid, assetid, 
                    StateServer.SOURCE.DEFAULT);
            Entity assetEntity = result.getSingle();
            BMC lomdetails = new BMC(rackid, assetid, mfg, mac, ethmac, null, assetEntity.get(StateConstants.BMC_IPADDRESS), null);
            String lomIP = lomdetails.getLOMIP();
            if (StringUtils.isBlank(lomIP)) { 
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Can't get valide lom IP from DHCP to run fixlom");
            }else if(!NetworkUtil.ping(lomIP, 3)){
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "Can't get pingable lom IP from DHCP to run fixlom");
	    	}
            JobsManager.getInstance().fixFaultyLom(r, assetid,rackid, assetid, lomIP, cos, mfg,mac,ethmac);
            String jobId = r.getId();
            if(StringUtils.isNotBlank(jobId)){
            	jsonResult.put(JobConstants.JOBID, jobId);
            	jsonResult.put(JobConstants.CHILD_JOB_ID, jobId);
            	ctx.setResult(jsonResult);
            	ctx.changeJobData(JobStatusEnum.EXECUTING, "fix node lom job initialized:"+jobId+" for the "+(retry+1)+" time");
            	return true;
            }
            return false;

		} catch (Exception e) {
			String errorMsg = "error happens when initial fix node lom job,"+e;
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